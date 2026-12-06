"""Virtual gamepad adapters (ViGEmBus DS4/Xbox 360 + safe Mock fallback) and failsafe watchdog."""

from telemetry_wheel.gamepad.base import GamepadAdapter, GamepadState
from telemetry_wheel.gamepad.mock import MockGamepadAdapter
from telemetry_wheel.gamepad.vigem import create_gamepad_adapter
from telemetry_wheel.gamepad.watchdog import DeadmanWatchdog

__all__ = [
    "DeadmanWatchdog",
    "GamepadAdapter",
    "GamepadState",
    "MockGamepadAdapter",
    "create_gamepad_adapter",
]
