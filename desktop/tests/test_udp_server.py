"""Loopback UDP integration tests for UdpWheelServer and DiscoveryBroadcaster."""

from __future__ import annotations

import socket
import time

from telemetry_wheel.gamepad.mock import MockGamepadAdapter
from telemetry_wheel.net.discovery import DiscoveryBroadcaster
from telemetry_wheel.net.server import UdpWheelServer
from telemetry_wheel.protocol import (
    ControlInput,
    DiscoveryBeacon,
    PacketType,
    TelemetryFrame,
    WheelButton,
)
from telemetry_wheel.telemetry.listener import TelemetryListener
from telemetry_wheel.telemetry.simulator import DemoLapSimulator


def test_udp_server_applies_control_filters_stale_and_replies_telemetry() -> None:
    adapter = MockGamepadAdapter(mode="ds4")
    telemetry = TelemetryListener(bind_host="127.0.0.1", port=0)
    tel_port = telemetry.start()
    sim = DemoLapSimulator(target_host="127.0.0.1", target_port=tel_port, hz=60.0)
    server = UdpWheelServer(
        adapter=adapter,
        telemetry=telemetry,
        bind_host="127.0.0.1",
        port=0,
        telemetry_hz=60.0,
        watchdog_timeout_s=0.25,
    )
    ctrl_port = server.start()

    client = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    client.settimeout(1.5)
    try:
        sim.start()
        time.sleep(0.08)

        # Send valid control packet seq=10
        pkt1 = ControlInput(
            seq=10,
            ts_ms=5555,
            steer=0.45,
            throttle=0.85,
            brake=0.0,
            buttons=WheelButton.GEAR_UP | WheelButton.DRS,
        )
        client.sendto(pkt1.pack(), ("127.0.0.1", ctrl_port))

        # Receive telemetry reply echoing ts_ms=5555
        raw_reply, _ = client.recvfrom(1024)
        reply = TelemetryFrame.unpack(raw_reply)
        assert reply.echo_ts_ms == 5555
        assert reply.speed_kph > 0

        snap = adapter.snapshot()
        assert abs(snap.steer - 0.45) < 1e-5
        assert abs(snap.throttle - 0.85) < 1e-5
        assert snap.buttons == (WheelButton.GEAR_UP | WheelButton.DRS)

        # Send stale out-of-order seq=9 -> must be dropped without overwriting steer
        stale = ControlInput(seq=9, ts_ms=5550, steer=-1.0, throttle=0.0, brake=1.0)
        client.sendto(stale.pack(), ("127.0.0.1", ctrl_port))
        time.sleep(0.05)
        assert abs(adapter.snapshot().steer - 0.45) < 1e-5
        assert server.status().dropped_stale == 1

        # Send PING -> receives PONG immediately
        ping = ControlInput(seq=11, ts_ms=7777, msg_type=PacketType.PING)
        client.sendto(ping.pack(), ("127.0.0.1", ctrl_port))
        got_pong = False
        for _ in range(10):
            data, _ = client.recvfrom(1024)
            f = TelemetryFrame.unpack(data)
            if f.msg_type == PacketType.PONG and f.echo_ts_ms == 7777:
                got_pong = True
                break
        assert got_pong

        # Wait past watchdog timeout (0.25s) -> controller resets to neutral
        time.sleep(0.35)
        reset_snap = adapter.snapshot()
        assert reset_snap.steer == 0.0
        assert reset_snap.throttle == 0.0
        assert reset_snap.buttons == WheelButton.NONE
    finally:
        client.close()
        sim.stop()
        server.stop()
        telemetry.stop()


def test_discovery_broadcaster_emits_valid_beacon() -> None:
    rx = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    rx.bind(("127.0.0.1", 0))
    rx.settimeout(1.5)
    rx_port = rx.getsockname()[1]

    beacon = DiscoveryBroadcaster(
        control_port=47801,
        discovery_port=rx_port,
        mode="ds4",
        interval_s=0.1,
        broadcast_addr="127.0.0.1",
    )
    beacon.start()
    try:
        raw, _ = rx.recvfrom(1024)
        decoded = DiscoveryBeacon.decode(raw)
        assert decoded.port == 47801
        assert decoded.mode == "ds4"
        assert decoded.host
    finally:
        beacon.stop()
        rx.close()
