# Task Breakdown: TelemetryWheel

> Derived from approved [SPEC.md](file:///d:/Antigrav/Projects/TelemetryWheel/docs/SPEC.md) and [PLAN.md](file:///d:/Antigrav/Projects/TelemetryWheel/docs/PLAN.md).  
> Ordered by dependency. Each task touches `<= 5` core files and has explicit acceptance & verification criteria.  
> Review and approve this task list before entering **Phase 4 (Implement)**.

---

## Milestone 1 — Workspace & Shared Binary Wire Protocol

- [x] **T1.1** Task: Initialize root `.gitignore` and Python `desktop/` package scaffold (`pyproject.toml`, requirements, virtual environment)
  - Depends on: None
  - Acceptance: `.gitignore` excludes `.venv`, `__pycache__`, `android/.gradle`, `android/app/build`, `local.properties`, and user config files; `desktop/.venv` installs runtime & dev dependencies cleanly (`PySide6`, `vgamepad`, `pydantic`, `qrcode`, `pytest`, `pytest-cov`, `ruff`) and `telemetry_wheel` package is importable in editable mode.
  - Verify: `desktop\.venv\Scripts\python -c "import telemetry_wheel; import PySide6; import vgamepad; print('OK')"` and `desktop\.venv\Scripts\ruff --version`
  - Files: `.gitignore`, `desktop/pyproject.toml`, `desktop/requirements.txt`, `desktop/requirements-dev.txt`, `desktop/src/telemetry_wheel/__init__.py`

- [x] **T1.2** Task: Implement Python binary UDP wire protocol (`26 B` ControlInput, `44 B` TelemetryFrame, `WheelButton`, `HapticFlags`, `DiscoveryBeacon`) + golden test vectors
  - Depends on: T1.1
  - Acceptance: Exact Little-Endian packing/unpacking (`<HBBIIfffH` = 26 bytes, `<HBBIIHbBHBHBBBBBIIffBB` = 44 bytes), magic validation (`0x5457`), axis clamping (`steer ∈ [-1, 1]`, `throttle/brake ∈ [0, 1]`), graceful rejection of malformed/truncated frames, and deterministic golden hex test vectors documented for Kotlin parity.
  - Verify: `desktop\.venv\Scripts\pytest desktop\tests\test_protocol.py -v` and `desktop\.venv\Scripts\ruff check desktop\src desktop\tests`
  - Files: `desktop/src/telemetry_wheel/protocol.py`, `desktop/tests/test_protocol.py`

- [x] **T1.3** Task: Scaffold Native Android Kotlin + Jetpack Compose project targeting local Java 21 & Android SDK 36
  - Depends on: T1.1
  - Acceptance: Gradle Kotlin DSL project configured with `compileSdk = 36`, `targetSdk = 35`, `minSdk = 26`, Java 21 toolchain, Jetpack Compose BOM, DataStore, Coroutines, JUnit, and Gradle wrapper pointing to `D:\Android\Sdk`; `AndroidManifest.xml` declares `INTERNET`, `ACCESS_NETWORK_STATE`, `VIBRATE`, and landscape orientation.
  - Verify: `.\android\gradlew.bat -p android tasks --offline` or `.\android\gradlew.bat -p android :app:compileDebugKotlin`
  - Files: `android/settings.gradle.kts`, `android/build.gradle.kts`, `android/gradle.properties`, `android/app/build.gradle.kts`, `android/app/src/main/AndroidManifest.xml` (+ Gradle wrapper files)

- [x] **T1.4** Task: Implement Kotlin binary UDP wire protocol (`WireProtocol.kt`) + JVM unit tests matching Python golden vectors byte-for-byte
  - Depends on: T1.2, T1.3
  - Acceptance: `WireProtocol.kt` encodes/decodes identical 26-byte `ControlInput` and 44-byte `TelemetryFrame` packets using reusable Little-Endian `ByteBuffer`s; `WireProtocolTest.kt` validates against the exact golden hex vectors produced by T1.2.
  - Verify: `.\android\gradlew.bat -p android testDebugUnitTest --tests "*WireProtocolTest*"`
  - Files: `android/app/src/main/java/com/telemetrywheel/app/protocol/WireProtocol.kt`, `android/app/src/test/java/com/telemetrywheel/app/WireProtocolTest.kt`

> **Checkpoint 1:** Both Python and Kotlin wire protocol unit tests pass with 100% byte-for-byte parity.

---

## Milestone 2 — Desktop Core Engine *(Gamepad, F1 25 Telemetry, UDP Server)*

- [x] **T2.1** Task: Implement Desktop configuration, binding presets (`Standard F1 25`, `Simplified`, `Custom`) for DS4 & Xbox 360, and JSON persistence
  - Depends on: T1.2
  - Acceptance: Pydantic `AppConfig` stores controller mode (`ds4`/`xbox360`), UDP ports (`20777`, `47800`, `47801`), active preset, and custom button mapping dictionary; loads defaults cleanly when config file is absent and round-trips safely to disk.
  - Verify: `desktop\.venv\Scripts\pytest desktop\tests\test_config.py -v`
  - Files: `desktop/src/telemetry_wheel/config.py`, `desktop/tests/test_config.py`

- [x] **T2.2** Task: Implement `GamepadAdapter` ABC, `MockGamepadAdapter`, `ViGEmDS4Adapter`, `ViGEmXboxAdapter`, and 300ms `DeadmanWatchdog`
  - Depends on: T1.2, T2.1
  - Acceptance: Cleanly instantiates ViGEmBus DS4 or Xbox 360 controller when driver is present, or falls back to `MockGamepadAdapter` with `driver_available = False` without crashing; translates `WheelButton` bitmasks via active preset/custom bindings; `DeadmanWatchdog` resets steer/throttle/brake/buttons to neutral within `<= 350ms` of input silence.
  - Verify: `desktop\.venv\Scripts\pytest desktop\tests\test_gamepad.py -v`
  - Files: `desktop/src/telemetry_wheel/gamepad/__init__.py`, `desktop/src/telemetry_wheel/gamepad/base.py`, `desktop/src/telemetry_wheel/gamepad/mock.py`, `desktop/src/telemetry_wheel/gamepad/vigem.py`, `desktop/src/telemetry_wheel/gamepad/watchdog.py`, `desktop/tests/test_gamepad.py` *(split `watchdog.py` test into `test_gamepad.py`)*

- [x] **T2.3** Task: Implement F1 25 UDP binary packet parser (`PacketHeader` + IDs `1` Session, `2` Lap Data, `6` Car Telemetry, `7` Car Status, `13` Motion Ex)
  - Depends on: T1.2
  - Acceptance: Verified against official EA Sports F1 25 UDP packet byte offsets; extracts speed, gear, RPM, rev lights %, rev lights bitmask, DRS active/allowed, lap/total laps, current/last lap ms, position, fuel kg/laps, ERS energy % & mode, and wheel slip/suspension cues; handles truncated or unsupported packet versions gracefully without raising unhandled exceptions.
  - Verify: `desktop\.venv\Scripts\pytest desktop\tests\test_packets.py -v`
  - Files: `desktop/src/telemetry_wheel/telemetry/__init__.py`, `desktop/src/telemetry_wheel/telemetry/packets.py`, `desktop/tests/test_packets.py`

- [x] **T2.4** Task: Implement F1 25 UDP `:20777` listener + haptic trigger detector (`listener.py`) and built-in Demo Lap Simulator (`simulator.py`)
  - Depends on: T2.3
  - Acceptance: Non-blocking UDP listener aggregates live telemetry into a thread-safe `TelemetrySnapshot` and computes `haptic_flags` (redline, kerb/rumble, wheelspin, DRS activate) + `rumble_intensity`; standalone/embeddable Demo Lap Simulator emits valid F1 25 binary UDP packets (gears 1–8, RPM sweeps, braking/kerb zones, DRS, ERS, lap timer) at configurable Hz.
  - Verify: `desktop\.venv\Scripts\pytest desktop\tests\test_telemetry_pipeline.py -v`
  - Files: `desktop/src/telemetry_wheel/telemetry/listener.py`, `desktop/src/telemetry_wheel/telemetry/simulator.py`, `desktop/tests/test_telemetry_pipeline.py`

- [x] **T2.5** Task: Implement Desktop UDP Control/Telemetry Server (`:47801`), LAN Discovery Beacon (`:47800`), and headless CLI entrypoint
  - Depends on: T2.2, T2.4
  - Acceptance: UDP `:47801` receives 26-byte `ControlInput`, rejects stale out-of-order `seq` numbers, updates `GamepadAdapter`, refreshes watchdog, and transmits 44-byte `TelemetryFrame` (with echoed `ts_ms`) at 60 Hz; `:47800` broadcasts LAN JSON beacon at 1 Hz; `python -m telemetry_wheel.main --headless --demo` runs cleanly and resets controller on Ctrl+C.
  - Verify: `desktop\.venv\Scripts\pytest desktop\tests\test_udp_server.py -v` and `desktop\.venv\Scripts\ruff check desktop\src desktop\tests`
  - Files: `desktop/src/telemetry_wheel/net/__init__.py`, `desktop/src/telemetry_wheel/net/server.py`, `desktop/src/telemetry_wheel/net/discovery.py`, `desktop/src/telemetry_wheel/main.py`, `desktop/tests/test_udp_server.py`

> **Checkpoint 2:** Full headless desktop test suite passes (`>= 80%` coverage); `--headless` registers virtual DS4/Xbox in Windows `joy.cpl` when ViGEmBus is installed.

---

## Milestone 3 — Windows Desktop Companion GUI *(PySide6)*

- [x] **T3.1** Task: Build PySide6 dark motorsport theme, Pairing Panel (LAN IP, QR code, connection/RTT status), and Live Input Monitor (steering dial, pedal bars, button pills)
  - Depends on: T2.5
  - Acceptance: Crisp dark obsidian/cyan styling; `PairingPanel` displays detected LAN IP, UDP port, rendered QR code, firewall helper copy button, and live phone connection/RTT/Hz stats; `InputMonitor` paints smooth steering gauge (`-1..+1`), analog brake/throttle fill bars, and active button badges without blocking socket threads.
  - Verify: `desktop\.venv\Scripts\pytest desktop\tests\test_ui_smoke.py -v` (offscreen Qt widget instantiation test)
  - Files: `desktop/src/telemetry_wheel/ui/__init__.py`, `desktop/src/telemetry_wheel/ui/theme.py`, `desktop/src/telemetry_wheel/ui/pairing_panel.py`, `desktop/src/telemetry_wheel/ui/input_monitor.py`, `desktop/tests/test_ui_smoke.py`

- [x] **T3.2** Task: Build Main Desktop Companion Window (DS4/Xbox switcher, ViGEmBus banner, Demo Lap toggle, tray support) & Button Binding Remapper Dialog, wired into `main.py`
  - Depends on: T3.1
  - Acceptance: `python -m telemetry_wheel.main` launches native dark window at 30 Hz UI refresh; user can switch DS4/Xbox 360 live, toggle Demo Lap Simulator, inspect F1 25 UDP `:20777` packet rate, customize Standard/Optional/Custom button bindings persisted via `config.py`, and cleanly release virtual gamepad on close.
  - Verify: `desktop\.venv\Scripts\pytest desktop\tests -v` + manual launch check of `desktop\.venv\Scripts\python -m telemetry_wheel.main`
  - Files: `desktop/src/telemetry_wheel/ui/main_window.py`, `desktop/src/telemetry_wheel/ui/binding_dialog.py`, `desktop/src/telemetry_wheel/main.py`

> **Checkpoint 3:** Native Windows Desktop Companion GUI launches cleanly, shows QR/LAN IP, drives live gauges from Demo Lap, and switches DS4/Xbox cleanly.

---

## Milestone 4 — Android Core Engine *(Can run in parallel with M2–M3 after T1.4)*

- [x] **T4.1** Task: Implement pure-Kotlin quaternion swing-twist steering math (`SteeringMath.kt`) + comprehensive JVM unit tests
  - Depends on: T1.4
  - Acceptance: Computes relative quaternion $q_{\text{rel}} = q_{\text{cal}}^{-1} \otimes q_{\text{cur}}$, extracts pure screen-normal twist angle immune to holding pitch tilt and `±180°` discontinuities, unwraps angle continuously, and applies deadzone, linearity curve, max lock (`60°–180°`), invert flag, and EMA smoothing.
  - Verify: `.\android\gradlew.bat -p android testDebugUnitTest --tests "*SteeringMathTest*"`
  - Files: `android/app/src/main/java/com/telemetrywheel/app/sensor/SteeringMath.kt`, `android/app/src/test/java/com/telemetrywheel/app/SteeringMathTest.kt`

- [x] **T4.2** Task: Implement Android `GyroTracker` (`TYPE_GAME_ROTATION_VECTOR` 100–200 Hz), `HapticEngine` (`VibrationEffect`), and `WheelModels` + `SettingsRepo` (DataStore)
  - Depends on: T4.1
  - Acceptance: `GyroTracker` registers `TYPE_GAME_ROTATION_VECTOR` (with `TYPE_ROTATION_VECTOR` fallback) at `SENSOR_DELAY_GAME`, supports instant `calibrate()`, and exposes raw/calibrated angles + normalized steer; `HapticEngine` delivers distinct non-overlapping vibrations for gear shift, redline, DRS, and kerb/wheelspin respecting toggles & intensity; `SettingsRepo` persists steering, ergonomic preset, haptic config, custom layout, and last PC IP.
  - Verify: `.\android\gradlew.bat -p android :app:compileDebugKotlin`
  - Files: `android/app/src/main/java/com/telemetrywheel/app/sensor/GyroTracker.kt`, `android/app/src/main/java/com/telemetrywheel/app/haptics/HapticEngine.kt`, `android/app/src/main/java/com/telemetrywheel/app/state/WheelModels.kt`, `android/app/src/main/java/com/telemetrywheel/app/state/SettingsRepo.kt`

- [x] **T4.3** Task: Implement `PcDiscovery` (`UDP :47800` LAN beacon listener) and `UdpWheelClient` (100 Hz TX / 60 Hz Telemetry RX + RTT tracker)
  - Depends on: T1.4, T4.2
  - Acceptance: `PcDiscovery` discovers active PCs on Wi-Fi and expires stale beacons after 5s; `UdpWheelClient` streams 26-byte `ControlInput` frames at 100 Hz using pre-allocated `ByteBuffer`, decodes 44-byte `TelemetryFrame` replies, calculates smoothed RTT (`ms`) and TX/RX Hz, and triggers haptic callbacks on state transitions.
  - Verify: `.\android\gradlew.bat -p android testDebugUnitTest` and `.\android\gradlew.bat -p android :app:compileDebugKotlin`
  - Files: `android/app/src/main/java/com/telemetrywheel/app/net/PcDiscovery.kt`, `android/app/src/main/java/com/telemetrywheel/app/net/UdpWheelClient.kt`

> **Checkpoint 4:** Android JVM unit tests pass 100% and core sensor/network/haptic layer compiles cleanly against SDK 36.

---

## Milestone 5 — Android Racing Cockpit UI *(Reference Parity + Ergonomics)*

- [x] **T5.1** Task: Build dark obsidian/cyan Compose `Theme.kt`, immersive landscape `MainActivity.kt`, and `ConnectOverlay.kt` (auto-discovered PCs + manual IP + offline demo mode)
  - Depends on: T4.3
  - Acceptance: App locks to landscape immersive sticky fullscreen with `FLAG_KEEP_SCREEN_ON`; `ConnectOverlay` lists discovered PCs for 1-tap connect, accepts manual IP/port, remembers last PC, and offers an offline UI preview mode.
  - Verify: `.\android\gradlew.bat -p android :app:compileDebugKotlin`
  - Files: `android/app/src/main/java/com/telemetrywheel/app/ui/theme/Theme.kt`, `android/app/src/main/java/com/telemetrywheel/app/MainActivity.kt`, `android/app/src/main/java/com/telemetrywheel/app/ui/ConnectOverlay.kt`

- [x] **T5.2** Task: Build slim utility-only `TopBar.kt` (no brand banner), multi-touch `PedalSlider.kt` (`BRAKE` / `THROTTLE`), and `FooterBar.kt`
  - Depends on: T5.1
  - Acceptance: `TopBar` shows signal strength + RTT `ms` on left and `GYRO ON/OFF` + angle (`+0°`) + `PAUSE` + `SET` + Disconnect on right with zero wasted title height; `PedalSlider` tracks independent `PointerId`s so Brake & Throttle work smoothly together (`0–100`) alongside other touches; `FooterBar` displays calibration hint, `Edit layout`, and `CALIBRATE STEERING` CTA.
  - Verify: `.\android\gradlew.bat -p android :app:compileDebugKotlin`
  - Files: `android/app/src/main/java/com/telemetrywheel/app/ui/TopBar.kt`, `android/app/src/main/java/com/telemetrywheel/app/ui/PedalSlider.kt`, `android/app/src/main/java/com/telemetrywheel/app/ui/FooterBar.kt`

- [x] **T5.3** Task: Build expanded center `TelemetryHud.kt` and `ControlPads.kt` (2×4 Action Grid, vertical D-Pad, Real F1 ergonomic Gear Paddles + Thumb/Claw presets + touch-steer fallback)
  - Depends on: T5.1
  - Acceptance: `TelemetryHud` renders 15-segment RPM shift LED bar (cyan→green→red→purple flash), `DRS` badge, giant Gear, `LAP`, `CURRENT`/`LAST` lap times, `FUEL`, `POS`, `ERS` segmented battery bar, `SPEED km/h`, and live horizontal Steering Axis Bar; `ControlPads` renders multi-touch safe 2×4 action buttons (`CAL`, `MFD`, `DRS`, `ERS`, `PIT`, `RADIO`, `LOOK`, `X RELEASE`), vertical D-Pad (`▼ ▲ ◄ ►`), and `- GEAR` (left) / `+ GEAR` (right) paddles supporting Thumb (bottom), Claw (top), and Swapped modes.
  - Verify: `.\android\gradlew.bat -p android :app:compileDebugKotlin`
  - Files: `android/app/src/main/java/com/telemetrywheel/app/ui/TelemetryHud.kt`, `android/app/src/main/java/com/telemetrywheel/app/ui/ControlPads.kt`

- [x] **T5.4** Task: Assemble `WheelScreen.kt` wiring all cockpit components, gyro/UDP/haptics streams, and verify debug APK build
  - Depends on: T5.2, T5.3
  - Acceptance: Root `WheelScreen` connects `GyroTracker`, `UdpWheelClient`, `HapticEngine`, and `SettingsRepo` cleanly with bottom utility row (`SET`, `EDIT`, `DIAG`) and compiles into an installable `app-debug.apk`.
  - Verify: `.\android\gradlew.bat -p android assembleDebug`
  - Files: `android/app/src/main/java/com/telemetrywheel/app/ui/WheelScreen.kt`, `android/app/src/main/java/com/telemetrywheel/app/MainActivity.kt`

> **Checkpoint 5:** Installable `android/app/build/outputs/apk/debug/app-debug.apk` builds cleanly and drives live Desktop Companion + 60 Hz HUD over Wi-Fi.

---

## Milestone 6 — Modals (`SET`, `EDIT`, `DIAG`) & End-to-End Verification

- [x] **T6.1** Task: Build `SettingsSheet.kt` (`SET`: gyro tuning, ergonomic paddle presets & swap, touch-steer fallback, haptic toggles/intensity, controller profile)
  - Depends on: T5.4
  - Acceptance: Modal sheet adjusts max lock angle (`60°–180°`), deadzone (`0°–8°`), linearity curve, invert steering, Thumb/Claw/Swap paddle layout, touch-steer fallback when gyro is off, and per-effect haptic toggles + master intensity slider, persisted immediately to DataStore.
  - Verify: `.\android\gradlew.bat -p android assembleDebug`
  - Files: `android/app/src/main/java/com/telemetrywheel/app/ui/SettingsSheet.kt`, `android/app/src/main/java/com/telemetrywheel/app/ui/WheelScreen.kt`

- [x] **T6.2** Task: Build `LayoutEditor.kt` (`EDIT`: drag/scale/hide controls & reset) and `DiagnosticsSheet.kt` (`DIAG`: RTT sparkline, Hz, gyro/axes/bitmask/UDP health)
  - Depends on: T6.1
  - Acceptance: `EDIT` mode allows dragging/scaling/toggling visibility of control groups with Save & Reset to Default persisted in DataStore; `DIAG` displays live RTT sparkline graph, TX/RX Hz, raw vs calibrated steering angle, steer/throttle/brake floats, active button bitmask, haptic event flags, and F1 telemetry age.
  - Verify: `.\android\gradlew.bat -p android assembleDebug`
  - Files: `android/app/src/main/java/com/telemetrywheel/app/ui/LayoutEditor.kt`, `android/app/src/main/java/com/telemetrywheel/app/ui/DiagnosticsSheet.kt`, `android/app/src/main/java/com/telemetrywheel/app/ui/WheelScreen.kt`

- [x] **T6.3** Task: Final verification gate — full automated test/lint/build sweep & Quick-Start Hardware Guide (`README.md`)
  - Depends on: T3.2, T6.2
  - Acceptance: All Python tests (`>= 80%` core coverage) & `ruff` pass with 0 errors; all Android JVM unit tests & `assembleDebug` pass with 0 errors; `README.md` documents ViGEmBus install, Windows Firewall rule, F1 25 UDP Telemetry settings (`127.0.0.1:20777`, Format `2025`), APK install via ADB, and hardware verification checklist.
  - Verify:
    - `desktop\.venv\Scripts\pytest desktop\tests -v --cov=telemetry_wheel --cov-report=term-missing`
    - `desktop\.venv\Scripts\ruff check desktop\src desktop\tests`
    - `.\android\gradlew.bat -p android testDebugUnitTest assembleDebug`
  - Files: `README.md`, `docs/TASKS.md` (check off completed items)

> **Checkpoint 6 (Release Gate):** All automated checks green, APK built, Desktop Companion ready, and live F1 25 driving checklist ready to run.
