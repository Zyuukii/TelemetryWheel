# Spec: TelemetryWheel — Native Android F1 25 Steering Wheel & Desktop Companion

## Objective

Build **TelemetryWheel**, an ultra-low-latency **Native Android** steering wheel & live F1 25 telemetry HUD paired with a **Native Windows Desktop Companion App**.

- **Who it's for:** PC sim racers playing **EA Sports F1 25** on Windows who want to turn their Android phone into a responsive hardware-gyroscope steering wheel, multi-touch analog pedal controller, button box, haptic shifter, and live F1 telemetry display — without buying dedicated wheel hardware or relying on limited browser sensors or unreliable Bluetooth HID.
- **Core architecture:**
  ```
  F1 25 (PC) ──[UDP :20777]──▶ Windows Desktop Companion App ◀──[Binary UDP ~2–6ms]──▶ Native Android App
                                (Python + PySide6 + vgamepad)   (LAN Auto-Discovery     (Kotlin + Compose,
                                            │                    or USB ADB)             Hardware Gyro,
                               ViGEmBus (DS4 / Xbox 360)                                 Multi-Touch, Haptics)
                                            │
                                            ▼
                                     F1 25 (Native Input)
  ```
- **Why this architecture:**
  - **Native Android Gyroscope (`TYPE_GAME_ROTATION_VECTOR`):** Direct hardware quaternion sensor at 100–200 Hz with zero gimbal-lock jumps, zero magnetometer drift, and no browser HTTPS certificate warnings.
  - **Raw Binary UDP (`26 B` input / `44 B` telemetry):** Eliminates TCP head-of-line blocking for **~2–6 ms Wi-Fi latency** (and `< 2 ms` over USB), with LAN UDP auto-discovery so the phone finds your PC automatically without typing an IP.
  - **ViGEmBus (`vgamepad`):** Registers a true virtual **DualShock 4 (DS4)** or **Xbox 360** controller on Windows so F1 25 natively reads analog steering, analog throttle/brake triggers, gear paddles, D-pad, and action buttons with zero game modifications.
  - **F1 25 UDP Telemetry (`127.0.0.1:20777`):** Built-in game telemetry works locally on any PC install of F1 25 with *Settings → Telemetry Settings → UDP Telemetry: On*.

### Core Feature Set (v1 — Full Reference UI Parity + Native Advantages)

1. **Windows Desktop Companion App (`desktop/`):**
   - Native dark motorsport desktop window (**PySide6 / Qt 6**) with optional minimize-to-tray.
   - **Auto-Discovery + Pairing Panel:** Broadcasts a LAN discovery beacon (`UDP :47800`) so the Android app discovers the PC with 1 tap, plus displays a scannable **QR code** and manual IP/port (`UDP :47801`) fallback.
   - **Virtual Controller Engine:** Switchable **DualShock 4 (DS4)** (default) and **Xbox 360** via ViGEmBus, with automatic fallback to a **Mock Gamepad Adapter** (and clear ViGEmBus install banner) if the driver isn't installed yet.
   - **Binding Presets & Custom Remapping:** Ships with **Standard F1 25 (DS4 / Xbox 360)** defaults, optional quick presets, and full per-button custom remapping persisted to local JSON config.
   - **Live Telemetry & Input Monitor:** Real-time PC-side steering gauge, throttle/brake bars, active button pills, phone RTT (`ms`), input Hz, F1 25 UDP packet rate (`port 20777`, auto-detects `2025` format with graceful fallback), and a 1-click **F1 25 Telemetry Simulator** (`Demo Lap`) for testing without launching F1 25.
   - **Failsafe Deadman Watchdog:** If the Android app disconnects or sends no packet for `> 300ms`, the virtual controller immediately centers steering (`0.0`), zeros throttle/brake (`0.0`), and releases all buttons.

2. **Native Android Steering Wheel & Telemetry App (`android/`):**
   - **Immersive Landscape Cockpit:** Locked landscape fullscreen (`WindowInsetsController` immersive sticky + `FLAG_KEEP_SCREEN_ON`) in a dark obsidian/cyan-teal motorsport HUD matching the reference layout.
   - **Slim Functional-Only Top Bar (No Brand Banner):** Zero wasted vertical space (no decorative logo/title). Left: signal strength bars + live connection dot & latency (`Connected 4ms`). Right: `GYRO ON/OFF` green toggle pill + live angle readout (`+0°`), `PAUSE`, Settings gear icon, and Disconnect/Pairing button.
   - **Left Control Zone:**
     - Full-height multi-touch analog `BRAKE` vertical slider (`0–100` readout, maps to L2/LT).
     - 2×4 tactile button grid: `CAL`, `MFD`, `DRS`, `ERS`, `PIT`, `RADIO`, `LOOK`, `X RELEASE`.
     - `- GEAR` (Downshift) paddle positioned next to Brake by default (real F1 left-hand brake + downshift ergonomics).
   - **Center F1 Telemetry Screen (Expanded Height):**
     - 15-segment RPM shift LED strip (cyan → green → red → purple redline flash) + `DRS` status pill (Off / Available / Active).
     - Large centered Gear indicator (`R`, `N`, `1`–`8`).
     - Left telemetry column: `LAP X/Y`, `CURRENT m:ss.mmm`, `LAST m:ss.mmm`, `FUEL` (kg or remaining laps).
     - Right telemetry column: `POS PXX`, `ERS` segmented battery bar (`0–100%`).
     - Bottom center: live `SPEED` (`km/h`) + real-time horizontal **Steering Axis Bar**.
   - **Right Control Zone:**
     - Vertical 4-way D-Pad (`▼`, `▲`, `◄`, `►`) for MFD navigation.
     - `+ GEAR` (Upshift) paddle positioned next to Throttle by default (real F1 right-hand throttle + upshift ergonomics).
     - Full-height multi-touch analog `THROTTLE` vertical slider (`0–100` readout with glowing cyan fill, maps to R2/RT).
   - **Native Telemetry-Driven Haptics (`VibrationEffect`):**
     - Tactile click on gear paddle shift, subtle buzz on RPM redline shift point, DRS activation pulse, and dynamic rumble on kerbs / wheelspin from F1 25 telemetry — with individual toggles & master intensity slider in `SET`.
   - **Bottom Utility Bar & Calibration Footer:**
     - `SET` modal: steering max lock angle (`60°–180°`), sensitivity/linearity gamma curve, deadzone (`0°–8°`), invert steering, ergonomic paddle presets (**Thumb Bottom-Corner** default vs **Index-Finger Top-Corner Claw** + 1-tap **Swap Gear Paddles**), touch-steer fallback when gyro is off, haptic toggles & intensity, and controller binding preset/customizer.
     - `EDIT` mode (Interactive Layout Editor): drag, reposition, resize, or hide control groups, save custom layout presets, and reset to default (persisted locally via DataStore).
     - `DIAG` modal (Live Diagnostics): live RTT sparkline graph, TX/RX packet Hz, raw quaternion/roll vs calibrated angle, normalized steer/throttle/brake, active button bitmask, haptic event flags, and F1 UDP feed health.
     - Footer bar: live calibration status (`Calibrated: hold your grip, clockwise steers right`), `Edit layout` quick trigger, and `CALIBRATE STEERING` CTA.

---

## Binary UDP Wire Protocol (Shared Contract)

All multi-byte fields are **Little-Endian**. Magic header `0x5457` (`'TW'`).

| Direction | Port | Rate | Packet | Size | Struct Format (`<`) | Fields |
|---|---|---|---|---|---|---|
| PC → LAN Broadcast | `47800` | 1 Hz | `Discovery` | Variable (JSON) | UTF-8 JSON | `{"magic":"TW","v":1,"host":"PC-NAME","port":47801,"mode":"ds4"}` |
| Android → PC | `47801` | 100–120 Hz | `ControlInput` (`type=0x01`) | **26 bytes** | `<HBBIIfffH` | `magic`, `type`, `flags`, `seq`, `ts_ms`, `steer (-1..1)`, `throttle (0..1)`, `brake (0..1)`, `buttons (uint16)` |
| PC → Android | Ephemeral reply port | 60 Hz | `TelemetryFrame` (`type=0x10`) | **44 bytes** | `<HBBIIHbBHBHBBBBBIIffBB` | `magic`, `type`, `flags`, `seq`, `echo_ts_ms`, `speed_kph`, `gear`, `drs_state`, `rpm`, `rev_pct`, `rev_bits`, `lap`, `total_laps`, `pos`, `ers_pct`, `ers_mode`, `cur_lap_ms`, `last_lap_ms`, `fuel_kg`, `fuel_laps`, `haptic_flags`, `rumble_intensity` |

- **RTT Calculation:** Every `TelemetryFrame` echoes the latest `ts_ms` received from the Android app (`echo_ts_ms`), giving continuous real-time RTT (`now_ms - echo_ts_ms`) without extra ping round trips (plus an explicit `type=0x02` Ping / `0x03` Pong heartbeat when idle).

---

## Tech Stack

### Windows Desktop Companion App (`desktop/`)
- **Language:** Python `3.12+` (verified locally: `Python 3.12.6`)
- **Desktop GUI:** `PySide6 >= 6.8` (Qt 6 native dark window, custom gauges, system tray)
- **Virtual Gamepad:** `vgamepad >= 0.1.0` (DS4 & Xbox 360 via Windows **ViGEmBus** `v1.22.0+`)
- **Pairing / Config:** `pydantic >= 2.9`, `qrcode[pil] >= 8.0` (rendered directly in Qt widget)
- **Testing & Linting:** `pytest >= 8.3`, `pytest-cov >= 6.0`, `ruff >= 0.8`

### Native Android App (`android/`)
- **Language:** Kotlin `2.1+`
- **Build & SDK:** Gradle `8.11+` (Kotlin DSL), AGP `8.8+`, Java `21` (verified locally: `21.0.2`), `compileSdk = 36`, `targetSdk = 35`, `minSdk = 26` (Android 8.0+ for modern `VibrationEffect` & fast sensors; verified local SDK: `D:\Android\Sdk`, `android-36`, build-tools `35.0.0`/`36.0.0`)
- **UI Framework:** Jetpack Compose (Material 3 + custom low-latency `Canvas` & `pointerInput` multi-touch handlers)
- **Sensors & Networking:** Android `SensorManager` (`TYPE_GAME_ROTATION_VECTOR`), `java.net.DatagramSocket` (dedicated background coroutine/thread), `java.nio.ByteBuffer` (`ByteOrder.LITTLE_ENDIAN`), `VibrationEffect`
- **Persistence:** Jetpack `DataStore` (Preferences) for steering config, presets, layout coordinates, and last-connected PC IP
- **QR Scanner (Optional Fallback):** CameraX + ML Kit Barcode Scanning (or 1-tap LAN auto-discovery primary + manual IP input — zero camera permission required for auto-discovery!)
- **Testing & Linting:** JUnit 5 / JUnit 4, Kotlinx Coroutines Test, Compose UI Tests

---

## Commands

All commands run in **Windows PowerShell** from `d:\Antigrav\Projects\TelemetryWheel`.

```powershell
# --- Desktop Companion (Python + PySide6) ---
py -m venv desktop\.venv
desktop\.venv\Scripts\pip install -r desktop\requirements.txt -r desktop\requirements-dev.txt

# Run Desktop Companion GUI
desktop\.venv\Scripts\python -m telemetry_wheel.main

# Run Desktop Companion headless (CLI/debug mode)
desktop\.venv\Scripts\python -m telemetry_wheel.main --headless

# Run Standalone F1 25 UDP Telemetry Simulator
desktop\.venv\Scripts\python -m telemetry_wheel.simulator --host 127.0.0.1 --port 20777 --hz 60

# Desktop Tests & Lint
desktop\.venv\Scripts\pytest desktop\tests -v --cov=telemetry_wheel --cov-report=term-missing
desktop\.venv\Scripts\ruff check desktop\src desktop\tests
desktop\.venv\Scripts\ruff format --check desktop\src desktop\tests

# --- Native Android App (Kotlin + Jetpack Compose) ---
# Unit Tests (JVM — no emulator required)
.\android\gradlew.bat -p android testDebugUnitTest

# Build Debug APK
.\android\gradlew.bat -p android assembleDebug

# Install APK onto connected Android phone via ADB
& "$env:ANDROID_HOME\platform-tools\adb.exe" install -r android\app\build\outputs\apk\debug\app-debug.apk

# Optional USB Wired Mode (forwards PC UDP/discovery or direct USB tethering)
& "$env:ANDROID_HOME\platform-tools\adb.exe" devices
```

---

## Project Structure

```text
TelemetryWheel/
├── docs/
│   ├── SPEC.md                              → This specification (living source of truth)
│   ├── PLAN.md                              → Phase 2 technical implementation plan
│   └── TASKS.md                             → Phase 3 discrete task checklist
├── desktop/
│   ├── pyproject.toml                       → Python package, ruff & pytest config
│   ├── requirements.txt                     → Runtime deps (PySide6, vgamepad, pydantic, qrcode)
│   ├── requirements-dev.txt                 → Dev deps (pytest, pytest-cov, ruff)
│   ├── src/telemetry_wheel/
│   │   ├── main.py                          → App entrypoint (Qt GUI + optional --headless)
│   │   ├── config.py                        → Pydantic config, binding presets & JSON persistence
│   │   ├── protocol.py                      → Shared binary UDP pack/unpack & WheelButton IntFlag
│   │   ├── gamepad/
│   │   │   ├── base.py                      → GamepadAdapter ABC + InputState + ButtonMapping
│   │   │   ├── vigem.py                     → ViGEmBus DS4 & Xbox 360 adapters (vgamepad)
│   │   │   ├── mock.py                      → Safe MockGamepadAdapter (tests / missing ViGEmBus)
│   │   │   └── watchdog.py                  → 300ms deadman neutral-reset watchdog
│   │   ├── telemetry/
│   │   │   ├── packets.py                   → F1 25 Little-Endian parser (Packet IDs 1, 2, 6, 7, 13)
│   │   │   ├── listener.py                  → UDP :20777 listener + haptic trigger detector
│   │   │   └── simulator.py                 → Built-in F1 25 UDP Demo Lap packet generator
│   │   ├── net/
│   │   │   ├── server.py                    → High-frequency binary UDP server (:47801) & telemetry TX
│   │   │   └── discovery.py                 → LAN UDP broadcast beacon (:47800) + local IP helper
│   │   └── ui/
│   │       ├── main_window.py               → PySide6 dark motorsport Desktop Companion window
│   │       ├── pairing_panel.py             → Auto-discovery status, QR code widget & IP display
│   │       ├── input_monitor.py             → Live steering dial, throttle/brake bars & button pills
│   │       └── binding_dialog.py            → Standard / Optional / Custom DS4 & Xbox remapper
│   └── tests/
│       ├── test_protocol.py                 → Binary pack/unpack round-trip & fuzz resilience
│       ├── test_packets.py                  → F1 25 UDP packet parsing (IDs 1, 2, 6, 7, 13)
│       ├── test_gamepad.py                  → Axis scaling, DS4/Xbox mappings & 300ms watchdog
│       └── test_udp_server.py               → Loopback UDP control → gamepad & telemetry TX tests
├── android/
│   ├── settings.gradle.kts
│   ├── build.gradle.kts
│   ├── gradle/wrapper/
│   └── app/
│       ├── build.gradle.kts
│       └── src/
│           ├── main/
│           │   ├── AndroidManifest.xml      → INTERNET, ACCESS_NETWORK_STATE, VIBRATE, landscape lock
│           │   └── java/com/telemetrywheel/app/
│           │       ├── MainActivity.kt      → Immersive sticky fullscreen, KEEP_SCREEN_ON, lifecycle
│           │       ├── protocol/
│           │       │   └── WireProtocol.kt  → Exact 26B/44B ByteBuffer codec + WheelButton bitmask
│           │       ├── sensor/
│           │       │   ├── SteeringMath.kt  → Pure quaternion delta, roll extraction, deadzone & curve
│           │       │   └── GyroTracker.kt   → SensorManager TYPE_GAME_ROTATION_VECTOR (100-200Hz)
│           │       ├── net/
│           │       │   ├── UdpWheelClient.kt→ 100Hz UDP TX + Telemetry RX + RTT tracker
│           │       │   └── PcDiscovery.kt   → UDP :47800 LAN auto-discovery listener
│           │       ├── haptics/
│           │       │   └── HapticEngine.kt  → VibrationEffect for shift, redline, DRS, kerb/slip
│           │       ├── state/
│           │       │   ├── WheelModels.kt   → TelemetryState, Settings, LayoutConfig, Presets
│           │       │   └── SettingsRepo.kt  → Jetpack DataStore persistence
│           │       └── ui/
│           │           ├── theme/Theme.kt   → Dark obsidian & cyan-teal motorsport palette
│           │           ├── ConnectOverlay.kt→ Auto-discovered PC list + manual IP + quick connect
│           │           ├── WheelScreen.kt   → Root landscape cockpit layout
│           │           ├── TopBar.kt        → Slim utility-only bar (signal/ms, GYRO, angle, PAUSE, icons)
│           │           ├── PedalSlider.kt   → Multi-touch analog Brake / Throttle Canvas slider
│           │           ├── TelemetryHud.kt  → Center F1 screen (RPM LEDs, Gear, Speed, Lap/Fuel/Pos/ERS/DRS, Steer bar)
│           │           ├── ControlPads.kt   → 2×4 Action Grid, vertical D-Pad, ergonomic Gear Paddles
│           │           ├── FooterBar.kt     → Calibration hint, Edit layout shortcut, CALIBRATE STEERING CTA
│           │           ├── SettingsSheet.kt → SET modal (gyro, ergonomics, haptics, presets/bindings)
│           │           ├── DiagnosticsSheet.kt → DIAG modal (RTT graph, Hz, gyro/axis values, UDP health)
│           │           └── LayoutEditor.kt  → EDIT mode drag/scale/hide overlay & reset
│           └── test/java/com/telemetrywheel/app/
│               ├── WireProtocolTest.kt      → Byte-exact compatibility tests matching Python struct
│               └── SteeringMathTest.kt      → Quaternion calibration, wrap-around, deadzone & curve tests
└── .gitignore
```

---

## Code Style

### Python (`desktop/`)
- **Formatter / Linter:** `ruff` (line length `100`, Python 3.12 native union types `X | None`).
- **Hot-path rule:** Precompile all `struct.Struct` formats; never allocate Qt widgets or run heavy I/O on the UDP socket thread — push snapshots to the Qt UI at `30 Hz` via signals/thread-safe state.

```python
from enum import IntFlag
import struct

CONTROL_MAGIC = 0x5457  # 'TW'
CONTROL_STRUCT = struct.Struct("<HBBIIfffH")  # 26 bytes


class WheelButton(IntFlag):
    NONE = 0
    GEAR_UP = 1 << 0
    GEAR_DOWN = 1 << 1
    DRS = 1 << 2
    ERS = 1 << 3
    MFD = 1 << 4
    PIT = 1 << 5
    RADIO = 1 << 6
    LOOK = 1 << 7
    CLUTCH_RELEASE = 1 << 8
    DPAD_UP = 1 << 9
    DPAD_DOWN = 1 << 10
    DPAD_LEFT = 1 << 11
    DPAD_RIGHT = 1 << 12
    PAUSE = 1 << 13
```

### Kotlin (`android/`)
- **Idiomatic Kotlin + Compose:** Pure math (`SteeringMath`, `WireProtocol`) has zero Android framework imports so it runs instantaneously on the JVM via `./gradlew testDebugUnitTest`.
- **Zero-Allocation Hot Loop:** Reuse pre-allocated `ByteBuffer` instances inside the 100 Hz UDP transmit loop; handle each pedal/button with independent multi-touch `PointerId` tracking so **Brake + Throttle + Gear Paddle + DRS work simultaneously**.

```kotlin
data class SteeringConfig(
    val maxLockDeg: Float = 135f,
    val deadzoneDeg: Float = 2f,
    val linearity: Float = 1.2f,
    val invert: Boolean = false,
)

fun normalizeSteeringAngle(rawDeltaDeg: Float, cfg: SteeringConfig): Float {
    val signed = if (cfg.invert) -rawDeltaDeg else rawDeltaDeg
    val absDeg = kotlin.math.abs(signed)
    if (absDeg <= cfg.deadzoneDeg) return 0f

    val usable = (cfg.maxLockDeg - cfg.deadzoneDeg).coerceAtLeast(1f)
    val linear = ((absDeg - cfg.deadzoneDeg) / usable).coerceIn(0f, 1f)
    val curved = kotlin.math.pow(linear.toDouble(), cfg.linearity.toDouble()).toFloat()
    return kotlin.math.sign(signed) * curved
}
```

---

## Testing Strategy

| Layer | Framework | Location | What It Verifies |
|---|---|---|---|
| **Desktop Unit** | `pytest` | `desktop/tests/test_protocol.py`, `test_packets.py`, `test_gamepad.py` | Binary 26B/44B codec, F1 25 UDP packet parsing (IDs 1, 2, 6, 7, 13), malformed packet resilience, DS4/Xbox axis & button mappings, 300ms watchdog neutral-reset. |
| **Desktop Integration** | `pytest` | `desktop/tests/test_udp_server.py` | Real loopback UDP sockets: control datagram → `MockGamepadAdapter` state, echo RTT telemetry reply, LAN discovery beacon payload. |
| **Android Unit** | JUnit (JVM) | `android/app/src/test/...` | Byte-for-byte wire protocol compatibility with Python golden test vectors, quaternion calibration & wrap-around stability, deadzone & sensitivity curves. |
| **Android Build Verification** | Gradle | `.\android\gradlew.bat -p android assembleDebug` | Clean compilation of Kotlin, Jetpack Compose UI, sensors, haptics, and APK packaging against local Android SDK 36. |
| **Live Hardware E2E** | Simulator + Android Phone + Windows `joy.cpl` + F1 25 | Real devices | Auto-discovery connect → gyro steering & simultaneous multi-touch pedals/paddles → verified in Windows `joy.cpl`, haptics felt on phone, live HUD driven by F1 25 UDP telemetry. |

**Coverage Target:** `>= 80%` on Python protocol, telemetry parser, gamepad adapter, and watchdog modules; `100%` on Kotlin `WireProtocol` and `SteeringMath`.

---

## Boundaries

- **Always do:**
  - Validate magic bytes, packet length, and clamp all incoming axis values (`steer ∈ [-1, 1]`, `throttle/brake ∈ [0, 1]`) before forwarding to ViGEmBus.
  - Reset all virtual gamepad axes and buttons to neutral on disconnect, app exit, or `> 300ms` input timeout.
  - Keep `desktop/src/telemetry_wheel/protocol.py` and `android/.../WireProtocol.kt` byte-for-byte identical, verified by shared golden byte-vector tests.
  - Run `pytest`, `ruff`, and Gradle `testDebugUnitTest` + `assembleDebug` before marking implementation tasks done.
- **Ask first:**
  - Adding any new third-party dependency beyond those listed in Tech Stack.
  - Changing the binary UDP packet layouts once Phase 2 begins.
  - Modifying Windows Firewall rules or installing system drivers (`ViGEmBus`) automatically.
- **Never do:**
  - Touch, hook, patch, or read F1 25 game files or process memory (strictly use official UDP telemetry + ViGEmBus input).
  - Commit generated local user settings, signing keystores, or build artifacts (`desktop/.venv`, `android/app/build`).
  - Leave failing tests commented out or bypassed.

---

## Success Criteria

This project is complete when all of the following verifiable conditions are met:

1. **Virtual Controller Detection:** Launching the Windows Desktop Companion App with ViGEmBus installed creates a live virtual **DS4** (and switchable **Xbox 360**) controller recognized by Windows `joy.cpl` and F1 25; without ViGEmBus, it launches cleanly in Mock mode with an install guide banner.
2. **Instant LAN Discovery & Sub-10ms Latency:** Opening the Android app on the same Wi-Fi auto-discovers the running Desktop App (1-tap connect, plus manual IP / QR fallback) and sustains **RTT `< 10ms`** on 5 GHz Wi-Fi with zero dropped multi-touch inputs when holding Brake/Throttle while tapping Gear Paddles or Action buttons.
3. **Hardware Quaternion Gyro Steering:** Tapping `CALIBRATE STEERING` (or `CAL`) zeros the phone's current grip; rotating clockwise steers right smoothly across the full configured lock range (`60°–180°`) at `100+ Hz` with zero `±180°` jump glitches, updating the top angle readout and center steering bar smoothly.
4. **Live F1 25 Telemetry HUD & Haptics:** F1 25 UDP Telemetry (`port 20777`, format `2025`) — or the Desktop App's built-in **Demo Lap Simulator** — drives the center HUD at `60 Hz` (15-LED RPM strip, Gear, Speed, Lap, Current/Last times, Fuel, Position, ERS bar, DRS pill) and triggers configurable native Android haptic pulses on gear shift, redline, DRS, and kerb/wheelspin.
5. **Failsafe Safety:** Closing the Android app or dropping Wi-Fi resets steering, throttle, brake, and all buttons to neutral within **`<= 350ms`**.
6. **Full Customization & Diagnostics:** Slim functional top bar (no wasted brand header), ergonomic Real F1 paddles (`- GEAR` left / `+ GEAR` right) with Thumb/Claw/Swap presets, Standard + Optional + Custom button remapping (`SET`), drag/resize/reset Layout Editor (`EDIT`), and live Diagnostics (`DIAG`).
7. **Automated Verification:** Python `pytest` + `ruff` and Android Gradle `testDebugUnitTest` + `assembleDebug` all pass with `0` errors.

---

## Resolved Decisions

1. **Native Android + Native Windows Desktop Architecture:** Upgraded from browser PWA to **Native Kotlin (Jetpack Compose)** Android app + **Python (PySide6 + vgamepad)** Windows Desktop Companion over **raw binary UDP** for hardware 100–200 Hz gyro, ~2–6 ms latency, zero HTTPS warnings, immersive fullscreen, and native telemetry haptics.
2. **Button Bindings:** Ships with **Standard F1 25 (DS4 & Xbox 360)** presets, optional quick presets, and full **per-button custom remapping**.
3. **Ergonomic Gear Paddles:** Default follows real F1 ergonomics (**`- GEAR` left** near Brake, **`+ GEAR` right** near Throttle) plus Thumb (bottom) vs Claw (top) comfort presets, 1-tap Swap, and `EDIT` layout positioning.
4. **Zero Wasted Header Space:** No decorative brand banner in the top bar; maximum screen height reserved for Telemetry HUD & pedals.
