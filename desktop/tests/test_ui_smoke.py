"""Offscreen PySide6 smoke tests verifying Desktop Companion GUI widgets instantiate cleanly."""

from __future__ import annotations

import os

from PySide6.QtWidgets import QApplication

from telemetry_wheel.config import AppConfig
from telemetry_wheel.gamepad.base import GamepadState
from telemetry_wheel.net.server import ClientStatus
from telemetry_wheel.protocol import DrsState, HapticFlags, WheelButton
from telemetry_wheel.telemetry.listener import TelemetrySnapshot
from telemetry_wheel.ui.binding_dialog import BindingDialog
from telemetry_wheel.ui.main_window import MainWindow


def _ensure_qapp() -> QApplication:
    os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")
    app = QApplication.instance()
    if app is None:
        app = QApplication([])
    assert isinstance(app, QApplication)
    return app


def test_main_window_and_binding_dialog_smoke() -> None:
    _ensure_qapp()
    cfg = AppConfig()
    win = MainWindow(config=cfg, force_mock=True, start_demo=False, start_networking=False)
    try:
        win._pairing.update_status(
            ClientStatus(connected=True, client_ip="192.168.1.50", client_port=51234, rx_hz=100.0)
        )
        win._monitor.update_state(
            GamepadState(steer=0.35, throttle=0.88, brake=0.1, buttons=WheelButton.DRS),
            TelemetrySnapshot(
                speed_kph=265,
                gear=7,
                drs_state=DrsState.ACTIVE,
                rpm=11900,
                rev_pct=88,
                lap=5,
                total_laps=20,
                pos=4,
                ers_pct=70,
                haptic_flags=HapticFlags.DRS_ACTIVE,
                packet_format=2025,
                packets_per_sec=60.0,
                active=True,
            ),
        )
        dlg = BindingDialog(cfg, parent=win)
        assert dlg.windowTitle().endswith("DS4")
        dlg.close()
    finally:
        win.shutdown()
        win.close()
