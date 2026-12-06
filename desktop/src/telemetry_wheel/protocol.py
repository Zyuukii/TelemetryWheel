"""Shared binary UDP wire protocol for TelemetryWheel (Python <-> Android Kotlin).

All multi-byte integers and floats are Little-Endian (`<`).
Keep byte layouts synchronized with `android/.../protocol/WireProtocol.kt`.
"""

from __future__ import annotations

import json
import math
import struct
from dataclasses import dataclass
from enum import IntEnum, IntFlag

PROTOCOL_MAGIC = 0x5457  # 'TW' (Little-Endian bytes: 0x57, 0x54)
PROTOCOL_VERSION = 1

DEFAULT_DISCOVERY_PORT = 47800
DEFAULT_CONTROL_PORT = 47801
DEFAULT_F1_UDP_PORT = 20777


class PacketType(IntEnum):
    CONTROL_INPUT = 0x01
    PING = 0x02
    PONG = 0x03
    TELEMETRY = 0x10


class WheelButton(IntFlag):
    NONE = 0
    GEAR_UP = 1 << 0
    GEAR_DOWN = 1 << 1
    DRS = 1 << 2
    ERS = 1 << 3
    MFD = 1 << 4
    PIT = 1 << 5
    RADIO = 1 << 6
    LOOK = 1 << 7
    CLUTCH_RELEASE = 1 << 8
    DPAD_UP = 1 << 9
    DPAD_DOWN = 1 << 10
    DPAD_LEFT = 1 << 11
    DPAD_RIGHT = 1 << 12
    PAUSE = 1 << 13


class HapticFlags(IntFlag):
    NONE = 0
    REDLINE = 1 << 0
    KERB = 1 << 1
    WHEELSPIN = 1 << 2
    DRS_ACTIVE = 1 << 3


class DrsState(IntEnum):
    OFF = 0
    AVAILABLE = 1
    ACTIVE = 2


# 26 bytes: magic(H) type(B) flags(B) seq(I) ts_ms(I) steer(f) throttle(f) brake(f) buttons(H)
CONTROL_STRUCT = struct.Struct("<HBBIIfffH")
CONTROL_PACKET_SIZE = CONTROL_STRUCT.size  # 26

# 44 bytes:
# magic(H) type(B) flags(B) seq(I) echo_ts_ms(I)
# speed_kph(H) gear(b) drs_state(B) rpm(H) rev_pct(B) rev_bits(H)
# lap(B) total_laps(B) pos(B) ers_pct(B) ers_mode(B)
# cur_lap_ms(I) last_lap_ms(I) fuel_kg(f) fuel_laps(f)
# haptic_flags(B) rumble_intensity(B)
TELEMETRY_STRUCT = struct.Struct("<HBBIIHbBHBHBBBBBIIffBB")
TELEMETRY_PACKET_SIZE = TELEMETRY_STRUCT.size  # 44


class ProtocolError(ValueError):
    """Raised when an incoming UDP datagram fails magic, length, or schema checks."""


def clamp_axis(value: float, low: float = -1.0, high: float = 1.0) -> float:
    """Clamp an axis float safely, replacing NaN/Inf with 0.0."""
    if not math.isfinite(value):
        return 0.0
    return max(low, min(high, value))


def clamp_int(value: int, low: int, high: int) -> int:
    return max(low, min(high, int(value)))


def is_seq_newer(incoming: int, last: int | None) -> bool:
    """Return True if uint32 `incoming` is strictly newer than `last` (wrap-safe)."""
    if last is None:
        return True
    diff = (incoming - last) & 0xFFFFFFFF
    return 0 < diff < 0x80000000


@dataclass(slots=True, frozen=True)
class ControlInput:
    seq: int = 0
    ts_ms: int = 0
    steer: float = 0.0
    throttle: float = 0.0
    brake: float = 0.0
    buttons: WheelButton = WheelButton.NONE
    msg_type: int = PacketType.CONTROL_INPUT
    flags: int = 0

    def pack(self) -> bytes:
        return CONTROL_STRUCT.pack(
            PROTOCOL_MAGIC,
            clamp_int(self.msg_type, 0, 255),
            clamp_int(self.flags, 0, 255),
            self.seq & 0xFFFFFFFF,
            self.ts_ms & 0xFFFFFFFF,
            clamp_axis(self.steer, -1.0, 1.0),
            clamp_axis(self.throttle, 0.0, 1.0),
            clamp_axis(self.brake, 0.0, 1.0),
            int(self.buttons) & 0xFFFF,
        )

    @classmethod
    def unpack(cls, data: bytes | bytearray | memoryview) -> ControlInput:
        if len(data) < CONTROL_PACKET_SIZE:
            raise ProtocolError(
                f"Control packet too short: got {len(data)} bytes, need {CONTROL_PACKET_SIZE}"
            )
        magic, msg_type, flags, seq, ts_ms, steer, throttle, brake, raw_buttons = (
            CONTROL_STRUCT.unpack_from(data, 0)
        )
        if magic != PROTOCOL_MAGIC:
            raise ProtocolError(f"Invalid magic: 0x{magic:04X}")
        if msg_type not in (PacketType.CONTROL_INPUT, PacketType.PING):
            raise ProtocolError(f"Unexpected control packet type: 0x{msg_type:02X}")
        return cls(
            seq=seq,
            ts_ms=ts_ms,
            steer=clamp_axis(steer, -1.0, 1.0),
            throttle=clamp_axis(throttle, 0.0, 1.0),
            brake=clamp_axis(brake, 0.0, 1.0),
            buttons=WheelButton(raw_buttons & 0x3FFF),
            msg_type=msg_type,
            flags=flags,
        )


@dataclass(slots=True, frozen=True)
class TelemetryFrame:
    seq: int = 0
    echo_ts_ms: int = 0
    speed_kph: int = 0
    gear: int = 0  # -1=R, 0=N, 1..8
    drs_state: DrsState = DrsState.OFF
    rpm: int = 0
    rev_pct: int = 0  # 0..100
    rev_bits: int = 0  # 15-bit shift LED bitmask
    lap: int = 0
    total_laps: int = 0
    pos: int = 0
    ers_pct: int = 0  # 0..100
    ers_mode: int = 0
    cur_lap_ms: int = 0
    last_lap_ms: int = 0
    fuel_kg: float = 0.0
    fuel_laps: float = 0.0
    haptic_flags: HapticFlags = HapticFlags.NONE
    rumble_intensity: int = 0  # 0..255
    msg_type: int = PacketType.TELEMETRY
    flags: int = 0

    def pack(self) -> bytes:
        fuel_kg = self.fuel_kg if math.isfinite(self.fuel_kg) else 0.0
        fuel_laps = self.fuel_laps if math.isfinite(self.fuel_laps) else 0.0
        return TELEMETRY_STRUCT.pack(
            PROTOCOL_MAGIC,
            clamp_int(self.msg_type, 0, 255),
            clamp_int(self.flags, 0, 255),
            self.seq & 0xFFFFFFFF,
            self.echo_ts_ms & 0xFFFFFFFF,
            clamp_int(self.speed_kph, 0, 65535),
            clamp_int(self.gear, -128, 127),
            clamp_int(int(self.drs_state), 0, 255),
            clamp_int(self.rpm, 0, 65535),
            clamp_int(self.rev_pct, 0, 100),
            clamp_int(self.rev_bits, 0, 0xFFFF),
            clamp_int(self.lap, 0, 255),
            clamp_int(self.total_laps, 0, 255),
            clamp_int(self.pos, 0, 255),
            clamp_int(self.ers_pct, 0, 100),
            clamp_int(self.ers_mode, 0, 255),
            self.cur_lap_ms & 0xFFFFFFFF,
            self.last_lap_ms & 0xFFFFFFFF,
            fuel_kg,
            fuel_laps,
            int(self.haptic_flags) & 0xFF,
            clamp_int(self.rumble_intensity, 0, 255),
        )

    @classmethod
    def unpack(cls, data: bytes | bytearray | memoryview) -> TelemetryFrame:
        if len(data) < TELEMETRY_PACKET_SIZE:
            raise ProtocolError(
                f"Telemetry packet too short: got {len(data)} bytes, need {TELEMETRY_PACKET_SIZE}"
            )
        (
            magic,
            msg_type,
            flags,
            seq,
            echo_ts_ms,
            speed_kph,
            gear,
            drs_state,
            rpm,
            rev_pct,
            rev_bits,
            lap,
            total_laps,
            pos,
            ers_pct,
            ers_mode,
            cur_lap_ms,
            last_lap_ms,
            fuel_kg,
            fuel_laps,
            haptic_flags,
            rumble_intensity,
        ) = TELEMETRY_STRUCT.unpack_from(data, 0)
        if magic != PROTOCOL_MAGIC:
            raise ProtocolError(f"Invalid magic: 0x{magic:04X}")
        if msg_type not in (PacketType.TELEMETRY, PacketType.PONG):
            raise ProtocolError(f"Unexpected telemetry packet type: 0x{msg_type:02X}")
        try:
            drs_enum = DrsState(drs_state)
        except ValueError:
            drs_enum = DrsState.OFF
        return cls(
            seq=seq,
            echo_ts_ms=echo_ts_ms,
            speed_kph=speed_kph,
            gear=gear,
            drs_state=drs_enum,
            rpm=rpm,
            rev_pct=min(100, rev_pct),
            rev_bits=rev_bits,
            lap=lap,
            total_laps=total_laps,
            pos=pos,
            ers_pct=min(100, ers_pct),
            ers_mode=ers_mode,
            cur_lap_ms=cur_lap_ms,
            last_lap_ms=last_lap_ms,
            fuel_kg=fuel_kg if math.isfinite(fuel_kg) else 0.0,
            fuel_laps=fuel_laps if math.isfinite(fuel_laps) else 0.0,
            haptic_flags=HapticFlags(haptic_flags & 0x0F),
            rumble_intensity=rumble_intensity,
            msg_type=msg_type,
            flags=flags,
        )


@dataclass(slots=True, frozen=True)
class DiscoveryBeacon:
    host: str
    port: int = DEFAULT_CONTROL_PORT
    mode: str = "ds4"
    version: int = PROTOCOL_VERSION

    def encode(self) -> bytes:
        payload = {
            "magic": "TW",
            "v": self.version,
            "host": self.host,
            "port": self.port,
            "mode": self.mode,
        }
        return json.dumps(payload, separators=(",", ":")).encode("utf-8")

    @classmethod
    def decode(cls, data: bytes) -> DiscoveryBeacon:
        try:
            obj = json.loads(data.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError) as exc:
            raise ProtocolError(f"Invalid discovery beacon JSON: {exc}") from exc
        if not isinstance(obj, dict) or obj.get("magic") != "TW":
            raise ProtocolError("Missing or invalid discovery beacon magic")
        host = str(obj.get("host", "")).strip()
        if not host:
            raise ProtocolError("Discovery beacon missing host")
        port = int(obj.get("port", DEFAULT_CONTROL_PORT))
        mode = str(obj.get("mode", "ds4"))
        version = int(obj.get("version", obj.get("v", PROTOCOL_VERSION)))
        return cls(host=host, port=port, mode=mode, version=version)
