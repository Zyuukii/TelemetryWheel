# TelemetryWheel — Native Android F1 25 Steering Wheel & Desktop Companion

![AI Developed](https://img.shields.io/badge/AI--Developed-Pure%20SDD-1BE6D8?style=flat-square)
![Desktop](https://img.shields.io/badge/Desktop-Python%203.12%20%7C%20PySide6%20%7C%20ViGEmBus-0D4E52?style=flat-square)
![Android](https://img.shields.io/badge/Android-Kotlin%20%7C%20Jetpack%20Compose-28E87A?style=flat-square)
![Game](https://img.shields.io/badge/Game-EA%20Sports%20F1%2025%20UDP-FF4658?style=flat-square)

> **AI-Developed (Pure Spec-Driven Development):** This repository was built end-to-end through **AI-driven Spec-Driven Development (SDD)** — progressing through gated human-reviewed phases ([SPEC.md](docs/SPEC.md) → [PLAN.md](docs/PLAN.md) → [TASKS.md](docs/TASKS.md) → Implementation & Live F1 25 Hardware Testing).

Turn your Android phone into an ultra-low-latency hardware-gyroscope F1 steering wheel, multi-touch analog pedal controller, haptic shifter, and live **EA Sports F1 25** telemetry HUD — paired with a native Windows Desktop Companion App using **ViGEmBus** (DualShock 4 / Xbox 360).

```text
F1 25 (PC) ──[UDP :20777]──▶ Windows Desktop Companion (Python + PySide6 + ViGEmBus)
                                         ▲
                      [Binary UDP 26B/44B | ~2–6ms | LAN Beacon :47800]
                                         ▼
                      Native Android App (Kotlin + Jetpack Compose)
                 (Hardware Quaternion Gyro 100–200Hz • Multi-Touch • Haptics)
```

---

## Tech Stack

### Windows Desktop Companion (`desktop/`)
| Layer | Technology | Purpose |
|---|---|---|
| **Language** | Python `3.12+` | Core runtime, binary struct parsing, multi-threaded UDP sockets |
| **Desktop GUI** | **PySide6 (Qt 6)** | Native dark motorsport window, custom QPainter steering dial & pedal bars, QR pairing, system tray |
| **Virtual Gamepad** | **`vgamepad` + ViGEmBus (`1.22.0`)** | Native Windows virtual **DualShock 4** (including Touchpad special button) & **Xbox 360** controller emulation, with safe `MockGamepadAdapter` fallback |
| **Telemetry Parser** | Python `struct` (Little-Endian) | Zero-dependency EA Sports F1 25 UDP parser (29-byte header + Packet IDs `1`, `2`, `6`, `7`, `13`; supports 22- and 24-car grids) |
| **Config & Pairing** | **Pydantic v2**, **`qrcode[pil]` (Pillow)** | Validated JSON settings, Standard/Simplified/Custom binding presets, rendered QR code |
| **Testing & Linting** | **`pytest`**, **`pytest-cov`**, **`ruff`** | Unit, loopback UDP integration, and offscreen Qt UI smoke tests |

### Native Android Steering Wheel App (`android/`)
| Layer | Technology | Purpose |
|---|---|---|
| **Language & Build** | **Kotlin `2.1`**, Gradle `8.11` (Kotlin DSL), AGP `8.8`, Java `21` | `compileSdk = 36`, `targetSdk = 35`, `minSdk = 26` |
| **UI Framework** | **Jetpack Compose (Material 3)** + Custom `Canvas` | Immersive landscape fullscreen cockpit, isolated `PointerId` multi-touch Brake/Throttle sliders, RPM shift LEDs, `SET` / `EDIT` / `DIAG` overlays |
| **Motion Sensor** | Android `SensorManager` (`TYPE_GAME_ROTATION_VECTOR`) | Hardware quaternion fusion at `100–200 Hz` with swing-twist Z-axis extraction (immune to holding-pitch tilt & `±180°` gimbal wrap) |
| **Networking** | `java.net.DatagramSocket` + `ByteBuffer` (`LITTLE_ENDIAN`) | Pre-allocated zero-GC 100 Hz `26 B` control TX, 60 Hz `44 B` telemetry RX, continuous echo RTT (`ms`), LAN auto-discovery (`:47800`) |
| **Haptics** | Android `VibrationEffect` (`VibratorManager` / `Vibrator`) | Telemetry-driven tactile pulses for gear shifts, RPM redline, DRS activation, and kerb/wheelspin rumble |
| **Persistence** | **Jetpack DataStore (Preferences)** | Persists steering curve, lock angle, paddle ergonomics, haptic levels, custom `EDIT` layout offsets, and last PC IP |
| **Testing** | **JUnit 4**, `kotlinx-coroutines-test` | JVM byte-for-byte wire protocol golden vector tests & quaternion steering math tests |

---

## Core Features

- **Quaternion Swing-Twist Gyro Steering:** Hold your phone at any comfortable pitch tilt toward your face; twisting clockwise steers right smoothly across `60°–180°` lock with 1-tap `CALIBRATE STEERING` (`CAL`) and continuous angle unwrapping.
- **Multi-Touch Isolated Controls:** Analog vertical `BRAKE` and `THROTTLE` sliders (`0–100`), Real F1 ergonomic paddles (`− GEAR` left near Brake, `+ GEAR` right near Throttle) with **Thumb (Bottom)** / **Claw (Top Index)** / **Swap** presets, 2×4 action grid (`CAL`, `MFD`, `DRS`, `ERS`, `PIT`, `RADIO`, `LOOK`, `X RELEASE`), and vertical 4-way D-Pad — all usable simultaneously.
- **Live F1 25 Telemetry Screen & Haptics:** Slim functional-only top bar (no decorative banner) giving maximum height to the 15-LED RPM shift bar, DRS badge, giant Gear, Speed (`km/h`), Lap/Current/Last/Fuel, Position, ERS battery bar, and live Steering Axis Bar (doubles as a touch-steer fallback when `GYRO OFF`).
- **Safety & Diagnostics:** 300ms desktop **Deadman Watchdog** snaps steering, throttle, brake, and buttons to neutral on disconnect; built-in **Demo Lap Simulator** tests the full stack without launching F1 25; live `DIAG` RTT sparkline and sensor telemetry readout.

---

## Binary UDP Protocol Overview

All packets use Little-Endian byte order and magic header `0x5457` (`'TW'`), verified byte-for-byte between `desktop/src/telemetry_wheel/protocol.py` and `android/.../protocol/WireProtocol.kt`:

| Direction | Port | Rate | Size | Contents |
|---|---|---|---|---|
| PC → LAN Broadcast | `47800` | `1 Hz` | JSON | Hostname, control port (`47801`), active controller mode (`ds4`/`xbox360`) |
| Android → PC | `47801` | `100 Hz` | **26 B** | Magic, type, flags, `seq`, `ts_ms`, `steer`, `throttle`, `brake`, `buttons` (14-bit mask) |
| PC → Android | Reply port | `60 Hz` | **44 B** | Magic, type, flags, `seq`, echoed `ts_ms` (for RTT), speed, gear, DRS, RPM, rev LEDs, lap/pos/ERS/fuel, haptic flags & rumble intensity |

---

## Quick Start

### 1. Install ViGEmBus Driver (for Native DS4 / Xbox 360 Input in F1 25)
1. Download and install **`ViGEmBus_1.22.0_x64_x86_arm64.exe`** from [github.com/nefarius/ViGEmBus/releases](https://github.com/nefarius/ViGEmBus/releases).
2. Install `vgamepad` into the desktop virtual environment:
   ```powershell
   desktop\.venv\Scripts\pip install vgamepad
   ```
   *(Without ViGEmBus / `vgamepad`, the Desktop Companion automatically runs in **Mock Mode** so telemetry, gauges, and haptics still work.)*

### 2. Allow Inbound UDP in Windows Firewall (One-Time, Admin PowerShell)
```powershell
New-NetFirewallRule -DisplayName "TelemetryWheel UDP" -Direction Inbound -Protocol UDP -LocalPort 47800,47801 -Action Allow -Profile Any
```
*(If Windows previously created an auto-block rule for `python.exe`, remove it so the allow rule takes effect: `Remove-NetFirewallRule -DisplayName "python.exe"`.)*

### 3. Launch the Windows Desktop Companion
```powershell
desktop\.venv\Scripts\python -m telemetry_wheel.main
```
- Click **Start Demo Lap** to test live telemetry immediately without opening F1 25.
- Click **Bindings...** to switch between **Standard F1 25**, **Simplified**, or **Custom** button mappings (DS4 supports `TOUCHPAD` for Rewind/Flashback).

### 4. Install & Connect the Android App
Build the debug APK:
```powershell
$env:GRADLE_OPTS = "-Djava.net.preferIPv4Stack=true"
.\android\gradlew.bat -p android assembleDebug --no-daemon
```
Install via ADB (or copy `android\app\build\outputs\apk\debug\app-debug.apk` to your phone):
```powershell
& "$env:ANDROID_HOME\platform-tools\adb.exe" install -r android\app\build\outputs\apk\debug\app-debug.apk
```
Connect over the same Wi-Fi (pause VPNs such as Cloudflare WARP / `1.1.1.1` on phone/PC while racing), tap your PC under **Discovered PCs** (or enter its LAN IP & port `47801`), and tap **CALIBRATE STEERING**.

### 5. Configure EA Sports F1 25
- **Telemetry:** *Options & Settings → Settings → Telemetry Settings* → **UDP Telemetry: `On`**, **Broadcast: `Off`**, **IP: `127.0.0.1`**, **Port: `20777`**, **Send Rate: `60Hz`**, **Format: `2025`**.
- **Controls & Calibration:** Select **`DUALSHOCK®4 WIRELESS CONTROLLER PRESET 1`** → **Edit** → **Calibration**: Steering Deadzone `0`, Linearity `0`, Saturation `15–25`; in **Generic Settings**, set **Steering Rate** to `125%–140%`.
- **Rebinding Tip:** Tap **`GYRO OFF`** on your phone while assigning buttons in F1 25 so gyro movement doesn't interfere with button detection, and turn **ERS Assist / DRS Assist** `Off` in Assists for manual control.

---

## Development & Verification Commands

```powershell
# Desktop lint, format check & tests with coverage
desktop\.venv\Scripts\ruff check desktop\src desktop\tests
desktop\.venv\Scripts\ruff format --check desktop\src desktop\tests
desktop\.venv\Scripts\pytest desktop\tests -v --cov=telemetry_wheel --cov-report=term-missing

# Android JVM unit tests & debug APK build
$env:GRADLE_OPTS = "-Djava.net.preferIPv4Stack=true"
.\android\gradlew.bat -p android testDebugUnitTest assembleDebug --no-daemon
```

## Documentation
- [Specification](docs/SPEC.md)
- [Implementation Plan](docs/PLAN.md)
- [Task Breakdown](docs/TASKS.md)

## Contributors
- **[@Zyuukii](https://github.com/Zyuukii)** — Project Owner, Product Vision, Steering Ergonomics, Phase Reviews & Live F1 25 Hardware Testing
- **Antigravity (Google DeepMind AI)** — Pure SDD Specification, System Architecture, Desktop & Android Implementation, Automated Testing & Debugging
