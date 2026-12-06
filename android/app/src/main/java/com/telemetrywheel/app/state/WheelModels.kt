package com.telemetrywheel.app.state

import com.telemetrywheel.app.protocol.WireConstants
import com.telemetrywheel.app.sensor.SteeringConfig

enum class PaddleStyle {
    THUMB_BOTTOM, // Easy thumb reach beside lower pedal edge
    CLAW_TOP,     // Index-finger real steering wheel paddle reach at top corners
}

data class HapticSettings(
    val enabled: Boolean = true,
    val intensity: Float = 0.75f,
    val gearShift: Boolean = true,
    val redline: Boolean = true,
    val drs: Boolean = true,
    val kerbAndSlip: Boolean = true,
)

data class ZoneOffset(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
    val visible: Boolean = true,
)

data class WheelLayoutConfig(
    val swapPaddles: Boolean = false, // Default Real F1: Left = -GEAR, Right = +GEAR
    val paddleStyle: PaddleStyle = PaddleStyle.THUMB_BOTTOM,
    val pedalWidthDp: Float = 92f,
    val actionPad: ZoneOffset = ZoneOffset(),
    val dpad: ZoneOffset = ZoneOffset(),
    val gearLeft: ZoneOffset = ZoneOffset(),
    val gearRight: ZoneOffset = ZoneOffset(),
)

data class WheelSettings(
    val steering: SteeringConfig = SteeringConfig(),
    val gyroEnabled: Boolean = true,
    val haptics: HapticSettings = HapticSettings(),
    val layout: WheelLayoutConfig = WheelLayoutConfig(),
    val lastPcIp: String = "",
    val lastPcPort: Int = WireConstants.DEFAULT_CONTROL_PORT,
)

data class DiscoveredPc(
    val host: String,
    val ip: String,
    val port: Int,
    val mode: String,
    val lastSeenMs: Long,
)

data class DiagnosticsSnapshot(
    val connected: Boolean = false,
    val endpoint: String = "",
    val rttMs: Int = 0,
    val rttHistory: List<Int> = emptyList(),
    val txHz: Int = 0,
    val rxHz: Int = 0,
    val rawAngleDeg: Float = 0f,
    val calibratedAngleDeg: Float = 0f,
    val steerOut: Float = 0f,
    val throttleOut: Float = 0f,
    val brakeOut: Float = 0f,
    val buttonsMask: Int = 0,
    val hapticFlags: Int = 0,
    val rumbleIntensity: Int = 0,
    val telemetryAgeMs: Long = -1L,
)
