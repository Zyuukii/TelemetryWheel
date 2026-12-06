package com.telemetrywheel.app.haptics

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.telemetrywheel.app.protocol.DrsState
import com.telemetrywheel.app.protocol.HapticFlags
import com.telemetrywheel.app.protocol.TelemetryFrame
import com.telemetrywheel.app.state.HapticSettings

/**
 * Telemetry-driven native Android haptic engine using VibrationEffect amplitude control.
 */
class HapticEngine(context: Context) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        mgr?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    @Volatile
    var settings: HapticSettings = HapticSettings()

    private var lastRedlineMs = 0L
    private var lastRumbleMs = 0L
    private var prevDrsState = DrsState.OFF

    fun triggerGearShift() {
        val cfg = settings
        if (!cfg.enabled || !cfg.gearShift) return
        pulse(durationMs = 14L, scale = 0.85f * cfg.intensity)
    }

    fun triggerCalibrate() {
        val cfg = settings
        if (!cfg.enabled) return
        pulse(durationMs = 24L, scale = 0.70f * cfg.intensity)
    }

    fun onTelemetry(frame: TelemetryFrame) {
        val cfg = settings
        if (!cfg.enabled) {
            prevDrsState = frame.drsState
            return
        }
        val now = SystemClock.elapsedRealtime()

        // Rising edge of DRS ACTIVE
        if (cfg.drs && frame.drsState == DrsState.ACTIVE && prevDrsState != DrsState.ACTIVE) {
            pulse(durationMs = 22L, scale = 0.75f * cfg.intensity)
        }
        prevDrsState = frame.drsState

        // RPM redline shift flash pulse (throttled every 130ms)
        val flags = frame.hapticFlags
        if (cfg.redline && (flags and HapticFlags.REDLINE) != 0 && now - lastRedlineMs > 130L) {
            lastRedlineMs = now
            pulse(durationMs = 16L, scale = 0.90f * cfg.intensity)
            return
        }

        // Kerb or wheelspin rumble (throttled every 85ms, scaled by rumbleIntensity)
        val hasSurfaceCue = (flags and (HapticFlags.KERB or HapticFlags.WHEELSPIN)) != 0
        if (cfg.kerbAndSlip && hasSurfaceCue && now - lastRumbleMs > 85L) {
            lastRumbleMs = now
            val norm = (frame.rumbleIntensity.coerceIn(40, 255) / 255f)
            pulse(durationMs = 26L, scale = norm * cfg.intensity)
        }
    }

    private fun pulse(durationMs: Long, scale: Float) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        val amp = (scale.coerceIn(0.05f, 1f) * 255f).toInt().coerceIn(1, 255)
        val effect = if (vib.hasAmplitudeControl()) {
            VibrationEffect.createOneShot(durationMs, amp)
        } else {
            VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vib.vibrate(effect)
    }
}
