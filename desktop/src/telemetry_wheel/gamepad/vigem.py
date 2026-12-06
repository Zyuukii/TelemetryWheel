"""ViGEmBus virtual DS4 & Xbox 360 adapters via `vgamepad` with safe Mock fallback.

AI-developed module: translates normalized TelemetryWheel inputs (steering [-1..1],
analog throttle/brake [0..1], and 14-bit WheelButton bitmasks) into real Windows
DualShock 4 or Xbox 360 HID reports through the ViGEmBus kernel driver.
"""

from __future__ import annotations

import threading
from typing import Any

from telemetry_wheel.config import ControllerMode, get_preset_bindings
from telemetry_wheel.gamepad.base import GamepadAdapter, GamepadState, resolve_target_buttons
from telemetry_wheel.gamepad.mock import MockGamepadAdapter
from telemetry_wheel.protocol import WheelButton, clamp_axis


class ViGEmDS4Adapter(GamepadAdapter):
    """Virtual DualShock 4 controller backed by ViGEmBus (`vgamepad.VDS4Gamepad`)."""

    def __init__(self, vg_module: Any, bindings: dict[str, str]) -> None:
        self._vg = vg_module
        self._pad = vg_module.VDS4Gamepad()
        self.mode: ControllerMode = "ds4"
        self.driver_available = True
        self.status_message = "ViGEmBus Active (DualShock 4)"
        self._bindings = dict(bindings)
        self._lock = threading.Lock()
        self._state = GamepadState(
            mode="ds4",
            driver_available=True,
            status_message=self.status_message,
        )
        self._held_targets: frozenset[str] = frozenset()
        # Map standard DS4 face/shoulder/stick buttons (written into report.wButtons)
        b = vg_module.DS4_BUTTONS
        self._button_map: dict[str, Any] = {
            "R1": b.DS4_BUTTON_SHOULDER_RIGHT,
            "L1": b.DS4_BUTTON_SHOULDER_LEFT,
            "TRIANGLE": b.DS4_BUTTON_TRIANGLE,
            "CIRCLE": b.DS4_BUTTON_CIRCLE,
            "SQUARE": b.DS4_BUTTON_SQUARE,
            "CROSS": b.DS4_BUTTON_CROSS,
            "L3": b.DS4_BUTTON_THUMB_LEFT,
            "R3": b.DS4_BUTTON_THUMB_RIGHT,
            "SHARE": b.DS4_BUTTON_SHARE,
            "OPTIONS": b.DS4_BUTTON_OPTIONS,
        }
        # DS4 Touchpad click lives in report.bSpecial (not wButtons); F1 25 blocks
        # binding the SHARE button, so LOOK defaults to TOUCHPAD for Flashback/Rewind.
        sb = getattr(vg_module, "DS4_SPECIAL_BUTTONS", None)
        self._special_map: dict[str, Any] = (
            {"TOUCHPAD": sb.DS4_SPECIAL_BUTTON_TOUCHPAD} if sb is not None else {}
        )
        # DS4 encodes the D-pad as a 4-bit hat switch direction in the low nibble of wButtons
        d = vg_module.DS4_DPAD_DIRECTIONS
        self._dpad_lookup = {
            (True, False, False, False): d.DS4_BUTTON_DPAD_NORTH,
            (True, False, False, True): d.DS4_BUTTON_DPAD_NORTHEAST,
            (False, False, False, True): d.DS4_BUTTON_DPAD_EAST,
            (False, True, False, True): d.DS4_BUTTON_DPAD_SOUTHEAST,
            (False, True, False, False): d.DS4_BUTTON_DPAD_SOUTH,
            (False, True, True, False): d.DS4_BUTTON_DPAD_SOUTHWEST,
            (False, False, True, False): d.DS4_BUTTON_DPAD_WEST,
            (True, False, True, False): d.DS4_BUTTON_DPAD_NORTHWEST,
        }
        self._dpad_none = d.DS4_BUTTON_DPAD_NONE

    def apply(
        self,
        steer: float,
        throttle: float,
        brake: float,
        buttons: WheelButton,
    ) -> None:
        s = clamp_axis(steer, -1.0, 1.0)
        th = clamp_axis(throttle, 0.0, 1.0)
        br = clamp_axis(brake, 0.0, 1.0)
        # Apply only button state transitions (diffing against _held_targets) before
        # flushing one atomic HID report via self._pad.update() for minimal latency.
        with self._lock:
            targets = resolve_target_buttons(buttons, self._bindings)
            self._pad.left_joystick_float(x_value_float=s, y_value_float=0.0)
            self._pad.right_trigger_float(value_float=th)
            self._pad.left_trigger_float(value_float=br)

            # Release buttons that are no longer held
            for name in self._held_targets - targets:
                btn = self._button_map.get(name)
                if btn is not None:
                    self._pad.release_button(button=btn)
                sbtn = self._special_map.get(name)
                if sbtn is not None:
                    self._pad.release_special_button(special_button=sbtn)
            # Press newly activated buttons
            for name in targets - self._held_targets:
                btn = self._button_map.get(name)
                if btn is not None:
                    self._pad.press_button(button=btn)
                sbtn = self._special_map.get(name)
                if sbtn is not None:
                    self._pad.press_special_button(special_button=sbtn)

            dpad_key = (
                "DPAD_UP" in targets,
                "DPAD_DOWN" in targets,
                "DPAD_LEFT" in targets,
                "DPAD_RIGHT" in targets,
            )
            self._pad.directional_pad(direction=self._dpad_lookup.get(dpad_key, self._dpad_none))
            self._pad.update()

            self._held_targets = targets
            self._state = GamepadState(
                steer=s,
                throttle=th,
                brake=br,
                buttons=buttons,
                active_targets=targets,
                mode="ds4",
                driver_available=True,
                status_message=self.status_message,
            )

    def reset(self) -> None:
        with self._lock:
            self._pad.reset()
            self._pad.update()
            self._held_targets = frozenset()
            self._state = GamepadState(
                mode="ds4",
                driver_available=True,
                status_message=self.status_message,
            )

    def set_bindings(self, bindings: dict[str, str]) -> None:
        with self._lock:
            self._bindings = dict(bindings)

    def snapshot(self) -> GamepadState:
        with self._lock:
            return self._state


class ViGEmXboxAdapter(GamepadAdapter):
    """Virtual Xbox 360 controller backed by ViGEmBus (`vgamepad.VX360Gamepad`)."""

    def __init__(self, vg_module: Any, bindings: dict[str, str]) -> None:
        self._vg = vg_module
        self._pad = vg_module.VX360Gamepad()
        self.mode: ControllerMode = "xbox360"
        self.driver_available = True
        self.status_message = "ViGEmBus Active (Xbox 360)"
        self._bindings = dict(bindings)
        self._lock = threading.Lock()
        self._state = GamepadState(
            mode="xbox360",
            driver_available=True,
            status_message=self.status_message,
        )
        self._held_targets: frozenset[str] = frozenset()
        b = vg_module.XUSB_BUTTON
        self._button_map: dict[str, Any] = {
            "RB": b.XUSB_GAMEPAD_RIGHT_SHOULDER,
            "LB": b.XUSB_GAMEPAD_LEFT_SHOULDER,
            "Y": b.XUSB_GAMEPAD_Y,
            "B": b.XUSB_GAMEPAD_B,
            "X": b.XUSB_GAMEPAD_X,
            "A": b.XUSB_GAMEPAD_A,
            "LS": b.XUSB_GAMEPAD_LEFT_THUMB,
            "RS": b.XUSB_GAMEPAD_RIGHT_THUMB,
            "BACK": b.XUSB_GAMEPAD_BACK,
            "START": b.XUSB_GAMEPAD_START,
            "DPAD_UP": b.XUSB_GAMEPAD_DPAD_UP,
            "DPAD_DOWN": b.XUSB_GAMEPAD_DPAD_DOWN,
            "DPAD_LEFT": b.XUSB_GAMEPAD_DPAD_LEFT,
            "DPAD_RIGHT": b.XUSB_GAMEPAD_DPAD_RIGHT,
        }

    def apply(
        self,
        steer: float,
        throttle: float,
        brake: float,
        buttons: WheelButton,
    ) -> None:
        s = clamp_axis(steer, -1.0, 1.0)
        th = clamp_axis(throttle, 0.0, 1.0)
        br = clamp_axis(brake, 0.0, 1.0)
        with self._lock:
            targets = resolve_target_buttons(buttons, self._bindings)
            self._pad.left_joystick_float(x_value_float=s, y_value_float=0.0)
            self._pad.right_trigger_float(value_float=th)
            self._pad.left_trigger_float(value_float=br)

            for name in self._held_targets - targets:
                btn = self._button_map.get(name)
                if btn is not None:
                    self._pad.release_button(button=btn)
            for name in targets - self._held_targets:
                btn = self._button_map.get(name)
                if btn is not None:
                    self._pad.press_button(button=btn)
            self._pad.update()

            self._held_targets = targets
            self._state = GamepadState(
                steer=s,
                throttle=th,
                brake=br,
                buttons=buttons,
                active_targets=targets,
                mode="xbox360",
                driver_available=True,
                status_message=self.status_message,
            )

    def reset(self) -> None:
        with self._lock:
            self._pad.reset()
            self._pad.update()
            self._held_targets = frozenset()
            self._state = GamepadState(
                mode="xbox360",
                driver_available=True,
                status_message=self.status_message,
            )

    def set_bindings(self, bindings: dict[str, str]) -> None:
        with self._lock:
            self._bindings = dict(bindings)

    def snapshot(self) -> GamepadState:
        with self._lock:
            return self._state


def create_gamepad_adapter(
    mode: ControllerMode = "ds4",
    bindings: dict[str, str] | None = None,
    force_mock: bool = False,
) -> GamepadAdapter:
    """Create a ViGEmBus gamepad adapter, falling back cleanly to MockGamepadAdapter."""
    resolved = dict(bindings) if bindings is not None else get_preset_bindings(mode, "standard_f1")
    if force_mock:
        return MockGamepadAdapter(mode=mode, bindings=resolved, status_message="Mock mode (forced)")

    try:
        import vgamepad as vg  # type: ignore[import-not-found]
    except Exception:
        return MockGamepadAdapter(
            mode=mode,
            bindings=resolved,
            status_message="Mock mode — install ViGEmBus driver & `pip install vgamepad`",
        )

    try:
        if mode == "xbox360":
            return ViGEmXboxAdapter(vg, resolved)
        return ViGEmDS4Adapter(vg, resolved)
    except Exception as exc:
        return MockGamepadAdapter(
            mode=mode,
            bindings=resolved,
            status_message=f"Mock mode — ViGEmBus unavailable ({exc})",
        )
