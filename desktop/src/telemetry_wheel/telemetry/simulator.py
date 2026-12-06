"""Built-in F1 25 UDP Telemetry Simulator (`Demo Lap`) for offline testing & UI preview."""

from __future__ import annotations

import argparse
import math
import socket
import struct
import threading
import time

from telemetry_wheel.protocol import DEFAULT_F1_UDP_PORT
from telemetry_wheel.telemetry.packets import (
    CAR_STATUS_STRIDE,
    CAR_TELEMETRY_STRIDE,
    F1_HEADER_SIZE,
    LAP_DATA_STRIDE,
    MAX_ERS_STORE_JOULES,
    PACKET_ID_CAR_STATUS,
    PACKET_ID_CAR_TELEMETRY,
    PACKET_ID_LAP_DATA,
    PACKET_ID_MOTION_EX,
    PACKET_ID_SESSION,
    build_f1_header,
)


def _rev_bits_from_pct(pct: int) -> int:
    lit = int(round((max(0, min(100, pct)) / 100.0) * 15))
    return (1 << lit) - 1 if lit > 0 else 0


class DemoLapSimulator:
    """Emits authentic F1 25 binary UDP packets simulating a dynamic race lap."""

    def __init__(
        self,
        target_host: str = "127.0.0.1",
        target_port: int = DEFAULT_F1_UDP_PORT,
        hz: float = 60.0,
    ) -> None:
        self._target_host = target_host
        self._target_port = target_port
        self._hz = max(10.0, min(120.0, hz))
        self._stop_event = threading.Event()
        self._thread: threading.Thread | None = None
        self._frame = 0
        self._start_t = 0.0
        self._lap = 5
        self._total_laps = 20
        self._last_lap_ms = 81_570
        self._fuel_kg = 24.8
        self._ers_pct = 82.0

    @property
    def running(self) -> bool:
        return self._thread is not None and self._thread.is_alive()

    def build_step_packets(self, t_sec: float) -> list[bytes]:
        """Generate one simulation step's F1 25 UDP packets (deterministic for tests)."""
        self._frame += 1
        cycle = t_sec % 18.0  # 18-second repeating acceleration/braking/chicane sequence

        # Speed profile (85..325 km/h)
        if cycle < 9.5:
            # Hard acceleration up a DRS straight
            prog = cycle / 9.5
            speed = int(95 + prog * 228)
            throttle = 0.98
            brake = 0.0
            kerb = 1 if 8.4 < cycle < 9.2 else 0
            slip = 0.28 if cycle < 1.2 else 0.04
        elif cycle < 12.2:
            # Heavy braking zone into hairpin
            prog = (cycle - 9.5) / 2.7
            speed = int(323 - prog * 238)
            throttle = 0.0
            brake = 0.92 * (1.0 - 0.3 * prog)
            kerb = 1 if 11.4 < cycle < 12.2 else 0
            slip = 0.06
        else:
            # Flowing medium-speed corners
            prog = (cycle - 12.2) / 5.8
            speed = int(85 + 115 * (0.5 - 0.5 * math.cos(prog * math.pi * 2)))
            throttle = 0.72
            brake = 0.15 if 0.35 < prog < 0.5 else 0.0
            kerb = 1 if (0.2 < prog < 0.32 or 0.72 < prog < 0.85) else 0
            slip = 0.12

        gear = max(1, min(8, 1 + speed // 40))
        gear_low = (gear - 1) * 40
        gear_span = 42.0
        gear_frac = max(0.0, min(1.0, (speed - gear_low) / gear_span))
        rpm = int(8_200 + gear_frac * 4_400)
        rev_pct = int(max(0, min(100, (rpm - 8_800) / 3_600.0 * 100.0)))
        rev_bits = _rev_bits_from_pct(rev_pct)

        drs_allowed = 4.2 < cycle < 9.3
        drs_active = 5.0 < cycle < 9.3

        lap_period_ms = 82_000
        cur_lap_ms = int((t_sec * 1000.0) % lap_period_ms)
        lap_num = 5 + int((t_sec * 1000.0) // lap_period_ms)
        pos = max(1, 20 - (lap_num - 5))
        fuel_kg = max(1.0, self._fuel_kg - t_sec * 0.025)
        fuel_laps = fuel_kg / 1.65
        ers_pct = int(35 + 55 * (0.5 + 0.5 * math.cos(t_sec * 0.25)))

        packets: list[bytes] = []

        # Packet 6: Car Telemetry
        tel_buf = bytearray(F1_HEADER_SIZE + 22 * CAR_TELEMETRY_STRIDE + 3)
        tel_buf[:F1_HEADER_SIZE] = build_f1_header(
            PACKET_ID_CAR_TELEMETRY, frame_id=self._frame, session_time=t_sec
        )
        struct.pack_into(
            "<HfffBbHBBH",
            tel_buf,
            F1_HEADER_SIZE,
            speed,
            throttle,
            math.sin(t_sec * 0.9) * 0.45,
            brake,
            0,
            gear,
            rpm,
            1 if drs_active else 0,
            rev_pct,
            rev_bits,
        )
        struct.pack_into(
            "<4B", tel_buf, F1_HEADER_SIZE + CAR_TELEMETRY_STRIDE - 4, kerb, 0, kerb, 0
        )
        packets.append(bytes(tel_buf))

        # Packet 13: Motion Ex
        susp_vel = 0.52 if kerb else 0.05
        motion_hdr = build_f1_header(PACKET_ID_MOTION_EX, frame_id=self._frame, session_time=t_sec)
        motion_body = struct.pack(
            "<4f4f4f4f4f",
            0.0,
            0.0,
            0.0,
            0.0,
            susp_vel,
            0.05,
            susp_vel,
            0.05,
            0.0,
            0.0,
            0.0,
            0.0,
            speed / 3.6,
            speed / 3.6,
            speed / 3.6,
            speed / 3.6,
            slip,
            slip,
            0.02,
            0.02,
        )
        packets.append(motion_hdr + motion_body)

        # Lower-frequency Session, Lap Data, and Car Status packets (~10 Hz)
        if self._frame % 6 == 1:
            sess_hdr = build_f1_header(PACKET_ID_SESSION, frame_id=self._frame, session_time=t_sec)
            packets.append(sess_hdr + struct.pack("<BbbBHB", 0, 34, 26, self._total_laps, 5412, 10))

            lap_buf = bytearray(F1_HEADER_SIZE + 22 * LAP_DATA_STRIDE + 2)
            lap_buf[:F1_HEADER_SIZE] = build_f1_header(
                PACKET_ID_LAP_DATA, frame_id=self._frame, session_time=t_sec
            )
            struct.pack_into(
                "<IIHBHBHBHBfffBB",
                lap_buf,
                F1_HEADER_SIZE,
                self._last_lap_ms,
                cur_lap_ms,
                27500,
                0,
                29800,
                0,
                320,
                0,
                4500,
                0,
                (t_sec * 65.0) % 5412.0,
                t_sec * 65.0,
                0.0,
                pos,
                min(self._total_laps, lap_num),
            )
            packets.append(bytes(lap_buf))

            status_buf = bytearray(F1_HEADER_SIZE + 22 * CAR_STATUS_STRIDE)
            status_buf[:F1_HEADER_SIZE] = build_f1_header(
                PACKET_ID_CAR_STATUS, frame_id=self._frame, session_time=t_sec
            )
            struct.pack_into(
                "<BBBBBfffHHBBHBBBbfffB",
                status_buf,
                F1_HEADER_SIZE,
                0,
                0,
                1,
                56,
                0,
                fuel_kg,
                110.0,
                fuel_laps,
                13000,
                3500,
                8,
                1 if drs_allowed else 0,
                150 if drs_allowed else 0,
                16,
                16,
                5,
                0,
                500000.0,
                120000.0,
                (ers_pct / 100.0) * MAX_ERS_STORE_JOULES,
                2 if drs_active else 1,
            )
            packets.append(bytes(status_buf))

        return packets

    def start(self) -> None:
        if self.running:
            return
        self._stop_event.clear()
        self._start_t = time.monotonic()
        self._thread = threading.Thread(
            target=self._run,
            name="TelemetryWheel-DemoSim",
            daemon=True,
        )
        self._thread.start()

    def stop(self) -> None:
        self._stop_event.set()
        if self._thread is not None:
            self._thread.join(timeout=1.0)
            self._thread = None

    def _run(self) -> None:
        interval = 1.0 / self._hz
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            while not self._stop_event.is_set():
                t_sec = time.monotonic() - self._start_t
                for pkt in self.build_step_packets(t_sec):
                    try:
                        sock.sendto(pkt, (self._target_host, self._target_port))
                    except OSError:
                        break
                self._stop_event.wait(interval)
        finally:
            sock.close()


def main() -> None:
    parser = argparse.ArgumentParser(description="F1 25 UDP Telemetry Demo Lap Simulator")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=DEFAULT_F1_UDP_PORT)
    parser.add_argument("--hz", type=float, default=60.0)
    args = parser.parse_args()

    sim = DemoLapSimulator(target_host=args.host, target_port=args.port, hz=args.hz)
    print(f"Streaming simulated F1 25 UDP telemetry to {args.host}:{args.port} at {args.hz:.0f} Hz")
    sim.start()
    try:
        while True:
            time.sleep(0.5)
    except KeyboardInterrupt:
        sim.stop()


if __name__ == "__main__":
    main()
