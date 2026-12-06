# Implementation Plan: TelemetryWheel

> Built from approved [SPEC.md](file:///d:/Antigrav/Projects/TelemetryWheel/docs/SPEC.md).  
> Follow the gated workflow: review and approve this plan before advancing to **Phase 3 (`docs/TASKS.md`)**.

---

## 1. Component Dependency Graph

```mermaid
flowchart TD
    M1["M1: Repo Scaffold & Shared Binary UDP Protocol\n(26B ControlInput / 44B TelemetryFrame + Golden Vectors)"]

    M2A["M2a: Desktop Gamepad Engine\n(ViGEmBus DS4/Xbox, Mock, Watchdog, Config/Presets)"]
    M2B["M2b: F1 25 UDP Telemetry & Simulator\n(Packet 1/2/6/7/13 Parser, :20777 Listener, Demo Lap)"]
    M2C["M2c: Desktop UDP Server & LAN Beacon\n(:47801 Control/Telemetry Loop, :47800 Discovery)"]

    M3["M3: Desktop Companion GUI\n(PySide6 Dark Window, Pairing/QR, Live Gauges, Remapper)"]

    M4A["M4a: Android Gyro & Steering Math\n(Quaternion Relative Twist, Calibration, Deadzone/Curve)"]
    M4B["M4b: Android UDP Client, Discovery & Haptics\n(100Hz TX, 60Hz RX, RTT, VibrationEffect, DataStore)"]

    M5["M5: Android Racing Cockpit UI\n(Immersive HUD, Slim TopBar, Multi-Touch Pedals, Telemetry, Pads)"]
    M6["M6: Modals (SET / EDIT / DIAG) & Hardware E2E\n(Bindings Sync, Layout Editor, Diagnostics, F1 25 Live Test)"]

    M1 --> M2A
    M1 --> M2B
    M2A --> M2C
    M2B --> M2C
    M2C --> M3

    M1 --> M4A
    M1 --> M4B
    M4A --> M5
    M4B --> M5
    M2C -. "Live Wi-Fi UDP Loop" .-> M5

    M3 --> M6
    M5 --> M6
```

---

## 2. Implementation Order & Vertical Slices

### Milestone 1 — Workspace & Shared Wire Protocol *(Sequential Foundation)*
Establish both project skeletons and lock down the exact binary contract so desktop and Android stay byte-for-byte compatible from day one.
- Initialize root `.gitignore`, `desktop/` Python package (`pyproject.toml`, `.venv`, `pytest`, `ruff`), and `android/` Gradle Kotlin DSL + Jetpack Compose project (`compileSdk = 36`, `minSdk = 26`, Java 21, `D:\Android\Sdk`).
- Implement `ControlInput` (**26 bytes**, `<HBBIIfffH`), `TelemetryFrame` (**44 bytes**, `<HBBIIHbBHBHBBBBBIIffBB`), `WheelButton` bitmask, `HapticFlags`, and `DiscoveryBeacon` in both `desktop/src/telemetry_wheel/protocol.py` and `android/.../protocol/WireProtocol.kt`.
- Create shared golden hex test vectors proving identical serialization/deserialization across Python and Kotlin.
- **Checkpoint 1:** `pytest desktop/tests/test_protocol.py` and `.\android\gradlew.bat -p android testDebugUnitTest` both pass with 100% protocol parity.

### Milestone 2 — Desktop Core Engine *(Gamepad + F1 25 Telemetry + UDP Transport)*
Build a fully testable headless PC engine capable of reading F1 25 UDP telemetry and driving a real virtual controller before adding desktop UI chrome.
- **M2a (Gamepad & Config):**
  - `GamepadAdapter` ABC + `ViGEmDS4Adapter` & `ViGEmXboxAdapter` (`vgamepad`), plus `MockGamepadAdapter` fallback when ViGEmBus isn't installed.
  - Pydantic `AppConfig` with **Standard F1 25**, **Simplified**, and **Custom** per-button mapping presets persisted to JSON.
  - `DeadmanWatchdog` background timer resetting steering, throttle, brake, and all buttons to neutral if no control packet arrives for `> 300ms`.
- **M2b (F1 25 Telemetry & Simulator):**
  - Verify exact EA Sports F1 25 official UDP packet offsets (29-byte header + Packet IDs `1` Session, `2` Lap Data, `6` Car Telemetry, `7` Car Status, and `13` Motion Ex / surface & wheel slip for kerb/wheelspin haptics).
  - Non-blocking UDP `:20777` listener aggregating live telemetry state and computing `haptic_flags` + `rumble_intensity`.
  - Built-in **Demo Lap Simulator** (`simulator.py`) generating realistic F1 25 UDP packets (accelerating through gears 1–8, RPM shift LEDs, braking zones, DRS zones, ERS drain, lap timer increments, kerb pulses) for testing without F1 25 open.
- **M2c (UDP Server & Auto-Discovery):**
  - Dedicated socket thread listening on `UDP :47801`, enforcing monotonic sequence filtering (dropping stale out-of-order packets), feeding `GamepadAdapter`, and sending `44 B` `TelemetryFrame` packets back to the active phone at `60 Hz` with echoed `ts_ms` for live RTT.
  - `UDP :47800` LAN broadcast discovery beacon (`1 Hz`) advertising PC hostname, IP, port, and controller mode.
- **Checkpoint 2:** `pytest desktop/tests` passes (protocol, F1 25 packet parsing, watchdog 300ms failsafe, loopback UDP round-trip); running `--headless` with ViGEmBus shows live DS4/Xbox controller in Windows `joy.cpl`.

### Milestone 3 — Windows Desktop Companion GUI *(PySide6)*
Wrap the Milestone 2 engine in a crisp dark motorsport native desktop window.
- Main window (`main_window.py`) with dark obsidian/cyan styling, system tray icon, and 30 Hz UI refresh timer (never blocking UDP threads).
- **Pairing Panel (`pairing_panel.py`):** Auto-discovery status, detected LAN IP(s) + UDP port, live QR code widget (`qrcode`), and connection badge (Phone IP, RTT `ms`, TX/RX Hz).
- **Controller & Telemetry Bar:** 1-click **DS4 / Xbox 360** switcher, ViGEmBus driver status banner (with install link if running in Mock mode), F1 25 UDP `:20777` listener status + **Demo Lap Simulator** Start/Stop toggle.
- **Live Input Monitor (`input_monitor.py`):** Custom-painted steering angle dial, vertical brake/throttle fill bars, and live active button highlights.
- **Button Binding Dialog (`binding_dialog.py`):** Switch between Standard F1 25 / Optional presets or click any wheel control (`DRS`, `ERS`, `+ GEAR`, etc.) to remap to any DS4/Xbox button.
- **Checkpoint 3:** `desktop\.venv\Scripts\python -m telemetry_wheel.main` launches smoothly, toggles Demo Lap, renders live gauges, switches DS4/Xbox cleanly, and resets controller to neutral on window close.

### Milestone 4 — Android Core Engine *(Quaternion Gyro, UDP, Auto-Discovery, Haptics)*
Build all non-UI Android subsystems with clean separation so math and protocol are 100% unit-tested on JVM.
- **M4a (Quaternion Gyro Steering):**
  - `SteeringMath.kt` (pure Kotlin): Given calibration quaternion $q_{\text{cal}}$ and current quaternion $q_{\text{cur}}$, compute relative rotation $q_{\text{rel}} = q_{\text{cal}}^{-1} \otimes q_{\text{cur}}$ and extract the pure wheel-twist angle around the phone's screen-normal axis (Z-axis) — completely immune to pitch angle (how tilted toward your face you hold the phone) and `±180°` Euler gimbal lock.
  - Apply deadzone, sensitivity/linearity gamma curve, max lock angle (`60°–180°`), invert toggle, and light low-pass noise smoothing.
  - `GyroTracker.kt`: Reads Android `Sensor.TYPE_GAME_ROTATION_VECTOR` at `SENSOR_DELAY_GAME` (`~100–200 Hz`, with `TYPE_ROTATION_VECTOR` fallback if needed).
- **M4b (Networking, Haptics & Persistence):**
  - `PcDiscovery.kt`: Listens on `UDP :47800` for PC beacons and exposes a live list of discovered PCs on the LAN.
  - `UdpWheelClient.kt`: Dedicated high-priority coroutine/socket loop sending `26 B` `ControlInput` packets at `100 Hz` (pre-allocated `ByteBuffer`), receiving `44 B` `TelemetryFrame` packets at `60 Hz`, computing smoothed RTT (`ms`), and handling clean disconnect/reconnect.
  - `HapticEngine.kt`: Uses Android `VibrationEffect` (`createOneShot` / `EFFECT_CLICK` / amplitude control on API 26+) to trigger distinct tactile sensations for gear shifts, RPM redline shift flash, DRS activation, and kerb/wheelspin rumble with cooldown throttling so pulses never blur together.
  - `SettingsRepo.kt`: Jetpack `DataStore` persisting steering calibration config, ergonomic paddle preset, haptic settings, custom layout offsets/scales, and last-connected PC IP.
- **Checkpoint 4:** `.\android\gradlew.bat -p android testDebugUnitTest` passes 100% of `WireProtocolTest` and `SteeringMathTest` (including arbitrary grip pitch, full ±180° twist, deadzone, and calibration reset).

### Milestone 5 — Android Racing Cockpit UI *(Reference Parity + Ergonomics)*
Build the full landscape motorsport UI matching the reference layout (minus decorative brand banner) with rock-solid simultaneous multi-touch.
- `MainActivity.kt`: Locked landscape, `WindowInsetsController` immersive sticky fullscreen, `FLAG_KEEP_SCREEN_ON`.
- `ConnectOverlay.kt`: Clean connection sheet showing 1-tap auto-discovered PCs + manual IP/port entry + instant "Demo Offline Preview" option.
- `TopBar.kt`: Slim functional-only row — signal strength bars + live green dot & RTT (`Connected 4ms`) on left; `GYRO ON/OFF` toggle pill + live angle readout (`+0°`), `PAUSE`, `SET` gear icon, and Disconnect/Connect icon on right.
- `PedalSlider.kt`: Full-height custom Compose `Canvas` + isolated `pointerInput` (`PointerId`-locked) analog vertical slider for `BRAKE` (left) and `THROTTLE` (right) with glowing cyan/red fill and crisp `0–100` numeric readout.
- `TelemetryHud.kt`: Expanded center F1 screen — 15-segment RPM shift LED strip (cyan → green → red → purple flash), `DRS` status pill (Off/Avail/Active), giant centered Gear (`R/N/1–8`), left stack (`LAP`, `CURRENT`, `LAST`, `FUEL`), right stack (`POS`, `ERS` segmented bar), bottom `SPEED km/h`, and live horizontal **Steering Axis Bar**.
- `ControlPads.kt`:
  - Left 2×4 tactile grid (`CAL`, `MFD`, `DRS`, `ERS`, `PIT`, `RADIO`, `LOOK`, `X RELEASE`).
  - Right vertical 4-way D-Pad (`▼`, `▲`, `◄`, `►`).
  - Ergonomic Gear Paddles: default **Real F1** (`- GEAR` left near Brake, `+ GEAR` right near Throttle) with **Thumb (Bottom)** and **Claw (Top)** comfort layouts + 1-tap **Swap**.
  - Optional touch-steer bar fallback when `GYRO OFF` is toggled.
- `FooterBar.kt`: Live calibration hint (`Calibrated: hold your grip, clockwise steers right`), `Edit layout` shortcut, and `CALIBRATE STEERING` button.
- **Checkpoint 5:** `.\android\gradlew.bat -p android assembleDebug` succeeds cleanly; installing APK via `adb` and connecting to the Desktop Companion drives `joy.cpl` and displays live 60 Hz Demo Lap telemetry with simultaneous Brake + Throttle + Paddle multi-touch.

### Milestone 6 — Modals (`SET`, `EDIT`, `DIAG`) & End-to-End Verification
Complete the full utility suite and verify every acceptance criterion in [SPEC.md](file:///d:/Antigrav/Projects/TelemetryWheel/docs/SPEC.md).
- `SettingsSheet.kt` (`SET`): Steering lock angle, deadzone, linearity curve preview, invert toggle, ergonomic paddle presets (Thumb/Claw/Swap), haptic master intensity & per-effect toggles, controller binding preset indicator.
- `LayoutEditor.kt` (`EDIT`): Live overlay letting the user drag control groups, adjust scale (`0.8×–1.3×`), hide/show optional buttons, save preset to DataStore, and reset to defaults.
- `DiagnosticsSheet.kt` (`DIAG`): Live RTT sparkline chart, TX/RX packet Hz, raw quaternion/twist angle vs calibrated output, live steer/throttle/brake values, active button bitmask, haptic triggers, and F1 UDP stream status.
- **Checkpoint 6 (Final Release Gate):**
  - All automated checks pass: `pytest --cov`, `ruff check`, `gradlew testDebugUnitTest`, `gradlew assembleDebug`.
  - Hardware verification checklist: LAN auto-discovery, `< 10ms` RTT on 5 GHz Wi-Fi, 300ms disconnect neutral failsafe, multi-touch stress test, haptics feel test, and live F1 25 in-game driving + telemetry test.

---

## 3. Parallel vs. Sequential Workstreams

| Stage | Sequential / Parallel | Workstreams |
|---|---|---|
| **Stage A** | Sequential (Gate) | **M1**: Workspace scaffold + shared binary UDP protocol & golden test vectors. |
| **Stage B** | **Parallel** | **M2a** (Gamepad + Watchdog + Config) ∥ **M2b** (F1 25 UDP Parser + Simulator) ∥ **M4a** (Android Quaternion Steering Math). |
| **Stage C** | **Parallel** | **M2c** (Desktop UDP Server + Discovery) ∥ **M4b** (Android UDP Client + Discovery + Haptics + DataStore). |
| **Stage D** | **Parallel** | **M3** (Desktop PySide6 GUI) ∥ **M5** (Android Racing Cockpit UI). |
| **Stage E** | Sequential (Integration) | **M6**: `SET` / `EDIT` / `DIAG` modals, cross-device polish, and full hardware E2E verification. |

---

## 4. Technical Risks & Mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| **F1 25 UDP struct byte offsets vary slightly from F1 24** | Garbled speed/gear/ERS values in live F1 25 | Verify official EA Sports F1 25 UDP specification byte offsets before coding `packets.py`; validate packet length & `m_packetFormat`, log warnings gracefully instead of crashing, and add unit tests using exact spec byte layouts. |
| **Quaternion twist extraction / pitch coupling** | Steering angle shifts when tilting phone toward/away from face, or jumps at ±180° | Use `TYPE_GAME_ROTATION_VECTOR` (gyro+accel fusion, no compass drift) and compute $q_{\text{rel}} = q_{\text{cal}}^{-1} \otimes q_{\text{cur}}$, then extract the **swing-twist decomposition** around the phone's local Z (screen-normal) axis (`2 * atan2(qz, qw)`), unwrapped continuously across frames. |
| **Multi-touch pointer drop on Android Compose** | Holding Throttle + tapping `+ GEAR` or `BRAKE` resets a pedal | Give each pedal and button its own independent `pointerInput` modifier tracking its specific `PointerId` via `awaitEachGesture` / `awaitPointerEvent()`, never using global `detectVerticalDragGestures` that consume sibling pointers. |
| **Windows Firewall blocks UDP `:47800` / `:47801`** | Phone cannot auto-discover PC or connect over Wi-Fi | Show a 1-click copyable PowerShell firewall command (and manual IP entry) directly in the Desktop Pairing Panel when no packets have arrived yet; never silently modify system firewall without user action. |
| **ViGEmBus driver not yet installed on user's PC** | Desktop app crashes on startup when creating virtual DS4 | Wrap `vgamepad` initialization with graceful detection; fall back automatically to `MockGamepadAdapter` and display an inline status banner with the official ViGEmBus driver install link. |
| **Phone disconnects mid-corner at full throttle** | Car slams into wall stuck at 100% throttle | Desktop `DeadmanWatchdog` checks last packet timestamp every `50ms` and forces steering `0.0`, throttle `0.0`, brake `0.0`, and buttons `0` whenever silence exceeds `300ms` (or on clean exit). |
| **Out-of-order UDP packets over Wi-Fi** | Momentary steering twitch backward | Compare incoming `seq` (`uint32` wrap-safe delta) and discard stale packets older than the latest applied sequence number. |
| **Gradle / Android SDK version mismatch** | Build fails on local machine | Pin `compileSdk = 36`, `targetSdk = 35`, `minSdk = 26`, Java 21 toolchain, and Gradle `8.11.1` matching the verified local `D:\Android\Sdk` (`android-36`, build-tools `35.0.0`/`36.0.0`) and `JDK 21.0.2`. |

---

## 5. Verification Checkpoints Summary

1. **After M1:** Python & Kotlin golden byte-vector unit tests pass (`26 B` & `44 B` exact match).
2. **After M2:** Headless Desktop Engine passes `pytest` (parser, gamepad, 300ms watchdog, loopback UDP) and registers a working DS4/Xbox gamepad in Windows `joy.cpl`.
3. **After M3:** PySide6 Desktop Companion GUI runs smoothly at 30 Hz with live gauges, QR pairing, DS4/Xbox switching, and Demo Lap simulator.
4. **After M4:** Kotlin JVM tests pass for quaternion swing-twist steering math, calibration, deadzone, and protocol codec.
5. **After M5:** Android APK compiles (`assembleDebug`), connects over Wi-Fi via auto-discovery, and drives virtual controller + 60 Hz HUD smoothly with simultaneous multi-touch.
6. **After M6:** `SET`, `EDIT`, `DIAG`, haptics, failsafe watchdog, and live F1 25 driving all verified end-to-end with zero test/lint failures.
