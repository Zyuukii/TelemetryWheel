"""Dark obsidian & cyan-teal motorsport QSS theme for the Desktop Companion GUI."""

from __future__ import annotations

BG_DARK = "#060C11"
BG_CARD = "#0C1720"
BG_ELEVATED = "#122330"
BORDER_SUBTLE = "#1B3544"
ACCENT_CYAN = "#1BE6D8"
ACCENT_GREEN = "#2CE57C"
ACCENT_RED = "#FF4D5E"
ACCENT_AMBER = "#FFB020"
TEXT_PRIMARY = "#EBF7FA"
TEXT_MUTED = "#7FA0B2"

APP_STYLESHEET = f"""
QMainWindow, QDialog {{
    background-color: {BG_DARK};
    color: {TEXT_PRIMARY};
    font-family: "Segoe UI", "Inter", sans-serif;
    font-size: 13px;
}}
QFrame#Card {{
    background-color: {BG_CARD};
    border: 1px solid {BORDER_SUBTLE};
    border-radius: 12px;
}}
QFrame#WarnBanner {{
    background-color: #2B1D0A;
    border: 1px solid {ACCENT_AMBER};
    border-radius: 8px;
}}
QLabel {{
    color: {TEXT_PRIMARY};
    background: transparent;
}}
QLabel#Muted {{
    color: {TEXT_MUTED};
    font-size: 12px;
}}
QLabel#SectionTitle {{
    color: {ACCENT_CYAN};
    font-size: 12px;
    font-weight: 700;
    letter-spacing: 1.2px;
}}
QLabel#HeroValue {{
    color: {TEXT_PRIMARY};
    font-size: 28px;
    font-weight: 800;
}}
QLabel#BadgeOk {{
    background-color: #0D3324;
    color: {ACCENT_GREEN};
    border: 1px solid {ACCENT_GREEN};
    border-radius: 10px;
    padding: 3px 10px;
    font-weight: 700;
    font-size: 11px;
}}
QLabel#BadgeIdle {{
    background-color: {BG_ELEVATED};
    color: {TEXT_MUTED};
    border: 1px solid {BORDER_SUBTLE};
    border-radius: 10px;
    padding: 3px 10px;
    font-weight: 700;
    font-size: 11px;
}}
QLabel#ButtonPill {{
    background-color: {BG_ELEVATED};
    color: {TEXT_MUTED};
    border: 1px solid {BORDER_SUBTLE};
    border-radius: 6px;
    padding: 4px 8px;
    font-size: 11px;
    font-weight: 600;
}}
QLabel#ButtonPillActive {{
    background-color: #0E3D42;
    color: {ACCENT_CYAN};
    border: 1px solid {ACCENT_CYAN};
    border-radius: 6px;
    padding: 4px 8px;
    font-size: 11px;
    font-weight: 700;
}}
QPushButton {{
    background-color: {BG_ELEVATED};
    color: {TEXT_PRIMARY};
    border: 1px solid {BORDER_SUBTLE};
    border-radius: 8px;
    padding: 7px 14px;
    font-weight: 600;
}}
QPushButton:hover {{
    border-color: {ACCENT_CYAN};
    background-color: #162E3D;
}}
QPushButton#PrimaryButton {{
    background-color: #0E454A;
    color: {ACCENT_CYAN};
    border: 1px solid {ACCENT_CYAN};
}}
QPushButton#PrimaryButton:hover {{
    background-color: #135A60;
}}
QPushButton#DangerButton {{
    background-color: #3A141C;
    color: {ACCENT_RED};
    border: 1px solid {ACCENT_RED};
}}
QComboBox {{
    background-color: {BG_ELEVATED};
    color: {TEXT_PRIMARY};
    border: 1px solid {BORDER_SUBTLE};
    border-radius: 6px;
    padding: 5px 10px;
}}
QComboBox QAbstractItemView {{
    background-color: {BG_CARD};
    color: {TEXT_PRIMARY};
    selection-background-color: #0E454A;
    selection-color: {ACCENT_CYAN};
}}
"""
