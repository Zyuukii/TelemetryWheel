"""EA Sports F1 25 (Little-Endian) UDP telemetry packet parser.

Supports Packet IDs:
- 1: Session (total laps, session type)
- 2: Lap Data (current/last lap ms, race position, current lap num)
- 6: Car Telemetry (speed, throttle, steer, brake, gear, RPM, DRS, rev lights, surface types)
- 7: Car Status (fuel kg, fuel remaining laps, DRS allowed, ERS store energy, ERS deploy mode)
- 13: Motion Ex (wheel slip ratios & suspension velocity for kerb/wheelspin haptics)

Handles both 22-car (base F1 25) and 24-car (2026 pack) arrays safely via bounds checks.
"""

from __future__ import annotations

import math
import struct
from dataclasses import dataclass

F1_HEADER_STRUCT = struct.Struct("<HBBBBBQfIIBB")
F1_HEADER_SIZE = F1_HEADER_STRUCT.size  # 29 bytes

PACKET_ID_SESSION = 1
PACKET_ID_LAP_DATA = 2
PACKET_ID_CAR_TELEMETRY = 6
PACKET_ID_CAR_STATUS = 7
PACKET_ID_MOTION_EX = 13

# Per-car struct sizes in EA Sports F1 24 / F1 25 specification
CAR_TELEMETRY_STRIDE = 60
LAP_DATA_STRIDE = 57
CAR_STATUS_STRIDE = 55

# Precompiled sub-structs for player-car hot-path extraction
# Session prefix: weather(B) trackTemp(b) airTemp(b) totalLaps(B) trackLength(H) sessionType(B)
_SESSION_PREFIX = struct.Struct("<BbbBHB")

# CarTelemetryData core (first 22 bytes) + surfaceType[4] (last 4 bytes of 60-byte entry)
# speed(H) throttle(f) steer(f) brake(f) clutch(B) gear(b) rpm(H) drs(B) revPct(B) revBits(H)
_CAR_TEL_CORE = struct.Struct("<HfffBbHBBH")
_SURFACE_FOUR = struct.Struct("<4B")

# LapData prefix (first 34 bytes of 57-byte entry):
# lastLapMs(I) curLapMs(I) s1Ms(H) s1Min(B) s2Ms(H) s2Min(B)
# deltaFrontMs(H) deltaFrontMin(B) deltaLeadMs(H) deltaLeadMin(B)
# lapDist(f) totalDist(f) scDelta(f) carPos(B) curLapNum(B)
_LAP_CORE = struct.Struct("<IIHBHBHBHBfffBB")

# CarStatusData fields (first 42 bytes of 55-byte entry):
# tc(B) abs(B) fuelMix(B) brakeBias(B) pitLim(B)
# fuelInTank(f) fuelCap(f) fuelRemLaps(f)
# maxRpm(H) idleRpm(H) maxGears(B) drsAllowed(B) drsActDist(H)
# actualTyre(B) visualTyre(B) tyreAge(B) fiaFlags(b)
# powerIce(f) powerMguk(f) ersStore(f) ersMode(B)
_CAR_STATUS_CORE = struct.Struct("<BBBBBfffHHBBHBBBbfffB")

# MotionExData (player-car only, starts right after 29-byte header):
# suspPos[4f], suspVel[4f], suspAcc[4f], wheelSpeed[4f], wheelSlipRatio[4f] -> 80 bytes
_MOTION_EX_CORE = struct.Struct("<4f4f4f4f4f")

MAX_ERS_STORE_JOULES = 4_000_000.0
RUMBLE_SURFACES = frozenset({1, 4, 5, 6, 7, 9, 11})  # Rumble strip/kerb, gravel, grass, etc.


@dataclass(slots=True, frozen=True)
class F1PacketHeader:
    packet_format: int
    game_year: int
    game_major_version: int
    game_minor_version: int
    packet_version: int
    packet_id: int
    session_uid: int
    session_time: float
    frame_identifier: int
    overall_frame_identifier: int
    player_car_index: int
    secondary_player_car_index: int


@dataclass(slots=True, frozen=True)
class ParsedSession:
    header: F1PacketHeader
    total_laps: int
    session_type: int


@dataclass(slots=True, frozen=True)
class ParsedLapData:
    header: F1PacketHeader
    last_lap_ms: int
    current_lap_ms: int
    car_position: int
    current_lap_num: int


@dataclass(slots=True, frozen=True)
class ParsedCarTelemetry:
    header: F1PacketHeader
    speed_kph: int
    throttle: float
    steer: float
    brake: float
    gear: int
    engine_rpm: int
    drs_active: bool
    rev_lights_pct: int
    rev_lights_bits: int
    surface_types: tuple[int, int, int, int]


@dataclass(slots=True, frozen=True)
class ParsedCarStatus:
    header: F1PacketHeader
    fuel_in_tank: float
    fuel_remaining_laps: float
    max_rpm: int
    drs_allowed: bool
    ers_store_joules: float
    ers_pct: int
    ers_deploy_mode: int


@dataclass(slots=True, frozen=True)
class ParsedMotionEx:
    header: F1PacketHeader
    max_wheel_slip_ratio: float
    max_suspension_velocity: float


ParsedF1Packet = (
    ParsedSession | ParsedLapData | ParsedCarTelemetry | ParsedCarStatus | ParsedMotionEx
)


def parse_header(data: bytes | bytearray | memoryview) -> F1PacketHeader | None:
    if len(data) < F1_HEADER_SIZE:
        return None
    fields = F1_HEADER_STRUCT.unpack_from(data, 0)
    return F1PacketHeader(*fields)


def _safe_float(v: float) -> float:
    return v if math.isfinite(v) else 0.0


def parse_f1_packet(data: bytes | bytearray | memoryview) -> ParsedF1Packet | None:
    """Parse an EA Sports F1 25 UDP datagram if it is one of our tracked packet IDs."""
    header = parse_header(data)
    if header is None:
        return None

    pid = header.packet_id
    car_idx = header.player_car_index

    if pid == PACKET_ID_SESSION:
        if len(data) < F1_HEADER_SIZE + _SESSION_PREFIX.size:
            return None
        _, _, _, total_laps, _, session_type = _SESSION_PREFIX.unpack_from(data, F1_HEADER_SIZE)
        return ParsedSession(header=header, total_laps=total_laps, session_type=session_type)

    if pid == PACKET_ID_LAP_DATA:
        offset = F1_HEADER_SIZE + car_idx * LAP_DATA_STRIDE
        if len(data) < offset + _LAP_CORE.size:
            return None
        vals = _LAP_CORE.unpack_from(data, offset)
        return ParsedLapData(
            header=header,
            last_lap_ms=vals[0],
            current_lap_ms=vals[1],
            car_position=vals[13],
            current_lap_num=vals[14],
        )

    if pid == PACKET_ID_CAR_TELEMETRY:
        offset = F1_HEADER_SIZE + car_idx * CAR_TELEMETRY_STRIDE
        if len(data) < offset + CAR_TELEMETRY_STRIDE:
            return None
        (
            speed,
            throttle,
            steer,
            brake,
            _clutch,
            gear,
            rpm,
            drs,
            rev_pct,
            rev_bits,
        ) = _CAR_TEL_CORE.unpack_from(data, offset)
        surfaces = _SURFACE_FOUR.unpack_from(data, offset + CAR_TELEMETRY_STRIDE - 4)
        return ParsedCarTelemetry(
            header=header,
            speed_kph=speed,
            throttle=_safe_float(throttle),
            steer=_safe_float(steer),
            brake=_safe_float(brake),
            gear=gear,
            engine_rpm=rpm,
            drs_active=bool(drs),
            rev_lights_pct=min(100, rev_pct),
            rev_lights_bits=rev_bits,
            surface_types=(surfaces[0], surfaces[1], surfaces[2], surfaces[3]),
        )

    if pid == PACKET_ID_CAR_STATUS:
        offset = F1_HEADER_SIZE + car_idx * CAR_STATUS_STRIDE
        if len(data) < offset + _CAR_STATUS_CORE.size:
            return None
        vals = _CAR_STATUS_CORE.unpack_from(data, offset)
        fuel_kg = _safe_float(vals[5])
        fuel_laps = _safe_float(vals[7])
        max_rpm = vals[8]
        drs_allowed = bool(vals[11])
        ers_joules = max(0.0, _safe_float(vals[19]))
        ers_pct = min(100, int(round((ers_joules / MAX_ERS_STORE_JOULES) * 100.0)))
        ers_mode = vals[20]
        return ParsedCarStatus(
            header=header,
            fuel_in_tank=fuel_kg,
            fuel_remaining_laps=fuel_laps,
            max_rpm=max_rpm,
            drs_allowed=drs_allowed,
            ers_store_joules=ers_joules,
            ers_pct=ers_pct,
            ers_deploy_mode=ers_mode,
        )

    if pid == PACKET_ID_MOTION_EX:
        if len(data) < F1_HEADER_SIZE + _MOTION_EX_CORE.size:
            return None
        vals = _MOTION_EX_CORE.unpack_from(data, F1_HEADER_SIZE)
        susp_vel = vals[4:8]
        wheel_slip = vals[16:20]
        max_vel = max((abs(_safe_float(v)) for v in susp_vel), default=0.0)
        max_slip = max((abs(_safe_float(v)) for v in wheel_slip), default=0.0)
        return ParsedMotionEx(
            header=header,
            max_wheel_slip_ratio=max_slip,
            max_suspension_velocity=max_vel,
        )

    return None


def build_f1_header(
    packet_id: int,
    player_car_index: int = 0,
    frame_id: int = 1,
    session_time: float = 1.0,
    packet_format: int = 2025,
    game_year: int = 25,
) -> bytes:
    """Helper used by the Demo Lap Simulator and unit tests to pack a valid 29-byte header."""
    return F1_HEADER_STRUCT.pack(
        packet_format,
        game_year,
        1,
        0,
        1,
        packet_id,
        0xCAFEBABE12345678,
        session_time,
        frame_id,
        frame_id,
        player_car_index,
        255,
    )
