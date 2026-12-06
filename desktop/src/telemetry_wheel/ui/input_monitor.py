"""Custom-painted live input monitor: steering arc dial, analog pedals, and active buttons."""

from __future__ import annotations

from PySide6.QtCore import QRectF, Qt
from PySide6.QtGui import QColor, QFont, QPainter, QPen
from PySide6.QtWidgets import (
    QFrame,
    QGridLayout,
    QHBoxLayout,
    QLabel,
    QVBoxLayout,
    QWidget,
)

from telemetry_wheel.config import WHEEL_BUTTON_NAMES
from telemetry_wheel.gamepad.base import BUTTON_BIT_TO_NAME, GamepadState
from telemetry_wheel.telemetry.listener import TelemetrySnapshot
from telemetry_wheel.ui.theme import (
    ACCENT_CYAN,
    ACCENT_GREEN,
    ACCENT_RED,
    BG_ELEVATED,
    BORDER_SUBTLE,
)


class SteeringDialWidget(QWidget):
    """Minimal motorsport steering arc gauge showing normalized steering [-1.0 .. +1.0]."""

    def __init__(self) -> None:
        super().__init__()
        self._steer = 0.0
        self.setMinimumSize(170, 130)

    def set_steer(self, value: float) -> None:
        clamped = max(-1.0, min(1.0, value))
        if abs(clamped - self._steer) > 1e-3:
            self._steer = clamped
            self.update()

    def paintEvent(self, _event: object) -> None:
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)

        w, h = self.width(), self.height()
        size = min(w - 24, (h - 24) * 1.45)
        rect = QRectF((w - size) / 2.0, (h - size) / 2.0 + 10, size, size)

        # Background track arc (-135° to +135° around top)
        track_pen = QPen(QColor(BORDER_SUBTLE), 10, Qt.PenStyle.SolidLine, Qt.PenCapStyle.RoundCap)
        p.setPen(track_pen)
        p.drawArc(rect, -45 * 16, 270 * 16)

        # Active steering sweep from top (90°)
        span_deg = -self._steer * 135.0
        active_pen = QPen(QColor(ACCENT_CYAN), 10, Qt.PenStyle.SolidLine, Qt.PenCapStyle.RoundCap)
        p.setPen(active_pen)
        p.drawArc(rect, 90 * 16, int(span_deg * 16))

        # Center text readout
        p.setPen(QColor("#EBF7FA"))
        font = QFont("Segoe UI", 18, QFont.Weight.Bold)
        p.setFont(font)
        pct = int(round(self._steer * 100))
        sign = "+" if pct > 0 else ""
        p.drawText(rect, Qt.AlignmentFlag.AlignCenter, f"{sign}{pct}%")

        p.setPen(QColor("#7FA0B2"))
        p.setFont(QFont("Segoe UI", 9, QFont.Weight.DemiBold))
        p.drawText(
            QRectF(0, h - 22, w, 18),
            Qt.AlignmentFlag.AlignCenter,
            "STEERING AXIS",
        )
        p.end()


class VerticalPedalBar(QWidget):
    """Vertical analog pedal fill gauge (0..100%)."""

    def __init__(self, label: str, accent_hex: str) -> None:
        super().__init__()
        self._label = label
        self._accent = QColor(accent_hex)
        self._value = 0.0
        self.setFixedSize(64, 130)

    def set_value(self, value: float) -> None:
        clamped = max(0.0, min(1.0, value))
        if abs(clamped - self._value) > 1e-3:
            self._value = clamped
            self.update()

    def paintEvent(self, _event: object) -> None:
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        w, h = self.width(), self.height()

        bar_rect = QRectF(14, 18, w - 28, h - 42)
        p.setPen(QPen(QColor(BORDER_SUBTLE), 1.5))
        p.setBrush(QColor(BG_ELEVATED))
        p.drawRoundedRect(bar_rect, 8, 8)

        if self._value > 0.005:
            fill_h = (bar_rect.height() - 4) * self._value
            fill_rect = QRectF(
                bar_rect.left() + 2,
                bar_rect.bottom() - 2 - fill_h,
                bar_rect.width() - 4,
                fill_h,
            )
            p.setPen(Qt.PenStyle.NoPen)
            p.setBrush(self._accent)
            p.drawRoundedRect(fill_rect, 6, 6)

        p.setPen(QColor("#7FA0B2"))
        p.setFont(QFont("Segoe UI", 8, QFont.Weight.Bold))
        p.drawText(QRectF(0, 0, w, 16), Qt.AlignmentFlag.AlignCenter, self._label)

        p.setPen(QColor("#EBF7FA"))
        p.setFont(QFont("Consolas", 10, QFont.Weight.Bold))
        p.drawText(
            QRectF(0, h - 20, w, 18),
            Qt.AlignmentFlag.AlignCenter,
            f"{int(round(self._value * 100))}",
        )
        p.end()


class InputMonitor(QFrame):
    """Displays live steering dial, brake/throttle bars, button pills, and F1 telemetry summary."""

    def __init__(self) -> None:
        super().__init__()
        self.setObjectName("Card")

        root = QVBoxLayout(self)
        root.setContentsMargins(16, 14, 16, 14)
        root.setSpacing(12)

        title_row = QHBoxLayout()
        title = QLabel("LIVE CONTROLLER & F1 25 TELEMETRY")
        title.setObjectName("SectionTitle")
        self._tel_badge = QLabel("F1 UDP IDLE")
        self._tel_badge.setObjectName("BadgeIdle")
        title_row.addWidget(title)
        title_row.addStretch()
        title_row.addWidget(self._tel_badge)
        root.addLayout(title_row)

        gauges_row = QHBoxLayout()
        gauges_row.setSpacing(16)
        self._brake_bar = VerticalPedalBar("BRAKE", ACCENT_RED)
        self._steer_dial = SteeringDialWidget()
        self._throttle_bar = VerticalPedalBar("THROTTLE", ACCENT_CYAN)

        gauges_row.addWidget(self._brake_bar)
        gauges_row.addWidget(self._steer_dial, stretch=1)
        gauges_row.addWidget(self._throttle_bar)

        # Mini live telemetry readout beside gauges
        tel_col = QVBoxLayout()
        tel_col.setSpacing(4)
        self._gear_speed = QLabel("G N   0 km/h")
        self._gear_speed.setObjectName("HeroValue")
        self._rpm_drs = QLabel("RPM: 0  |  DRS: OFF  |  ERS: 0%")
        self._rpm_drs.setStyleSheet("font-family: Consolas, monospace; font-size: 12px;")
        self._lap_info = QLabel("LAP: 0/0  |  POS: P0  |  FUEL: 0.0 kg")
        self._lap_info.setObjectName("Muted")
        self._udp_rate = QLabel("UDP Rate: 0 pkt/s")
        self._udp_rate.setObjectName("Muted")
        tel_col.addWidget(self._gear_speed)
        tel_col.addWidget(self._rpm_drs)
        tel_col.addWidget(self._lap_info)
        tel_col.addWidget(self._udp_rate)
        tel_col.addStretch()
        gauges_row.addLayout(tel_col, stretch=1)

        root.addLayout(gauges_row)

        # Active button grid
        grid = QGridLayout()
        grid.setSpacing(6)
        self._pills: dict[str, QLabel] = {}
        for idx, name in enumerate(WHEEL_BUTTON_NAMES):
            pill = QLabel(name.replace("_", " "))
            pill.setAlignment(Qt.AlignmentFlag.AlignCenter)
            pill.setObjectName("ButtonPill")
            grid.addWidget(pill, idx // 7, idx % 7)
            self._pills[name] = pill
        root.addLayout(grid)

    def update_state(self, pad: GamepadState, tel: TelemetrySnapshot) -> None:
        self._steer_dial.set_steer(pad.steer)
        self._brake_bar.set_value(pad.brake)
        self._throttle_bar.set_value(pad.throttle)

        for flag, name in BUTTON_BIT_TO_NAME:
            pill = self._pills[name]
            want = "ButtonPillActive" if (pad.buttons & flag) else "ButtonPill"
            if pill.objectName() != want:
                pill.setObjectName(want)
                pill.style().unpolish(pill)
                pill.style().polish(pill)

        if tel.active:
            self._tel_badge.setText(f"F1 {tel.packet_format} LIVE")
            self._tel_badge.setObjectName("BadgeOk")
            gear_txt = "R" if tel.gear < 0 else ("N" if tel.gear == 0 else str(tel.gear))
            self._gear_speed.setText(f"G {gear_txt}   {tel.speed_kph} km/h")
            self._rpm_drs.setText(
                f"RPM: {tel.rpm:,} ({tel.rev_pct}%)  |  "
                f"DRS: {tel.drs_state.name}  |  ERS: {tel.ers_pct}%"
            )
            self._lap_info.setText(
                f"LAP: {tel.lap}/{tel.total_laps}  |  POS: P{tel.pos}  |  "
                f"FUEL: {tel.fuel_kg:.1f} kg ({tel.fuel_laps:.1f}L)"
            )
            self._udp_rate.setText(
                f"UDP Rate: {tel.packets_per_sec:.0f} pkt/s  |  "
                f"Haptics: {tel.haptic_flags.name or 'NONE'}"
            )
        else:
            self._tel_badge.setText("F1 UDP IDLE")
            self._tel_badge.setObjectName("BadgeIdle")
            self._udp_rate.setText("Waiting for F1 25 UDP telemetry on configured port...")
        self._tel_badge.style().unpolish(self._tel_badge)
        self._tel_badge.style().polish(self._tel_badge)

        _ = ACCENT_GREEN
