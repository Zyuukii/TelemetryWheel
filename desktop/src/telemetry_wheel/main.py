"""CLI & GUI entrypoint for the TelemetryWheel Windows Desktop Companion."""

from __future__ import annotations

import argparse
import sys
import time

from telemetry_wheel.config import AppConfig, ControllerMode
from telemetry_wheel.gamepad.vigem import create_gamepad_adapter
from telemetry_wheel.net.discovery import DiscoveryBroadcaster, detect_lan_ip
from telemetry_wheel.net.server import UdpWheelServer
from telemetry_wheel.telemetry.listener import TelemetryListener
from telemetry_wheel.telemetry.simulator import DemoLapSimulator


def run_headless(
    config: AppConfig,
    force_mock: bool = False,
    start_demo: bool = False,
) -> int:
    adapter = create_gamepad_adapter(
        mode=config.controller_mode,
        bindings=config.active_bindings(),
        force_mock=force_mock,
    )
    telemetry = TelemetryListener(port=config.f1_udp_port)
    server = UdpWheelServer(adapter=adapter, telemetry=telemetry, port=config.control_port)
    beacon = DiscoveryBroadcaster(
        control_port=config.control_port,
        discovery_port=config.discovery_port,
        mode=config.controller_mode,
    )
    sim = DemoLapSimulator(target_host="127.0.0.1", target_port=config.f1_udp_port)

    telemetry.start()
    server.start()
    beacon.start()
    if start_demo:
        sim.start()

    lan_ip = detect_lan_ip()
    print(f"TelemetryWheel Desktop Companion (headless) — {adapter.status_message}")
    print(
        f"  LAN IP:       {lan_ip}:{config.control_port} (Discovery UDP :{config.discovery_port})"
    )
    print(f"  F1 25 UDP:    127.0.0.1:{config.f1_udp_port}")
    if start_demo:
        print("  Demo Lap Sim: ACTIVE")
    print("Press Ctrl+C to stop.")

    try:
        while True:
            time.sleep(0.5)
    except KeyboardInterrupt:
        print("\nShutting down...")
    finally:
        sim.stop()
        beacon.stop()
        server.stop()
        telemetry.stop()
        adapter.close()
    return 0


def cli(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="TelemetryWheel Desktop Companion")
    parser.add_argument("--headless", action="store_true", help="Run without Qt GUI window")
    parser.add_argument("--demo", action="store_true", help="Start built-in F1 25 Demo Lap sim")
    parser.add_argument("--mock", action="store_true", help="Force MockGamepadAdapter")
    parser.add_argument("--mode", choices=["ds4", "xbox360"], default=None)
    parser.add_argument("--port", type=int, default=None, help="Control UDP port (default 47801)")
    parser.add_argument("--f1-port", type=int, default=None, help="F1 25 UDP port (default 20777)")
    args = parser.parse_args(argv)

    config = AppConfig.load()
    if args.mode is not None:
        mode: ControllerMode = args.mode
        config.controller_mode = mode
    if args.port is not None:
        config.control_port = args.port
    if args.f1_port is not None:
        config.f1_udp_port = args.f1_port

    if args.headless:
        return run_headless(config=config, force_mock=args.mock, start_demo=args.demo)

    from telemetry_wheel.ui.main_window import run_gui

    return run_gui(config=config, force_mock=args.mock, start_demo=args.demo)


if __name__ == "__main__":
    sys.exit(cli())
