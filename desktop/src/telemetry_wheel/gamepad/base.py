"""Abstract GamepadAdapter interface and immutable snapshot state."""

from __future__ import annotations

from abc import ABC, abstractmethod
from dataclasses import dataclass

from telemetry_wheel.config import ControllerMode
from telemetry_wheel.protocol import WheelButton


@dataclass(slots=True, frozen=True)
class GamepadState:
    steer: float = 0.0
    throttle: float = 0.0
    brake: float = 0.0
    buttons: WheelButton = WheelButton.NONE
    active_targets: frozenset[str] = frozenset()
    mode: ControllerMode = "ds4"
    driver_available: bool = False
    status_message: str = "Mock mode"


BUTTON_BIT_TO_NAME: tuple[tuple[WheelButton, str], ...] = (
    (WheelButton.GEAR_UP, "GEAR_UP"),
    (WheelButton.GEAR_DOWN, "GEAR_DOWN"),
    (WheelButton.DRS, "DRS"),
    (WheelButton.ERS, "ERS"),
    (WheelButton.MFD, "MFD"),
    (WheelButton.PIT, "PIT"),
    (WheelButton.RADIO, "RADIO"),
    (WheelButton.LOOK, "LOOK"),
    (WheelButton.CLUTCH_RELEASE, "CLUTCH_RELEASE"),
    (WheelButton.DPAD_UP, "DPAD_UP"),
    (WheelButton.DPAD_DOWN, "DPAD_DOWN"),
    (WheelButton.DPAD_LEFT, "DPAD_LEFT"),
    (WheelButton.DPAD_RIGHT, "DPAD_RIGHT"),
    (WheelButton.PAUSE, "PAUSE"),
)


def resolve_target_buttons(buttons: WheelButton, bindings: dict[str, str]) -> frozenset[str]:
    """Translate a WheelButton bitmask into target DS4/Xbox button names."""
    if not buttons:
        return frozenset()
    active: list[str] = []
    for flag, logical_name in BUTTON_BIT_TO_NAME:
        if buttons & flag:
            target = bindings.get(logical_name, "NONE")
            if target and target != "NONE":
                active.append(target)
    return frozenset(active)


class GamepadAdapter(ABC):
    """Common interface implemented by ViGEmBus DS4/Xbox and Mock adapters."""

    mode: ControllerMode
    driver_available: bool
    status_message: str

    @abstractmethod
    def apply(
        self,
        steer: float,
        throttle: float,
        brake: float,
        buttons: WheelButton,
    ) -> None:
        """Apply normalized steering [-1, 1], throttle [0, 1], brake [0, 1], and buttons."""

    @abstractmethod
    def reset(self) -> None:
        """Immediately center steering, zero pedals, and release all buttons."""

    @abstractmethod
    def set_bindings(self, bindings: dict[str, str]) -> None:
        """Update logical-to-controller button mapping live."""

    @abstractmethod
    def snapshot(self) -> GamepadState:
        """Return a thread-safe snapshot of current virtual controller state."""

    def close(self) -> None:
        """Reset and release any underlying OS controller handles."""
        self.reset()
