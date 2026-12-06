"""Pairing panel displaying LAN IP, auto-discovery status, QR code, and phone connection stats."""

from __future__ import annotations

import io
import json

import qrcode
from PySide6.QtCore import Qt
from PySide6.QtGui import QGuiApplication, QPixmap
from PySide6.QtWidgets import (
    QFrame,
    QHBoxLayout,
    QLabel,
    QPushButton,
    QVBoxLayout,
)
from qrcode.image.pil import PilImage

from telemetry_wheel.net.server import ClientStatus


def make_qr_pixmap(payload: str, size_px: int = 160) -> QPixmap:
    """Render a high-contrast QR code QPixmap from a pairing JSON/URI string."""
    qr = qrcode.QRCode(
        version=1,
        error_correction=qrcode.constants.ERROR_CORRECT_M,
        box_size=6,
        border=2,
        image_factory=PilImage,
    )
    qr.add_data(payload)
    qr.make(fit=True)
    img = qr.make_image(fill_color="#060C11", back_color="#EBF7FA")
    buf = io.BytesIO()
    img.save(buf)
    pixmap = QPixmap()
    pixmap.loadFromData(buf.getvalue(), "PNG")
    return pixmap.scaled(
        size_px,
        size_px,
        Qt.AspectRatioMode.KeepAspectRatio,
        Qt.TransformationMode.FastTransformation,
    )


class PairingPanel(QFrame):
    """Shows LAN IP, UDP ports, scannable QR fallback, firewall helper, and live phone state."""

    def __init__(self, lan_ip: str, control_port: int, discovery_port: int) -> None:
        super().__init__()
        self.setObjectName("Card")
        self._lan_ip = lan_ip
        self._control_port = control_port
        self._discovery_port = discovery_port

        root = QVBoxLayout(self)
        root.setContentsMargins(16, 14, 16, 14)
        root.setSpacing(10)

        header = QHBoxLayout()
        title = QLabel("PHONE PAIRING")
        title.setObjectName("SectionTitle")
        self._status_badge = QLabel("WAITING FOR PHONE")
        self._status_badge.setObjectName("BadgeIdle")
        header.addWidget(title)
        header.addStretch()
        header.addWidget(self._status_badge)
        root.addLayout(header)

        body = QHBoxLayout()
        body.setSpacing(16)

        self._qr_label = QLabel()
        self._qr_label.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self._qr_label.setFixedSize(164, 164)
        self._qr_label.setStyleSheet(
            "background-color: #EBF7FA; border-radius: 10px; padding: 2px;"
        )
        body.addWidget(self._qr_label)

        info_col = QVBoxLayout()
        info_col.setSpacing(6)

        self._ip_label = QLabel(f"{lan_ip}:{control_port}")
        self._ip_label.setStyleSheet("font-size: 20px; font-weight: 800; color: #1BE6D8;")
        info_col.addWidget(self._ip_label)

        self._beacon_label = QLabel(
            f"LAN Auto-Discovery broadcasting on UDP :{discovery_port}\n"
            "Open TelemetryWheel on your Android phone (same Wi-Fi) for 1-tap connect."
        )
        self._beacon_label.setObjectName("Muted")
        self._beacon_label.setWordWrap(True)
        info_col.addWidget(self._beacon_label)

        self._client_stats = QLabel("Client: —  |  RX: 0 Hz  |  TX: 0 Hz")
        self._client_stats.setStyleSheet("font-family: Consolas, monospace; font-size: 12px;")
        info_col.addWidget(self._client_stats)

        btn_row = QHBoxLayout()
        copy_ip_btn = QPushButton("Copy IP")
        copy_ip_btn.clicked.connect(self._copy_ip)
        copy_fw_btn = QPushButton("Copy Firewall Rule")
        copy_fw_btn.setToolTip("Copies an Admin PowerShell command to allow UDP 47800-47801")
        copy_fw_btn.clicked.connect(self._copy_firewall_cmd)
        btn_row.addWidget(copy_ip_btn)
        btn_row.addWidget(copy_fw_btn)
        btn_row.addStretch()
        info_col.addLayout(btn_row)

        self._copy_hint = QLabel("")
        self._copy_hint.setObjectName("Muted")
        info_col.addWidget(self._copy_hint)
        info_col.addStretch()

        body.addLayout(info_col, stretch=1)
        root.addLayout(body)

        self.refresh_qr()

    def refresh_qr(self) -> None:
        payload = json.dumps(
            {"ip": self._lan_ip, "port": self._control_port, "v": 1},
            separators=(",", ":"),
        )
        self._qr_label.setPixmap(make_qr_pixmap(payload, size_px=156))

    def update_status(self, status: ClientStatus) -> None:
        if status.connected:
            self._status_badge.setText("CONNECTED")
            self._status_badge.setObjectName("BadgeOk")
            self._client_stats.setText(
                f"Client: {status.client_ip}:{status.client_port}  |  "
                f"RX: {status.rx_hz:.0f} Hz  |  TX: {status.tx_hz:.0f} Hz"
            )
        else:
            label = "WATCHDOG RESET" if status.watchdog_tripped else "WAITING FOR PHONE"
            self._status_badge.setText(label)
            self._status_badge.setObjectName("BadgeIdle")
            self._client_stats.setText(
                f"Client: —  |  Packets RX: {status.packets_received}  |  "
                f"Dropped Stale: {status.dropped_stale}"
            )
        self._status_badge.style().unpolish(self._status_badge)
        self._status_badge.style().polish(self._status_badge)

    def _copy_ip(self) -> None:
        QGuiApplication.clipboard().setText(f"{self._lan_ip}:{self._control_port}")
        self._copy_hint.setText("Copied IP:Port to clipboard.")

    def _copy_firewall_cmd(self) -> None:
        cmd = (
            f'New-NetFirewallRule -DisplayName "TelemetryWheel UDP" '
            f"-Direction Inbound -Protocol UDP "
            f"-LocalPort {self._discovery_port},{self._control_port} -Action Allow"
        )
        QGuiApplication.clipboard().setText(cmd)
        self._copy_hint.setText("Copied PowerShell firewall command (run as Admin if needed).")
