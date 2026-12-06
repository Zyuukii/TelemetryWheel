"""Integration tests for F1 25 TelemetryListener + DemoLapSimulator pipeline."""

from __future__ import annotations

import time

from telemetry_wheel.protocol import DrsState, HapticFlags
from telemetry_wheel.telemetry.listener import TelemetryListener
from telemetry_wheel.telemetry.simulator import DemoLapSimulator


def test_simulator_packets_drive_listener_snapshot_and_haptics() -> None:
    listener = TelemetryListener()
    sim = DemoLapSimulator()

    # Step 1 (t=0.5s): launching with wheelspin
    for pkt in sim.build_step_packets(0.5):
        assert listener.ingest_datagram(pkt, now=100.0)
    snap1 = listener.snapshot(now=100.1)
    assert snap1.active is True
    assert snap1.packet_format == 2025
    assert snap1.total_laps == 20
    assert snap1.lap == 5
    assert snap1.speed_kph > 90
    assert snap1.haptic_flags & HapticFlags.WHEELSPIN

    # Step during DRS straight + kerb (t=8.8s)
    sim._frame = 0  # trigger session/lap/status emission
    for pkt in sim.build_step_packets(8.8):
        listener.ingest_datagram(pkt, now=101.0)
    snap2 = listener.snapshot(now=101.1)
    assert snap2.drs_state == DrsState.ACTIVE
    assert snap2.haptic_flags & HapticFlags.DRS_ACTIVE
    assert snap2.haptic_flags & HapticFlags.KERB
    assert snap2.rumble_intensity > 100


def test_live_udp_loopback_simulator_to_listener() -> None:
    listener = TelemetryListener(bind_host="127.0.0.1", port=0)
    bound_port = listener.start()
    sim = DemoLapSimulator(target_host="127.0.0.1", target_port=bound_port, hz=60.0)
    try:
        sim.start()
        deadline = time.monotonic() + 2.0
        while time.monotonic() < deadline:
            if listener.snapshot().active:
                break
            time.sleep(0.03)
        snap = listener.snapshot()
        assert snap.active is True
        assert snap.speed_kph > 0
        assert snap.total_laps == 20
    finally:
        sim.stop()
        listener.stop()
