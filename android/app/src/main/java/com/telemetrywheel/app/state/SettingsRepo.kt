package com.telemetrywheel.app.state

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.telemetrywheel.app.protocol.WireConstants
import com.telemetrywheel.app.sensor.SteeringConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.wheelDataStore by preferencesDataStore(name = "telemetry_wheel_prefs")

class SettingsRepo(private val context: Context) {

    private object Keys {
        val MAX_LOCK = floatPreferencesKey("max_lock_deg")
        val DEADZONE = floatPreferencesKey("deadzone_deg")
        val LINEARITY = floatPreferencesKey("linearity")
        val SMOOTHING = floatPreferencesKey("smoothing")
        val INVERT = booleanPreferencesKey("invert_steer")
        val GYRO_ENABLED = booleanPreferencesKey("gyro_enabled")

        val HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        val HAPTIC_INTENSITY = floatPreferencesKey("haptic_intensity")
        val HAPTIC_SHIFT = booleanPreferencesKey("haptic_shift")
        val HAPTIC_REDLINE = booleanPreferencesKey("haptic_redline")
        val HAPTIC_DRS = booleanPreferencesKey("haptic_drs")
        val HAPTIC_KERB = booleanPreferencesKey("haptic_kerb")

        val SWAP_PADDLES = booleanPreferencesKey("swap_paddles")
        val PADDLE_STYLE = stringPreferencesKey("paddle_style")
        val PEDAL_WIDTH = floatPreferencesKey("pedal_width_dp")

        val ACTION_OX = floatPreferencesKey("action_ox")
        val ACTION_OY = floatPreferencesKey("action_oy")
        val ACTION_SCALE = floatPreferencesKey("action_scale")
        val ACTION_VIS = booleanPreferencesKey("action_vis")

        val DPAD_OX = floatPreferencesKey("dpad_ox")
        val DPAD_OY = floatPreferencesKey("dpad_oy")
        val DPAD_SCALE = floatPreferencesKey("dpad_scale")
        val DPAD_VIS = booleanPreferencesKey("dpad_vis")

        val GL_OX = floatPreferencesKey("gl_ox")
        val GL_OY = floatPreferencesKey("gl_oy")
        val GL_SCALE = floatPreferencesKey("gl_scale")
        val GL_VIS = booleanPreferencesKey("gl_vis")

        val GR_OX = floatPreferencesKey("gr_ox")
        val GR_OY = floatPreferencesKey("gr_oy")
        val GR_SCALE = floatPreferencesKey("gr_scale")
        val GR_VIS = booleanPreferencesKey("gr_vis")

        val LAST_IP = stringPreferencesKey("last_pc_ip")
        val LAST_PORT = intPreferencesKey("last_pc_port")
    }

    val settingsFlow: Flow<WheelSettings> = context.wheelDataStore.data.map { p ->
        WheelSettings(
            steering = SteeringConfig(
                maxLockDeg = p[Keys.MAX_LOCK] ?: 135f,
                deadzoneDeg = p[Keys.DEADZONE] ?: 2f,
                linearity = p[Keys.LINEARITY] ?: 1.2f,
                smoothing = p[Keys.SMOOTHING] ?: 0.20f,
                invert = p[Keys.INVERT] ?: false,
            ),
            gyroEnabled = p[Keys.GYRO_ENABLED] ?: true,
            haptics = HapticSettings(
                enabled = p[Keys.HAPTIC_ENABLED] ?: true,
                intensity = p[Keys.HAPTIC_INTENSITY] ?: 0.75f,
                gearShift = p[Keys.HAPTIC_SHIFT] ?: true,
                redline = p[Keys.HAPTIC_REDLINE] ?: true,
                drs = p[Keys.HAPTIC_DRS] ?: true,
                kerbAndSlip = p[Keys.HAPTIC_KERB] ?: true,
            ),
            layout = WheelLayoutConfig(
                swapPaddles = p[Keys.SWAP_PADDLES] ?: false,
                paddleStyle = p[Keys.PADDLE_STYLE]?.let {
                    runCatching { PaddleStyle.valueOf(it) }.getOrNull()
                } ?: PaddleStyle.THUMB_BOTTOM,
                pedalWidthDp = p[Keys.PEDAL_WIDTH] ?: 92f,
                actionPad = readZone(p, Keys.ACTION_OX, Keys.ACTION_OY, Keys.ACTION_SCALE, Keys.ACTION_VIS),
                dpad = readZone(p, Keys.DPAD_OX, Keys.DPAD_OY, Keys.DPAD_SCALE, Keys.DPAD_VIS),
                gearLeft = readZone(p, Keys.GL_OX, Keys.GL_OY, Keys.GL_SCALE, Keys.GL_VIS),
                gearRight = readZone(p, Keys.GR_OX, Keys.GR_OY, Keys.GR_SCALE, Keys.GR_VIS),
            ),
            lastPcIp = p[Keys.LAST_IP] ?: "",
            lastPcPort = p[Keys.LAST_PORT] ?: WireConstants.DEFAULT_CONTROL_PORT,
        )
    }

    suspend fun save(settings: WheelSettings) {
        context.wheelDataStore.edit { p ->
            p[Keys.MAX_LOCK] = settings.steering.maxLockDeg
            p[Keys.DEADZONE] = settings.steering.deadzoneDeg
            p[Keys.LINEARITY] = settings.steering.linearity
            p[Keys.SMOOTHING] = settings.steering.smoothing
            p[Keys.INVERT] = settings.steering.invert
            p[Keys.GYRO_ENABLED] = settings.gyroEnabled

            p[Keys.HAPTIC_ENABLED] = settings.haptics.enabled
            p[Keys.HAPTIC_INTENSITY] = settings.haptics.intensity
            p[Keys.HAPTIC_SHIFT] = settings.haptics.gearShift
            p[Keys.HAPTIC_REDLINE] = settings.haptics.redline
            p[Keys.HAPTIC_DRS] = settings.haptics.drs
            p[Keys.HAPTIC_KERB] = settings.haptics.kerbAndSlip

            p[Keys.SWAP_PADDLES] = settings.layout.swapPaddles
            p[Keys.PADDLE_STYLE] = settings.layout.paddleStyle.name
            p[Keys.PEDAL_WIDTH] = settings.layout.pedalWidthDp

            writeZone(p, settings.layout.actionPad, Keys.ACTION_OX, Keys.ACTION_OY, Keys.ACTION_SCALE, Keys.ACTION_VIS)
            writeZone(p, settings.layout.dpad, Keys.DPAD_OX, Keys.DPAD_OY, Keys.DPAD_SCALE, Keys.DPAD_VIS)
            writeZone(p, settings.layout.gearLeft, Keys.GL_OX, Keys.GL_OY, Keys.GL_SCALE, Keys.GL_VIS)
            writeZone(p, settings.layout.gearRight, Keys.GR_OX, Keys.GR_OY, Keys.GR_SCALE, Keys.GR_VIS)

            p[Keys.LAST_IP] = settings.lastPcIp
            p[Keys.LAST_PORT] = settings.lastPcPort
        }
    }

    private fun readZone(
        p: Preferences,
        kx: Preferences.Key<Float>,
        ky: Preferences.Key<Float>,
        ks: Preferences.Key<Float>,
        kv: Preferences.Key<Boolean>,
    ): ZoneOffset = ZoneOffset(
        offsetX = p[kx] ?: 0f,
        offsetY = p[ky] ?: 0f,
        scale = p[ks] ?: 1f,
        visible = p[kv] ?: true,
    )

    private fun writeZone(
        p: androidx.datastore.preferences.core.MutablePreferences,
        z: ZoneOffset,
        kx: Preferences.Key<Float>,
        ky: Preferences.Key<Float>,
        ks: Preferences.Key<Float>,
        kv: Preferences.Key<Boolean>,
    ) {
        p[kx] = z.offsetX
        p[ky] = z.offsetY
        p[ks] = z.scale
        p[kv] = z.visible
    }
}
