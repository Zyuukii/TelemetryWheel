package com.telemetrywheel.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.telemetrywheel.app.haptics.HapticEngine
import com.telemetrywheel.app.net.PcDiscovery
import com.telemetrywheel.app.net.UdpWheelClient
import com.telemetrywheel.app.protocol.DrsState
import com.telemetrywheel.app.protocol.TelemetryFrame
import com.telemetrywheel.app.protocol.WheelButton
import com.telemetrywheel.app.sensor.GyroTracker
import com.telemetrywheel.app.state.PaddleStyle
import com.telemetrywheel.app.state.SettingsRepo
import com.telemetrywheel.app.state.WheelLayoutConfig
import com.telemetrywheel.app.state.WheelSettings
import com.telemetrywheel.app.ui.theme.HudColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sin

@Composable
fun WheelScreen(
    gyroTracker: GyroTracker,
    udpClient: UdpWheelClient,
    pcDiscovery: PcDiscovery,
    hapticEngine: HapticEngine,
    settingsRepo: SettingsRepo,
) {
    val scope = rememberCoroutineScope()
    val settings by settingsRepo.settingsFlow.collectAsState(initial = WheelSettings())
    val discoveredPcs by pcDiscovery.discovered.collectAsState()
    val liveTelemetry by udpClient.telemetry.collectAsState()
    val diag by udpClient.diagnostics.collectAsState()
    val gyroSample by gyroTracker.sampleFlow.collectAsState()

    var showConnect by remember { mutableStateOf(true) }
    var offlinePreview by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var editMode by remember { mutableStateOf(false) }
    var selectedZoneId by remember { mutableStateOf("ACTIONS") }
    var calibrationMsg by remember { mutableStateOf("Calibrated: hold your grip, clockwise steers right") }

    var throttle by remember { mutableFloatStateOf(0f) }
    var brake by remember { mutableFloatStateOf(0f) }
    var touchSteer by remember { mutableFloatStateOf(0f) }
    var buttonsMask by remember { mutableIntStateOf(WheelButton.NONE) }
    var demoTelemetry by remember { mutableStateOf(TelemetryFrame(gear = 6, speedKph = 238, lap = 5, totalLaps = 20, pos = 20, ersPct = 65, revPct = 68, curLapMs = 58_979, lastLapMs = 111_570)) }

    // Keep hardware tracker & haptic engine synchronized with persisted settings
    LaunchedEffect(settings.steering) {
        gyroTracker.config = settings.steering
    }
    LaunchedEffect(settings.haptics) {
        hapticEngine.settings = settings.haptics
    }

    // Active steering value: hardware quaternion gyro when ON, touch-steer bar when OFF
    val activeSteer = if (settings.gyroEnabled) gyroSample.normalizedSteer else touchSteer
    val displayDeg = if (settings.gyroEnabled) gyroSample.calibratedDeg else touchSteer * settings.steering.maxLockDeg

    // Push live driving axes & bitmask to the 100 Hz UDP client
    LaunchedEffect(activeSteer, throttle, brake, buttonsMask, gyroSample) {
        udpClient.steer = activeSteer
        udpClient.throttle = throttle
        udpClient.brake = brake
        udpClient.buttonsMask = buttonsMask
        udpClient.rawAngleDeg = gyroSample.rawTwistDeg
        udpClient.calibratedAngleDeg = displayDeg
    }

    // Gentle animated preview telemetry when user chooses "OFFLINE DEMO"
    LaunchedEffect(offlinePreview) {
        if (!offlinePreview) return@LaunchedEffect
        var tick = 0L
        while (offlinePreview) {
            tick++
            val t = tick * 0.05f
            val speed = (140 + 135 * (0.5f + 0.5f * sin(t * 0.6f))).toInt()
            val gear = (1 + speed / 38).coerceIn(1, 8)
            val revPct = (((speed % 38) / 38f) * 75f + 25f).toInt().coerceIn(0, 100)
            demoTelemetry = TelemetryFrame(
                speedKph = speed,
                gear = gear,
                drsState = if (speed > 240) DrsState.ACTIVE else if (speed > 210) DrsState.AVAILABLE else DrsState.OFF,
                rpm = 8200 + revPct * 42,
                revPct = revPct,
                lap = 5,
                totalLaps = 20,
                pos = 4,
                ersPct = (45 + 40 * (0.5f + 0.5f * sin(t * 0.25f))).toInt(),
                curLapMs = (58_000L + tick * 50L) % 85_000L,
                lastLapMs = 81_570L,
                fuelLaps = 12.4f,
            )
            delay(50L)
        }
    }

    fun updateSettings(next: WheelSettings) {
        scope.launch { settingsRepo.save(next) }
    }

    fun setButtonBit(bit: Int, pressed: Boolean) {
        if (pressed && (bit == WheelButton.GEAR_UP || bit == WheelButton.GEAR_DOWN)) {
            if ((buttonsMask and bit) == 0) hapticEngine.triggerGearShift()
        }
        buttonsMask = if (pressed) buttonsMask or bit else buttonsMask and bit.inv()
    }

    fun calibrateNow() {
        gyroTracker.calibrate()
        touchSteer = 0f
        hapticEngine.triggerCalibrate()
        calibrationMsg = "Calibrated: hold your grip, clockwise steers right"
    }

    val displayedTelemetry = if (offlinePreview && !diag.connected) demoTelemetry else liveTelemetry
    val leftIsUpshift = settings.layout.swapPaddles
    val leftGearBit = if (leftIsUpshift) WheelButton.GEAR_UP else WheelButton.GEAR_DOWN
    val rightGearBit = if (leftIsUpshift) WheelButton.GEAR_DOWN else WheelButton.GEAR_UP
    val clawTop = settings.layout.paddleStyle == PaddleStyle.CLAW_TOP

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(HudColors.BgRadialGlow, HudColors.BgDeep),
                    radius = 900f,
                )
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Slim utility-only Top Bar (zero wasted brand header)
            TopBar(
                connected = diag.connected,
                offlinePreview = offlinePreview,
                rttMs = diag.rttMs,
                gyroEnabled = settings.gyroEnabled,
                steeringDeg = displayDeg,
                pausePressed = (buttonsMask and WheelButton.PAUSE) != 0,
                onToggleGyro = { updateSettings(settings.copy(gyroEnabled = !settings.gyroEnabled)) },
                onPauseChanged = { setButtonBit(WheelButton.PAUSE, it) },
                onOpenSettings = { showSettings = true },
                onOpenConnect = { showConnect = true },
            )

            // Main Racing Cockpit Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Far Left: Analog BRAKE Slider
                PedalSlider(
                    label = "BRAKE",
                    value = brake,
                    accentColor = HudColors.Red,
                    widthDp = settings.layout.pedalWidthDp.dp,
                    onValueChange = { brake = it },
                )

                // Left Inner Column: Action Pad + Ergonomic Left Gear Paddle
                Column(
                    modifier = Modifier.fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (clawTop) {
                        EditableZone(
                            zoneName = "LEFT GEAR",
                            zone = settings.layout.gearLeft,
                            editMode = editMode,
                            selected = selectedZoneId == "LEFT GEAR",
                            onSelect = { selectedZoneId = "LEFT GEAR" },
                            onDragDelta = { dx, dy ->
                                updateSettings(
                                    settings.copy(
                                        layout = updateLayoutZone(settings.layout, "LEFT GEAR") {
                                            it.copy(offsetX = it.offsetX + dx, offsetY = it.offsetY + dy)
                                        }
                                    )
                                )
                            },
                        ) {
                            GearPaddle(
                                isUpshift = leftIsUpshift,
                                pressed = (buttonsMask and leftGearBit) != 0,
                                onPressedChange = { setButtonBit(leftGearBit, it) },
                            )
                        }
                    }

                    EditableZone(
                        zoneName = "ACTIONS",
                        zone = settings.layout.actionPad,
                        editMode = editMode,
                        selected = selectedZoneId == "ACTIONS",
                        onSelect = { selectedZoneId = "ACTIONS" },
                        onDragDelta = { dx, dy ->
                            updateSettings(
                                settings.copy(
                                    layout = updateLayoutZone(settings.layout, "ACTIONS") {
                                        it.copy(offsetX = it.offsetX + dx, offsetY = it.offsetY + dy)
                                    }
                                )
                            )
                        },
                    ) {
                        ActionPadGrid(
                            buttonsMask = buttonsMask,
                            onButtonChange = ::setButtonBit,
                            onCalibrateClick = ::calibrateNow,
                        )
                    }

                    if (!clawTop) {
                        EditableZone(
                            zoneName = "LEFT GEAR",
                            zone = settings.layout.gearLeft,
                            editMode = editMode,
                            selected = selectedZoneId == "LEFT GEAR",
                            onSelect = { selectedZoneId = "LEFT GEAR" },
                            onDragDelta = { dx, dy ->
                                updateSettings(
                                    settings.copy(
                                        layout = updateLayoutZone(settings.layout, "LEFT GEAR") {
                                            it.copy(offsetX = it.offsetX + dx, offsetY = it.offsetY + dy)
                                        }
                                    )
                                )
                            },
                        ) {
                            GearPaddle(
                                isUpshift = leftIsUpshift,
                                pressed = (buttonsMask and leftGearBit) != 0,
                                onPressedChange = { setButtonBit(leftGearBit, it) },
                            )
                        }
                    }
                }

                // Center: Expanded F1 Telemetry Screen + SET / EDIT / DIAG Tiles
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TelemetryHud(
                        telemetry = displayedTelemetry,
                        steerAxis = activeSteer,
                        touchSteerEnabled = !settings.gyroEnabled,
                        onTouchSteerChange = { touchSteer = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                    Spacer(Modifier.height(6.dp))
                    UtilityTileRow(
                        editActive = editMode,
                        onOpenSet = { showSettings = true },
                        onToggleEdit = { editMode = !editMode },
                        onOpenDiag = { showDiagnostics = true },
                    )
                }

                // Right Inner Column: Vertical D-Pad + Ergonomic Right Gear Paddle
                Column(
                    modifier = Modifier.fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (clawTop) {
                        EditableZone(
                            zoneName = "RIGHT GEAR",
                            zone = settings.layout.gearRight,
                            editMode = editMode,
                            selected = selectedZoneId == "RIGHT GEAR",
                            onSelect = { selectedZoneId = "RIGHT GEAR" },
                            onDragDelta = { dx, dy ->
                                updateSettings(
                                    settings.copy(
                                        layout = updateLayoutZone(settings.layout, "RIGHT GEAR") {
                                            it.copy(offsetX = it.offsetX + dx, offsetY = it.offsetY + dy)
                                        }
                                    )
                                )
                            },
                        ) {
                            GearPaddle(
                                isUpshift = !leftIsUpshift,
                                pressed = (buttonsMask and rightGearBit) != 0,
                                onPressedChange = { setButtonBit(rightGearBit, it) },
                            )
                        }
                    }

                    EditableZone(
                        zoneName = "DPAD",
                        zone = settings.layout.dpad,
                        editMode = editMode,
                        selected = selectedZoneId == "DPAD",
                        onSelect = { selectedZoneId = "DPAD" },
                        onDragDelta = { dx, dy ->
                            updateSettings(
                                settings.copy(
                                    layout = updateLayoutZone(settings.layout, "DPAD") {
                                        it.copy(offsetX = it.offsetX + dx, offsetY = it.offsetY + dy)
                                    }
                                )
                            )
                        },
                    ) {
                        DPadStack(
                            buttonsMask = buttonsMask,
                            onButtonChange = ::setButtonBit,
                        )
                    }

                    if (!clawTop) {
                        EditableZone(
                            zoneName = "RIGHT GEAR",
                            zone = settings.layout.gearRight,
                            editMode = editMode,
                            selected = selectedZoneId == "RIGHT GEAR",
                            onSelect = { selectedZoneId = "RIGHT GEAR" },
                            onDragDelta = { dx, dy ->
                                updateSettings(
                                    settings.copy(
                                        layout = updateLayoutZone(settings.layout, "RIGHT GEAR") {
                                            it.copy(offsetX = it.offsetX + dx, offsetY = it.offsetY + dy)
                                        }
                                    )
                                )
                            },
                        ) {
                            GearPaddle(
                                isUpshift = !leftIsUpshift,
                                pressed = (buttonsMask and rightGearBit) != 0,
                                onPressedChange = { setButtonBit(rightGearBit, it) },
                            )
                        }
                    }
                }

                // Far Right: Analog THROTTLE Slider
                PedalSlider(
                    label = "THROTTLE",
                    value = throttle,
                    accentColor = HudColors.Cyan,
                    widthDp = settings.layout.pedalWidthDp.dp,
                    onValueChange = { throttle = it },
                )
            }

            // Bottom Footer Bar
            FooterBar(
                gyroEnabled = settings.gyroEnabled,
                editActive = editMode,
                calibrationMessage = calibrationMsg,
                onToggleEdit = { editMode = !editMode },
                onCalibrate = ::calibrateNow,
            )
        }

        // Floating Layout Editor Toolbar when EDIT is active
        if (editMode) {
            LayoutEditorToolbar(
                selectedZoneLabel = selectedZoneId,
                selectedZone = readLayoutZone(settings.layout, selectedZoneId),
                onScaleDelta = { delta ->
                    updateSettings(
                        settings.copy(
                            layout = updateLayoutZone(settings.layout, selectedZoneId) {
                                it.copy(scale = (it.scale + delta).coerceIn(0.75f, 1.3f))
                            }
                        )
                    )
                },
                onToggleVisible = {
                    updateSettings(
                        settings.copy(
                            layout = updateLayoutZone(settings.layout, selectedZoneId) {
                                it.copy(visible = !it.visible)
                            }
                        )
                    )
                },
                onResetAll = { updateSettings(settings.copy(layout = WheelLayoutConfig())) },
                onDone = { editMode = false },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 36.dp),
            )
        }

        // Modals
        if (showSettings) {
            SettingsSheet(
                settings = settings,
                onUpdate = ::updateSettings,
                onClose = { showSettings = false },
            )
        }

        if (showDiagnostics) {
            DiagnosticsSheet(
                diag = diag,
                hasGyroSensor = gyroTracker.hasHardwareSensor,
                onClose = { showDiagnostics = false },
            )
        }

        if (showConnect) {
            ConnectOverlay(
                discoveredPcs = discoveredPcs,
                initialIp = settings.lastPcIp,
                initialPort = settings.lastPcPort,
                onConnect = { ip, port ->
                    offlinePreview = false
                    updateSettings(settings.copy(lastPcIp = ip, lastPcPort = port))
                    udpClient.connect(scope, ip, port)
                    showConnect = false
                },
                onPreviewOffline = {
                    udpClient.disconnect()
                    offlinePreview = true
                    showConnect = false
                },
                onDismiss = if (diag.connected || offlinePreview) {
                    { showConnect = false }
                } else {
                    null
                },
            )
        }
    }
}
