"""Unit tests for GamepadAdapter (Mock, ViGEm DS4/Xbox stubs) and DeadmanWatchdog."""

from __future__ import annotations

import time
from typing import Any

from telemetry_wheel.config import STANDARD_F1_DS4, STANDARD_F1_XBOX
from telemetry_wheel.gamepad.mock import MockGamepadAdapter
from telemetry_wheel.gamepad.vigem import (
    ViGEmDS4Adapter,
    ViGEmXboxAdapter,
    create_gamepad_adapter,
)
from telemetry_wheel.gamepad.watchdog import DeadmanWatchdog
from telemetry_wheel.protocol import WheelButton


class _FakePad:
    def __init__(self) -> None:
        self.left_x = 0.0
        self.lt = 0.0
        self.rt = 0.0
        self.pressed: set[Any] = set()
        self.special_pressed: set[Any] = set()
        self.dpad: Any = None
        self.updates = 0
        self.resets = 0

    def left_joystick_float(self, x_value_float: float, y_value_float: float) -> None:
        self.left_x = x_value_float

    def right_trigger_float(self, value_float: float) -> None:
        self.rt = value_float

    def left_trigger_float(self, value_float: float) -> None:
        self.lt = value_float

    def press_button(self, button: Any) -> None:
        self.pressed.add(button)

    def release_button(self, button: Any) -> None:
        self.pressed.discard(button)

    def press_special_button(self, special_button: Any) -> None:
        self.special_pressed.add(special_button)

    def release_special_button(self, special_button: Any) -> None:
        self.special_pressed.discard(special_button)

    def directional_pad(self, direction: Any) -> None:
        self.dpad = direction

    def reset(self) -> None:
        self.left_x = 0.0
        self.lt = 0.0
        self.rt = 0.0
        self.pressed.clear()
        self.special_pressed.clear()
        self.dpad = None
        self.resets += 1

    def update(self) -> None:
        self.updates += 1


class _FakeVGModule:
    class DS4_BUTTONS:
        DS4_BUTTON_SHOULDER_RIGHT = "R1"
        DS4_BUTTON_SHOULDER_LEFT = "L1"
        DS4_BUTTON_TRIANGLE = "TRI"
        DS4_BUTTON_CIRCLE = "CIR"
        DS4_BUTTON_SQUARE = "SQU"
        DS4_BUTTON_CROSS = "CRO"
        DS4_BUTTON_THUMB_LEFT = "L3"
        DS4_BUTTON_THUMB_RIGHT = "R3"
        DS4_BUTTON_SHARE = "SHR"
        DS4_BUTTON_OPTIONS = "OPT"

    class DS4_SPECIAL_BUTTONS:
        DS4_SPECIAL_BUTTON_TOUCHPAD = "TP"

    class DS4_DPAD_DIRECTIONS:
        DS4_BUTTON_DPAD_NONE = "NONE"
        DS4_BUTTON_DPAD_NORTH = "N"
        DS4_BUTTON_DPAD_NORTHEAST = "NE"
        DS4_BUTTON_DPAD_EAST = "E"
        DS4_BUTTON_DPAD_SOUTHEAST = "SE"
        DS4_BUTTON_DPAD_SOUTH = "S"
        DS4_BUTTON_DPAD_SOUTHWEST = "SW"
        DS4_BUTTON_DPAD_WEST = "W"
        DS4_BUTTON_DPAD_NORTHWEST = "NW"

    class XUSB_BUTTON:
        XUSB_GAMEPAD_RIGHT_SHOULDER = "RB"
        XUSB_GAMEPAD_LEFT_SHOULDER = "LB"
        XUSB_GAMEPAD_Y = "Y"
        XUSB_GAMEPAD_B = "B"
        XUSB_GAMEPAD_X = "X"
        XUSB_GAMEPAD_A = "A"
        XUSB_GAMEPAD_LEFT_THUMB = "LS"
        XUSB_GAMEPAD_RIGHT_THUMB = "RS"
        XUSB_GAMEPAD_BACK = "BACK"
        XUSB_GAMEPAD_START = "START"
        XUSB_GAMEPAD_DPAD_UP = "DU"
        XUSB_GAMEPAD_DPAD_DOWN = "DD"
        XUSB_GAMEPAD_DPAD_LEFT = "DL"
        XUSB_GAMEPAD_DPAD_RIGHT = "DR"

    def __init__(self) -> None:
        self.last_pad: _FakePad | None = None

    def VDS4Gamepad(self) -> _FakePad:
        self.last_pad = _FakePad()
        return self.last_pad

    def VX360Gamepad(self) -> _FakePad:
        self.last_pad = _FakePad()
        return self.last_pad


def test_mock_adapter_apply_reset_and_bindings() -> None:
    adapter = MockGamepadAdapter(mode="ds4")
    adapter.apply(0.65, 0.9, 0.1, WheelButton.GEAR_UP | WheelButton.DRS)
    snap = adapter.snapshot()
    assert snap.steer == 0.65
    assert snap.throttle == 0.9
    assert snap.brake == 0.1
    assert snap.active_targets == frozenset({"R1", "TRIANGLE"})

    adapter.set_bindings({**STANDARD_F1_DS4, "DRS": "CROSS"})
    assert adapter.snapshot().active_targets == frozenset({"R1", "CROSS"})

    adapter.reset()
    snap2 = adapter.snapshot()
    assert snap2.steer == 0.0
    assert snap2.throttle == 0.0
    assert snap2.brake == 0.0
    assert snap2.buttons == WheelButton.NONE
    assert snap2.active_targets == frozenset()


def test_vigem_ds4_adapter_maps_axes_buttons_and_dpad() -> None:
    vg = _FakeVGModule()
    adapter = ViGEmDS4Adapter(vg, STANDARD_F1_DS4)
    assert adapter.driver_available is True
    assert vg.last_pad is not None

    adapter.apply(
        -0.4,
        0.8,
        0.2,
        WheelButton.GEAR_UP | WheelButton.LOOK | WheelButton.DPAD_UP | WheelButton.DPAD_RIGHT,
    )
    assert vg.last_pad.left_x == -0.4
    assert vg.last_pad.rt == 0.8
    assert vg.last_pad.lt == 0.2
    assert vg.last_pad.pressed == {"R1"}
    assert vg.last_pad.special_pressed == {"TP"}
    assert vg.last_pad.dpad == "NE"

    # Releasing button updates release_button cleanly
    adapter.apply(0.0, 0.0, 0.0, WheelButton.NONE)
    assert vg.last_pad.pressed == set()
    assert vg.last_pad.special_pressed == set()
    assert vg.last_pad.dpad == "NONE"

    adapter.reset()
    assert vg.last_pad.resets == 1


def test_vigem_xbox_adapter_maps_axes_and_buttons() -> None:
    vg = _FakeVGModule()
    adapter = ViGEmXboxAdapter(vg, STANDARD_F1_XBOX)
    assert adapter.mode == "xbox360"
    assert vg.last_pad is not None

    adapter.apply(0.3, 1.0, 0.0, WheelButton.DRS | WheelButton.DPAD_DOWN)
    assert vg.last_pad.pressed == {"Y", "DD"}
    adapter.reset()
    assert vg.last_pad.pressed == set()


def test_create_gamepad_adapter_falls_back_cleanly() -> None:
    adapter = create_gamepad_adapter(mode="ds4", force_mock=True)
    assert isinstance(adapter, MockGamepadAdapter)
    assert adapter.driver_available is False


def test_deadman_watchdog_resets_after_timeout_deterministic() -> None:
    adapter = MockGamepadAdapter()
    fired = []
    wd = DeadmanWatchdog(adapter, timeout_s=0.30, on_timeout=lambda: fired.append(True))

    adapter.apply(0.9, 1.0, 0.0, WheelButton.GEAR_UP)
    wd.kick(now=10.0)
    assert wd.check_once(now=10.25) is False
    assert adapter.snapshot().throttle == 1.0

    # Exceeds 0.30s -> triggers neutral reset once
    assert wd.check_once(now=10.35) is True
    assert wd.timed_out is True
    assert len(fired) == 1
    assert adapter.snapshot().steer == 0.0
    assert adapter.snapshot().throttle == 0.0
    assert adapter.snapshot().buttons == WheelButton.NONE

    # Subsequent checks don't double-reset until kicked again
    assert wd.check_once(now=10.80) is False
    assert len(fired) == 1


def test_deadman_watchdog_thread_resets_within_350ms() -> None:
    adapter = MockGamepadAdapter()
    wd = DeadmanWatchdog(adapter, timeout_s=0.12, poll_interval_s=0.02)
    wd.start()
    try:
        adapter.apply(-0.8, 0.9, 0.0, WheelButton.DRS)
        wd.kick()
        time.sleep(0.22)
        snap = adapter.snapshot()
        assert snap.steer == 0.0
        assert snap.throttle == 0.0
        assert snap.buttons == WheelButton.NONE
    finally:
        wd.stop()
