"""Failsafe deadman watchdog that centers/zeros the virtual controller on input timeout."""

from __future__ import annotations

import threading
import time
from collections.abc import Callable

from telemetry_wheel.gamepad.base import GamepadAdapter


class DeadmanWatchdog:
    """Resets the virtual gamepad if no input packet arrives within `timeout_s`."""

    def __init__(
        self,
        adapter: GamepadAdapter,
        timeout_s: float = 0.30,
        poll_interval_s: float = 0.05,
        on_timeout: Callable[[], None] | None = None,
    ) -> None:
        self._adapter = adapter
        self._timeout_s = timeout_s
        self._poll_interval_s = poll_interval_s
        self._on_timeout = on_timeout
        self._lock = threading.Lock()
        self._last_kick: float | None = None
        self._armed = False
        self._timed_out = False
        self._stop_event = threading.Event()
        self._thread: threading.Thread | None = None

    def set_adapter(self, adapter: GamepadAdapter) -> None:
        with self._lock:
            self._adapter = adapter

    @property
    def timed_out(self) -> bool:
        with self._lock:
            return self._timed_out

    def kick(self, now: float | None = None) -> None:
        """Record fresh control input arrival."""
        ts = time.monotonic() if now is None else now
        with self._lock:
            self._last_kick = ts
            self._armed = True
            self._timed_out = False

    def check_once(self, now: float | None = None) -> bool:
        """Evaluate timeout once; returns True if this call triggered a failsafe reset."""
        ts = time.monotonic() if now is None else now
        adapter_to_reset: GamepadAdapter | None = None
        with self._lock:
            if (
                self._armed
                and not self._timed_out
                and self._last_kick is not None
                and (ts - self._last_kick) > self._timeout_s
            ):
                self._timed_out = True
                self._armed = False
                adapter_to_reset = self._adapter

        if adapter_to_reset is not None:
            adapter_to_reset.reset()
            if self._on_timeout is not None:
                self._on_timeout()
            return True
        return False

    def start(self) -> None:
        if self._thread is not None and self._thread.is_alive():
            return
        self._stop_event.clear()
        self._thread = threading.Thread(
            target=self._run,
            name="TelemetryWheel-Watchdog",
            daemon=True,
        )
        self._thread.start()

    def stop(self) -> None:
        self._stop_event.set()
        if self._thread is not None:
            self._thread.join(timeout=1.0)
            self._thread = None
        with self._lock:
            adapter = self._adapter
        adapter.reset()

    def _run(self) -> None:
        while not self._stop_event.wait(self._poll_interval_s):
            self.check_once()
