"""High-frequency binary UDP server (:47801) bridging Android controls and F1 telemetry."""

from __future__ import annotations

import contextlib
import socket
import threading
import time
from dataclasses import dataclass

from telemetry_wheel.gamepad.base import GamepadAdapter
from telemetry_wheel.gamepad.watchdog import DeadmanWatchdog
from telemetry_wheel.protocol import (
    DEFAULT_CONTROL_PORT,
    ControlInput,
    PacketType,
    ProtocolError,
    is_seq_newer,
)
from telemetry_wheel.telemetry.listener import TelemetryListener


@dataclass(slots=True, frozen=True)
class ClientStatus:
    connected: bool = False
    client_ip: str = ""
    client_port: int = 0
    rx_hz: float = 0.0
    tx_hz: float = 0.0
    packets_received: int = 0
    packets_sent: int = 0
    dropped_stale: int = 0
    watchdog_tripped: bool = False


class UdpWheelServer:
    """Receives 100Hz 26B ControlInput datagrams and streams 60Hz 44B TelemetryFrame replies."""

    def __init__(
        self,
        adapter: GamepadAdapter,
        telemetry: TelemetryListener,
        bind_host: str = "0.0.0.0",
        port: int = DEFAULT_CONTROL_PORT,
        telemetry_hz: float = 60.0,
        watchdog_timeout_s: float = 0.30,
    ) -> None:
        self._adapter = adapter
        self._telemetry = telemetry
        self._bind_host = bind_host
        self._port = port
        self._telemetry_hz = max(10.0, min(120.0, telemetry_hz))
        self._watchdog = DeadmanWatchdog(
            adapter=adapter,
            timeout_s=watchdog_timeout_s,
            poll_interval_s=0.05,
        )

        self._lock = threading.Lock()
        self._stop_event = threading.Event()
        self._sock: socket.socket | None = None
        self._rx_thread: threading.Thread | None = None
        self._tx_thread: threading.Thread | None = None

        self._client_addr: tuple[str, int] | None = None
        self._last_rx_mono: float = 0.0
        self._last_seq: int | None = None
        self._last_echo_ts_ms: int = 0
        self._tx_seq: int = 0

        self._rx_total = 0
        self._tx_total = 0
        self._dropped_stale = 0
        self._rx_win_count = 0
        self._rx_win_start = time.monotonic()
        self._rx_hz = 0.0
        self._tx_win_count = 0
        self._tx_win_start = time.monotonic()
        self._tx_hz = 0.0

    @property
    def port(self) -> int:
        return self._port

    def set_adapter(self, adapter: GamepadAdapter) -> None:
        with self._lock:
            old = self._adapter
            self._adapter = adapter
        self._watchdog.set_adapter(adapter)
        old.close()

    def status(self, now: float | None = None) -> ClientStatus:
        ts = time.monotonic() if now is None else now
        with self._lock:
            connected = self._client_addr is not None and (ts - self._last_rx_mono) < 1.5
            ip, port = self._client_addr if (connected and self._client_addr) else ("", 0)
            return ClientStatus(
                connected=connected,
                client_ip=ip,
                client_port=port,
                rx_hz=self._rx_hz if connected else 0.0,
                tx_hz=self._tx_hz if connected else 0.0,
                packets_received=self._rx_total,
                packets_sent=self._tx_total,
                dropped_stale=self._dropped_stale,
                watchdog_tripped=self._watchdog.timed_out,
            )

    def start(self) -> int:
        if self._rx_thread is not None and self._rx_thread.is_alive():
            return self._port
        self._stop_event.clear()
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        sock.bind((self._bind_host, self._port))
        sock.settimeout(0.15)
        self._port = sock.getsockname()[1]
        self._sock = sock

        self._watchdog.start()
        self._rx_thread = threading.Thread(
            target=self._rx_loop, name="TelemetryWheel-UdpRx", daemon=True
        )
        self._tx_thread = threading.Thread(
            target=self._tx_loop, name="TelemetryWheel-UdpTx", daemon=True
        )
        self._rx_thread.start()
        self._tx_thread.start()
        return self._port

    def stop(self) -> None:
        self._stop_event.set()
        if self._sock is not None:
            with contextlib.suppress(OSError):
                self._sock.close()
            self._sock = None
        if self._rx_thread is not None:
            self._rx_thread.join(timeout=1.0)
            self._rx_thread = None
        if self._tx_thread is not None:
            self._tx_thread.join(timeout=1.0)
            self._tx_thread = None
        self._watchdog.stop()

    def _rx_loop(self) -> None:
        assert self._sock is not None
        sock = self._sock
        while not self._stop_event.is_set():
            try:
                data, addr = sock.recvfrom(1024)
            except TimeoutError:
                continue
            except OSError:
                break

            try:
                pkt = ControlInput.unpack(data)
            except ProtocolError:
                continue

            now = time.monotonic()
            adapter_ref: GamepadAdapter | None = None
            is_ping = pkt.msg_type == PacketType.PING

            with self._lock:
                # Reset sequence tracking when a new client endpoint connects
                if self._client_addr != addr:
                    self._client_addr = addr
                    self._last_seq = None

                self._last_rx_mono = now
                self._last_echo_ts_ms = pkt.ts_ms
                self._rx_total += 1
                self._rx_win_count += 1
                elapsed = now - self._rx_win_start
                if elapsed >= 0.5:
                    self._rx_hz = self._rx_win_count / elapsed
                    self._rx_win_count = 0
                    self._rx_win_start = now

                if not is_ping:
                    if not is_seq_newer(pkt.seq, self._last_seq):
                        self._dropped_stale += 1
                    else:
                        self._last_seq = pkt.seq
                        adapter_ref = self._adapter

            if is_ping:
                self._send_telemetry_frame(addr, pkt.ts_ms, PacketType.PONG)
            elif adapter_ref is not None:
                adapter_ref.apply(pkt.steer, pkt.throttle, pkt.brake, pkt.buttons)
                self._watchdog.kick(now)

    def _tx_loop(self) -> None:
        interval = 1.0 / self._telemetry_hz
        while not self._stop_event.wait(interval):
            now = time.monotonic()
            with self._lock:
                addr = self._client_addr
                active = addr is not None and (now - self._last_rx_mono) < 1.5
                echo_ts = self._last_echo_ts_ms
            if active and addr is not None:
                self._send_telemetry_frame(addr, echo_ts, PacketType.TELEMETRY)

    def _send_telemetry_frame(
        self, addr: tuple[str, int], echo_ts_ms: int, msg_type: PacketType
    ) -> None:
        sock = self._sock
        if sock is None:
            return
        now = time.monotonic()
        with self._lock:
            self._tx_seq = (self._tx_seq + 1) & 0xFFFFFFFF
            seq = self._tx_seq
        snap = self._telemetry.snapshot(now)
        frame = snap.to_wire_frame(seq=seq, echo_ts_ms=echo_ts_ms)
        if msg_type != PacketType.TELEMETRY:
            from dataclasses import replace

            frame = replace(frame, msg_type=msg_type)
        try:
            sock.sendto(frame.pack(), addr)
        except OSError:
            return

        with self._lock:
            self._tx_total += 1
            self._tx_win_count += 1
            elapsed = now - self._tx_win_start
            if elapsed >= 0.5:
                self._tx_hz = self._tx_win_count / elapsed
                self._tx_win_count = 0
                self._tx_win_start = now
