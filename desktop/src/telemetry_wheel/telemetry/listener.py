"""Non-blocking F1 25 UDP telemetry listener, state aggregator, and haptic trigger detector."""

from __future__ import annotations

import contextlib
import socket
import threading
import time
from dataclasses import dataclass

from telemetry_wheel.protocol import (
    DEFAULT_F1_UDP_PORT,
    DrsState,
    HapticFlags,
    TelemetryFrame,
)
from telemetry_wheel.telemetry.packets import (
    RUMBLE_SURFACES,
    ParsedCarStatus,
    ParsedCarTelemetry,
    ParsedLapData,
    ParsedMotionEx,
    ParsedSession,
    parse_f1_packet,
)


@dataclass(slots=True, frozen=True)
class TelemetrySnapshot:
    speed_kph: int = 0
    gear: int = 0
    drs_state: DrsState = DrsState.OFF
    rpm: int = 0
    rev_pct: int = 0
    rev_bits: int = 0
    lap: int = 0
    total_laps: int = 0
    pos: int = 0
    ers_pct: int = 0
    ers_mode: int = 0
    cur_lap_ms: int = 0
    last_lap_ms: int = 0
    fuel_kg: float = 0.0
    fuel_laps: float = 0.0
    haptic_flags: HapticFlags = HapticFlags.NONE
    rumble_intensity: int = 0
    packet_format: int = 0
    packets_per_sec: float = 0.0
    last_packet_monotonic: float = 0.0
    active: bool = False

    def to_wire_frame(self, seq: int, echo_ts_ms: int) -> TelemetryFrame:
        return TelemetryFrame(
            seq=seq,
            echo_ts_ms=echo_ts_ms,
            speed_kph=self.speed_kph,
            gear=self.gear,
            drs_state=self.drs_state,
            rpm=self.rpm,
            rev_pct=self.rev_pct,
            rev_bits=self.rev_bits,
            lap=self.lap,
            total_laps=self.total_laps,
            pos=self.pos,
            ers_pct=self.ers_pct,
            ers_mode=self.ers_mode,
            cur_lap_ms=self.cur_lap_ms,
            last_lap_ms=self.last_lap_ms,
            fuel_kg=self.fuel_kg,
            fuel_laps=self.fuel_laps,
            haptic_flags=self.haptic_flags,
            rumble_intensity=self.rumble_intensity,
        )


class TelemetryListener:
    """Listens on F1 25 UDP port (default 20777) and aggregates player telemetry + haptic cues."""

    def __init__(self, bind_host: str = "0.0.0.0", port: int = DEFAULT_F1_UDP_PORT) -> None:
        self._bind_host = bind_host
        self._port = port
        self._lock = threading.Lock()
        self._stop_event = threading.Event()
        self._thread: threading.Thread | None = None
        self._sock: socket.socket | None = None

        # Aggregated telemetry state
        self._speed_kph = 0
        self._gear = 0
        self._drs_active = False
        self._drs_allowed = False
        self._rpm = 0
        self._rev_pct = 0
        self._rev_bits = 0
        self._lap = 0
        self._total_laps = 0
        self._pos = 0
        self._ers_pct = 0
        self._ers_mode = 0
        self._cur_lap_ms = 0
        self._last_lap_ms = 0
        self._fuel_kg = 0.0
        self._fuel_laps = 0.0
        self._kerb_active = False
        self._max_slip = 0.0
        self._max_susp_vel = 0.0
        self._packet_format = 0
        self._last_packet_mono = 0.0
        self._window_count = 0
        self._window_start = time.monotonic()
        self._packets_per_sec = 0.0

    @property
    def port(self) -> int:
        return self._port

    def ingest_datagram(
        self, data: bytes | bytearray | memoryview, now: float | None = None
    ) -> bool:
        """Parse and apply one F1 25 UDP datagram. Returns True if parsed."""
        parsed = parse_f1_packet(data)
        if parsed is None:
            return False

        ts = time.monotonic() if now is None else now
        with self._lock:
            self._packet_format = parsed.header.packet_format
            self._last_packet_mono = ts
            self._window_count += 1
            elapsed = ts - self._window_start
            if elapsed >= 0.5:
                self._packets_per_sec = self._window_count / elapsed
                self._window_count = 0
                self._window_start = ts

            if isinstance(parsed, ParsedSession):
                self._total_laps = parsed.total_laps
            elif isinstance(parsed, ParsedLapData):
                self._lap = parsed.current_lap_num
                self._pos = parsed.car_position
                self._cur_lap_ms = parsed.current_lap_ms
                self._last_lap_ms = parsed.last_lap_ms
            elif isinstance(parsed, ParsedCarTelemetry):
                self._speed_kph = parsed.speed_kph
                self._gear = parsed.gear
                self._rpm = parsed.engine_rpm
                self._drs_active = parsed.drs_active
                self._rev_pct = parsed.rev_lights_pct
                self._rev_bits = parsed.rev_lights_bits
                self._kerb_active = any(s in RUMBLE_SURFACES for s in parsed.surface_types)
            elif isinstance(parsed, ParsedCarStatus):
                self._fuel_kg = parsed.fuel_in_tank
                self._fuel_laps = parsed.fuel_remaining_laps
                self._drs_allowed = parsed.drs_allowed
                self._ers_pct = parsed.ers_pct
                self._ers_mode = parsed.ers_deploy_mode
            elif isinstance(parsed, ParsedMotionEx):
                self._max_slip = parsed.max_wheel_slip_ratio
                self._max_susp_vel = parsed.max_suspension_velocity
        return True

    def snapshot(self, now: float | None = None) -> TelemetrySnapshot:
        ts = time.monotonic() if now is None else now
        with self._lock:
            active = self._last_packet_mono > 0.0 and (ts - self._last_packet_mono) < 2.0
            pps = self._packets_per_sec if active else 0.0

            if self._drs_active:
                drs_state = DrsState.ACTIVE
            elif self._drs_allowed:
                drs_state = DrsState.AVAILABLE
            else:
                drs_state = DrsState.OFF

            haptics = HapticFlags.NONE
            rumble = 0
            if active:
                if self._rev_pct >= 92:
                    haptics |= HapticFlags.REDLINE
                if self._kerb_active or self._max_susp_vel >= 0.35:
                    haptics |= HapticFlags.KERB
                    rumble = max(rumble, min(255, int(110 + self._max_susp_vel * 220)))
                if self._max_slip >= 0.22 and self._speed_kph > 25:
                    haptics |= HapticFlags.WHEELSPIN
                    rumble = max(rumble, min(255, int(90 + self._max_slip * 260)))
                if self._drs_active:
                    haptics |= HapticFlags.DRS_ACTIVE

            return TelemetrySnapshot(
                speed_kph=self._speed_kph,
                gear=self._gear,
                drs_state=drs_state,
                rpm=self._rpm,
                rev_pct=self._rev_pct,
                rev_bits=self._rev_bits,
                lap=self._lap,
                total_laps=self._total_laps,
                pos=self._pos,
                ers_pct=self._ers_pct,
                ers_mode=self._ers_mode,
                cur_lap_ms=self._cur_lap_ms,
                last_lap_ms=self._last_lap_ms,
                fuel_kg=self._fuel_kg,
                fuel_laps=self._fuel_laps,
                haptic_flags=haptics,
                rumble_intensity=rumble,
                packet_format=self._packet_format,
                packets_per_sec=pps,
                last_packet_monotonic=self._last_packet_mono,
                active=active,
            )

    def start(self) -> int:
        """Bind UDP socket and start listener thread; returns bound port."""
        if self._thread is not None and self._thread.is_alive():
            return self._port
        self._stop_event.clear()
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        sock.bind((self._bind_host, self._port))
        sock.settimeout(0.2)
        self._port = sock.getsockname()[1]
        self._sock = sock
        self._thread = threading.Thread(
            target=self._run,
            name="TelemetryWheel-F1UDP",
            daemon=True,
        )
        self._thread.start()
        return self._port

    def stop(self) -> None:
        self._stop_event.set()
        if self._sock is not None:
            with contextlib.suppress(OSError):
                self._sock.close()
            self._sock = None
        if self._thread is not None:
            self._thread.join(timeout=1.0)
            self._thread = None

    def _run(self) -> None:
        assert self._sock is not None
        sock = self._sock
        while not self._stop_event.is_set():
            try:
                data, _addr = sock.recvfrom(4096)
            except TimeoutError:
                continue
            except OSError:
                break
            self.ingest_datagram(data)
