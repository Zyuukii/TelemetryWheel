"""In-memory MockGamepadAdapter used in tests and when ViGEmBus is not installed."""

from __future__ import annotations

import threading

from telemetry_wheel.config import ControllerMode, get_preset_bindings
from telemetry_wheel.gamepad.base import GamepadAdapter, GamepadState, resolve_target_buttons
from telemetry_wheel.protocol import WheelButton, clamp_axis


class MockGamepadAdapter(GamepadAdapter):
    """Thread-safe virtual controller mock that tracks all state changes without ViGEmBus."""

    def __init__(
        self,
        mode: ControllerMode = "ds4",
        bindings: dict[str, str] | None = None,
        status_message: str = "Mock mode (ViGEmBus not active)",
    ) -> None:
        self.mode: ControllerMode = mode
        self.driver_available: bool = False
        self.status_message: str = status_message
        self._bindings: dict[str, str] = (
            dict(bindings) if bindings is not None else get_preset_bindings(mode, "standard_f1")
        )
        self._lock = threading.Lock()
        self._steer = 0.0
        self._throttle = 0.0
        self._brake = 0.0
        self._buttons = WheelButton.NONE
        self._targets: frozenset[str] = frozenset()
        self.apply_count = 0
        self.reset_count = 0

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
            self._steer = s
            self._throttle = th
            self._brake = br
            self._buttons = buttons
            self._targets = resolve_target_buttons(buttons, self._bindings)
            self.apply_count += 1

    def reset(self) -> None:
        with self._lock:
            self._steer = 0.0
            self._throttle = 0.0
            self._brake = 0.0
            self._buttons = WheelButton.NONE
            self._targets = frozenset()
            self.reset_count += 1

    def set_bindings(self, bindings: dict[str, str]) -> None:
        with self._lock:
            self._bindings = dict(bindings)
            self._targets = resolve_target_buttons(self._buttons, self._bindings)

    def snapshot(self) -> GamepadState:
        with self._lock:
            return GamepadState(
                steer=self._steer,
                throttle=self._throttle,
                brake=self._brake,
                buttons=self._buttons,
                active_targets=self._targets,
                mode=self.mode,
                driver_available=self.driver_available,
                status_message=self.status_message,
            )
