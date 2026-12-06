"""Main PySide6 window for the TelemetryWheel Windows Desktop Companion."""

from __future__ import annotations

import sys

from PySide6.QtCore import QTimer
from PySide6.QtGui import QAction, QCloseEvent
from PySide6.QtWidgets import (
    QApplication,
    QComboBox,
    QFrame,
    QHBoxLayout,
    QLabel,
    QMainWindow,
    QMenu,
    QPushButton,
    QStyle,
    QSystemTrayIcon,
    QVBoxLayout,
    QWidget,
)

from telemetry_wheel.config import AppConfig, ControllerMode
from telemetry_wheel.gamepad.base import GamepadAdapter
from telemetry_wheel.gamepad.vigem import create_gamepad_adapter
from telemetry_wheel.net.discovery import DiscoveryBroadcaster, detect_lan_ip
from telemetry_wheel.net.server import UdpWheelServer
from telemetry_wheel.telemetry.listener import TelemetryListener
from telemetry_wheel.telemetry.simulator import DemoLapSimulator
from telemetry_wheel.ui.binding_dialog import BindingDialog
from telemetry_wheel.ui.input_monitor import InputMonitor
from telemetry_wheel.ui.pairing_panel import PairingPanel
from telemetry_wheel.ui.theme import APP_STYLESHEET


class MainWindow(QMainWindow):
    """Native dark motorsport Desktop Companion window with 30 Hz UI sync."""

    def __init__(
        self,
        config: AppConfig,
        force_mock: bool = False,
        start_demo: bool = False,
        start_networking: bool = True,
    ) -> None:
        super().__init__()
        self.setWindowTitle("TelemetryWheel — F1 25 Desktop Companion")
        self.setMinimumSize(780, 610)

        self._config = config
        self._force_mock = force_mock
        self._adapter: GamepadAdapter = create_gamepad_adapter(
            mode=config.controller_mode,
            bindings=config.active_bindings(),
            force_mock=force_mock,
        )
        self._telemetry = TelemetryListener(port=config.f1_udp_port)
        self._server = UdpWheelServer(
            adapter=self._adapter,
            telemetry=self._telemetry,
            port=config.control_port,
        )
        self._beacon = DiscoveryBroadcaster(
            control_port=config.control_port,
            discovery_port=config.discovery_port,
            mode=config.controller_mode,
        )
        self._simulator = DemoLapSimulator(target_host="127.0.0.1", target_port=config.f1_udp_port)

        self._lan_ip = detect_lan_ip()
        self._build_ui()
        self._setup_tray()

        if start_networking:
            self._telemetry.start()
            self._server.start()
            self._beacon.start()
            if start_demo:
                self._toggle_demo()

        self._ui_timer = QTimer(self)
        self._ui_timer.setInterval(33)  # ~30 Hz smooth UI refresh
        self._ui_timer.timeout.connect(self._refresh_ui)
        self._ui_timer.start()

    def _build_ui(self) -> None:
        central = QWidget()
        self.setCentralWidget(central)
        root = QVBoxLayout(central)
        root.setContentsMargins(18, 16, 18, 16)
        root.setSpacing(12)

        # ViGEmBus Warning Banner (shown only when running in Mock fallback mode)
        self._warn_banner = QFrame()
        self._warn_banner.setObjectName("WarnBanner")
        warn_layout = QHBoxLayout(self._warn_banner)
        warn_layout.setContentsMargins(12, 8, 12, 8)
        self._warn_label = QLabel("")
        self._warn_label.setWordWrap(True)
        warn_layout.addWidget(self._warn_label)
        root.addWidget(self._warn_banner)
        self._update_driver_banner()

        # Controls Bar (Virtual Controller Mode, Bindings, Demo Lap Simulator)
        ctrl_card = QFrame()
        ctrl_card.setObjectName("Card")
        ctrl_row = QHBoxLayout(ctrl_card)
        ctrl_row.setContentsMargins(16, 12, 16, 12)
        ctrl_row.setSpacing(12)

        ctrl_row.addWidget(QLabel("Virtual Gamepad:"))
        self._mode_combo = QComboBox()
        self._mode_combo.addItem("DualShock 4 (DS4 — Recommended)", "ds4")
        self._mode_combo.addItem("Xbox 360 (XInput)", "xbox360")
        m_idx = self._mode_combo.findData(self._config.controller_mode)
        if m_idx >= 0:
            self._mode_combo.setCurrentIndex(m_idx)
        self._mode_combo.currentIndexChanged.connect(self._on_mode_changed)
        ctrl_row.addWidget(self._mode_combo)

        self._bindings_btn = QPushButton("Bindings...")
        self._bindings_btn.clicked.connect(self._open_bindings)
        ctrl_row.addWidget(self._bindings_btn)

        ctrl_row.addStretch()

        self._demo_btn = QPushButton("Start Demo Lap")
        self._demo_btn.setObjectName("PrimaryButton")
        self._demo_btn.clicked.connect(self._toggle_demo)
        ctrl_row.addWidget(self._demo_btn)

        reset_btn = QPushButton("Center / Reset")
        reset_btn.clicked.connect(self._adapter.reset)
        ctrl_row.addWidget(reset_btn)

        root.addWidget(ctrl_card)

        # Pairing Panel
        self._pairing = PairingPanel(
            lan_ip=self._lan_ip,
            control_port=self._config.control_port,
            discovery_port=self._config.discovery_port,
        )
        root.addWidget(self._pairing)

        # Live Input & F1 25 Telemetry Monitor
        self._monitor = InputMonitor()
        root.addWidget(self._monitor, stretch=1)

        # Footer note for F1 25 setup
        footer = QLabel(
            f"F1 25 Setup: Options → Settings → Telemetry Settings → UDP Telemetry: ON  |  "
            f"IP: 127.0.0.1  |  Port: {self._config.f1_udp_port}  |  Format: 2025"
        )
        footer.setObjectName("Muted")
        root.addWidget(footer)

    def _setup_tray(self) -> None:
        if not QSystemTrayIcon.isSystemTrayAvailable():
            self._tray = None
            return
        icon = self.style().standardIcon(QStyle.StandardPixmap.SP_ComputerIcon)
        self._tray = QSystemTrayIcon(icon, self)
        menu = QMenu()
        show_action = QAction("Show TelemetryWheel", self)
        show_action.triggered.connect(self.showNormal)
        quit_action = QAction("Quit", self)
        quit_action.triggered.connect(self.close)
        menu.addAction(show_action)
        menu.addAction(quit_action)
        self._tray.setContextMenu(menu)
        self._tray.show()

    def _update_driver_banner(self) -> None:
        if self._adapter.driver_available:
            self._warn_banner.hide()
        else:
            self._warn_label.setText(
                f"Notice: {self._adapter.status_message}. "
                "Telemetry & gauges work normally; install ViGEmBus driver "
                "(github.com/nefarius/ViGEmBus/releases) and `pip install vgamepad` "
                "to enable native DS4 / Xbox 360 input in F1 25."
            )
            self._warn_banner.show()

    def _on_mode_changed(self) -> None:
        mode: ControllerMode = self._mode_combo.currentData()
        if mode == self._config.controller_mode:
            return
        self._config.controller_mode = mode
        self._config.save()
        new_adapter = create_gamepad_adapter(
            mode=mode,
            bindings=self._config.active_bindings(mode),
            force_mock=self._force_mock,
        )
        self._adapter = new_adapter
        self._server.set_adapter(new_adapter)
        self._beacon.set_mode(mode)
        self._update_driver_banner()

    def _open_bindings(self) -> None:
        dlg = BindingDialog(self._config, parent=self)
        if dlg.exec():
            self._adapter.set_bindings(self._config.active_bindings())

    def _toggle_demo(self) -> None:
        if self._simulator.running:
            self._simulator.stop()
            self._demo_btn.setText("Start Demo Lap")
            self._demo_btn.setObjectName("PrimaryButton")
        else:
            self._simulator.start()
            self._demo_btn.setText("Stop Demo Lap")
            self._demo_btn.setObjectName("DangerButton")
        self._demo_btn.style().unpolish(self._demo_btn)
        self._demo_btn.style().polish(self._demo_btn)

    def _refresh_ui(self) -> None:
        self._pairing.update_status(self._server.status())
        self._monitor.update_state(self._adapter.snapshot(), self._telemetry.snapshot())

    def shutdown(self) -> None:
        self._ui_timer.stop()
        self._simulator.stop()
        self._beacon.stop()
        self._server.stop()
        self._telemetry.stop()
        self._adapter.close()
        if self._tray is not None:
            self._tray.hide()

    def closeEvent(self, event: QCloseEvent) -> None:
        self.shutdown()
        super().closeEvent(event)


def run_gui(
    config: AppConfig,
    force_mock: bool = False,
    start_demo: bool = False,
) -> int:
    app = QApplication.instance() or QApplication(sys.argv)
    app.setStyleSheet(APP_STYLESHEET)
    window = MainWindow(config=config, force_mock=force_mock, start_demo=start_demo)
    window.show()
    return app.exec()
