"""Desktop Companion configuration, controller binding presets, and JSON persistence."""

from __future__ import annotations

from pathlib import Path
from typing import Literal

from pydantic import BaseModel, Field

from telemetry_wheel.protocol import (
    DEFAULT_CONTROL_PORT,
    DEFAULT_DISCOVERY_PORT,
    DEFAULT_F1_UDP_PORT,
)

ControllerMode = Literal["ds4", "xbox360"]
BindingPresetName = Literal["standard_f1", "simplified", "custom"]

WHEEL_BUTTON_NAMES: tuple[str, ...] = (
    "GEAR_UP",
    "GEAR_DOWN",
    "DRS",
    "ERS",
    "MFD",
    "PIT",
    "RADIO",
    "LOOK",
    "CLUTCH_RELEASE",
    "DPAD_UP",
    "DPAD_DOWN",
    "DPAD_LEFT",
    "DPAD_RIGHT",
    "PAUSE",
)

DS4_TARGET_BUTTONS: tuple[str, ...] = (
    "R1",
    "L1",
    "TRIANGLE",
    "CIRCLE",
    "SQUARE",
    "CROSS",
    "L3",
    "R3",
    "SHARE",
    "OPTIONS",
    "TOUCHPAD",
    "DPAD_UP",
    "DPAD_DOWN",
    "DPAD_LEFT",
    "DPAD_RIGHT",
    "NONE",
)

XBOX_TARGET_BUTTONS: tuple[str, ...] = (
    "RB",
    "LB",
    "Y",
    "B",
    "X",
    "A",
    "LS",
    "RS",
    "BACK",
    "START",
    "DPAD_UP",
    "DPAD_DOWN",
    "DPAD_LEFT",
    "DPAD_RIGHT",
    "NONE",
)

STANDARD_F1_DS4: dict[str, str] = {
    "GEAR_UP": "R1",
    "GEAR_DOWN": "L1",
    "DRS": "TRIANGLE",
    "ERS": "SQUARE",
    "MFD": "CIRCLE",
    "PIT": "L3",
    "RADIO": "R3",
    "LOOK": "TOUCHPAD",
    "CLUTCH_RELEASE": "CROSS",
    "DPAD_UP": "DPAD_UP",
    "DPAD_DOWN": "DPAD_DOWN",
    "DPAD_LEFT": "DPAD_LEFT",
    "DPAD_RIGHT": "DPAD_RIGHT",
    "PAUSE": "OPTIONS",
}

STANDARD_F1_XBOX: dict[str, str] = {
    "GEAR_UP": "RB",
    "GEAR_DOWN": "LB",
    "DRS": "Y",
    "ERS": "X",
    "MFD": "B",
    "PIT": "LS",
    "RADIO": "RS",
    "LOOK": "BACK",
    "CLUTCH_RELEASE": "A",
    "DPAD_UP": "DPAD_UP",
    "DPAD_DOWN": "DPAD_DOWN",
    "DPAD_LEFT": "DPAD_LEFT",
    "DPAD_RIGHT": "DPAD_RIGHT",
    "PAUSE": "START",
}

SIMPLIFIED_DS4: dict[str, str] = {
    **STANDARD_F1_DS4,
    "GEAR_UP": "CROSS",
    "GEAR_DOWN": "SQUARE",
    "ERS": "R1",
    "CLUTCH_RELEASE": "L1",
}

SIMPLIFIED_XBOX: dict[str, str] = {
    **STANDARD_F1_XBOX,
    "GEAR_UP": "A",
    "GEAR_DOWN": "X",
    "ERS": "RB",
    "CLUTCH_RELEASE": "LB",
}

DEFAULT_CONFIG_PATH = Path.home() / ".telemetry_wheel" / "config.json"


def get_preset_bindings(mode: ControllerMode, preset: BindingPresetName) -> dict[str, str]:
    if mode == "ds4":
        if preset == "simplified":
            return dict(SIMPLIFIED_DS4)
        return dict(STANDARD_F1_DS4)
    if preset == "simplified":
        return dict(SIMPLIFIED_XBOX)
    return dict(STANDARD_F1_XBOX)


class AppConfig(BaseModel):
    controller_mode: ControllerMode = "ds4"
    f1_udp_port: int = Field(default=DEFAULT_F1_UDP_PORT, ge=1024, le=65535)
    control_port: int = Field(default=DEFAULT_CONTROL_PORT, ge=1024, le=65535)
    discovery_port: int = Field(default=DEFAULT_DISCOVERY_PORT, ge=1024, le=65535)
    active_preset: BindingPresetName = "standard_f1"
    custom_ds4_bindings: dict[str, str] = Field(default_factory=lambda: dict(STANDARD_F1_DS4))
    custom_xbox_bindings: dict[str, str] = Field(default_factory=lambda: dict(STANDARD_F1_XBOX))
    minimize_to_tray: bool = False

    def active_bindings(self, mode: ControllerMode | None = None) -> dict[str, str]:
        target_mode = mode or self.controller_mode
        if self.active_preset == "custom":
            base = get_preset_bindings(target_mode, "standard_f1")
            overrides = (
                self.custom_ds4_bindings if target_mode == "ds4" else self.custom_xbox_bindings
            )
            base.update(overrides)
            return base
        return get_preset_bindings(target_mode, self.active_preset)

    def set_custom_binding(
        self, wheel_button: str, target_button: str, mode: ControllerMode | None = None
    ) -> None:
        if wheel_button not in WHEEL_BUTTON_NAMES:
            raise ValueError(f"Unknown wheel button: {wheel_button}")
        target_mode = mode or self.controller_mode
        valid_targets = DS4_TARGET_BUTTONS if target_mode == "ds4" else XBOX_TARGET_BUTTONS
        if target_button not in valid_targets:
            raise ValueError(f"Invalid {target_mode} target button: {target_button}")
        if target_mode == "ds4":
            self.custom_ds4_bindings[wheel_button] = target_button
        else:
            self.custom_xbox_bindings[wheel_button] = target_button
        self.active_preset = "custom"

    def save(self, path: Path = DEFAULT_CONFIG_PATH) -> None:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(self.model_dump_json(indent=2), encoding="utf-8")

    @classmethod
    def load(cls, path: Path = DEFAULT_CONFIG_PATH) -> AppConfig:
        if not path.exists():
            return cls()
        try:
            return cls.model_validate_json(path.read_text(encoding="utf-8"))
        except Exception:
            return cls()
