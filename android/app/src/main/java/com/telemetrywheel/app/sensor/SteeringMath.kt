package com.telemetrywheel.app.sensor

/*
 * AI-developed quaternion steering module (TelemetryWheel).
 *
 * Uses Android's hardware TYPE_GAME_ROTATION_VECTOR quaternion with swing-twist
 * decomposition around the screen-normal Z axis so steering responds purely to
 * wheel rotation regardless of how steeply the phone is tilted toward the driver.
 */

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sqrt

data class Quaternion(
    val x: Float,
    val y: Float,
    val z: Float,
    val w: Float,
) {
    fun normalized(): Quaternion {
        val len = sqrt(x * x + y * y + z * z + w * w)
        if (len < 1e-6f) return IDENTITY
        return Quaternion(x / len, y / len, z / len, w / len)
    }

    fun conjugate(): Quaternion = Quaternion(-x, -y, -z, w)

    operator fun times(o: Quaternion): Quaternion = Quaternion(
        x = w * o.x + x * o.w + y * o.z - z * o.y,
        y = w * o.y - x * o.z + y * o.w + z * o.x,
        z = w * o.z + x * o.y - y * o.x + z * o.w,
        w = w * o.w - x * o.x - y * o.y - z * o.z,
    )

    companion object {
        val IDENTITY = Quaternion(0f, 0f, 0f, 1f)

        /** Build a unit quaternion from Android Rotation Vector values (3 or 4 floats). */
        fun fromRotationVector(values: FloatArray): Quaternion {
            val x = values.getOrElse(0) { 0f }
            val y = values.getOrElse(1) { 0f }
            val z = values.getOrElse(2) { 0f }
            val w = if (values.size >= 4 && values[3].isFinite()) {
                values[3]
            } else {
                val sq = 1f - (x * x + y * y + z * z)
                if (sq > 0f) sqrt(sq) else 0f
            }
            return Quaternion(x, y, z, w).normalized()
        }

        /** Pure axis-angle helper useful for unit tests (angle in degrees). */
        fun fromAxisAngle(ax: Float, ay: Float, az: Float, angleDeg: Float): Quaternion {
            val halfRad = Math.toRadians(angleDeg.toDouble()) * 0.5
            val s = kotlin.math.sin(halfRad).toFloat()
            val c = kotlin.math.cos(halfRad).toFloat()
            val norm = sqrt(ax * ax + ay * ay + az * az).coerceAtLeast(1e-6f)
            return Quaternion(ax / norm * s, ay / norm * s, az / norm * s, c).normalized()
        }
    }
}

data class SteeringConfig(
    val maxLockDeg: Float = 135f,
    val deadzoneDeg: Float = 2f,
    val linearity: Float = 1.2f,
    val smoothing: Float = 0.20f,
    val invert: Boolean = false,
)

/**
 * Extracts pure wheel-twist angle (in degrees, [-180..+180]) around the phone's screen-normal
 * Z-axis from calibrated grip `cal` to `current`.
 *
 * Sign convention: turning the phone clockwise (steering RIGHT) produces a positive angle (+deg).
 * Because this uses quaternion swing-twist decomposition, tilting the phone toward/away from
 * your face (pitch) does not corrupt steering angle and Euler gimbal lock cannot occur.
 */
fun computeWheelTwistDeg(cal: Quaternion, current: Quaternion): Float {
    val rel = cal.normalized().conjugate() * current.normalized()
    val twistNorm = hypot(rel.z.toDouble(), rel.w.toDouble())
    if (twistNorm < 1e-6) return 0f

    // Normalize sign of w to take shortest path into [-180, +180]
    var tz = rel.z
    var tw = rel.w
    if (tw < 0f) {
        tz = -tz
        tw = -tw
    }
    val ccwRad = 2.0 * atan2(tz.toDouble(), tw.toDouble())
    // Clockwise = negative Z rotation -> negate so clockwise = +deg (steer right)
    val cwDeg = -Math.toDegrees(ccwRad).toFloat()
    return wrapTo180(cwDeg)
}

fun wrapTo180(deg: Float): Float {
    var d = deg % 360f
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    return d
}

fun normalizeSteeringAngle(rawDeltaDeg: Float, cfg: SteeringConfig): Float {
    if (!rawDeltaDeg.isFinite()) return 0f
    val signed = if (cfg.invert) -rawDeltaDeg else rawDeltaDeg
    val absDeg = abs(signed)
    if (absDeg <= cfg.deadzoneDeg) return 0f

    val usable = (cfg.maxLockDeg - cfg.deadzoneDeg).coerceAtLeast(1f)
    val linear = ((absDeg - cfg.deadzoneDeg) / usable).coerceIn(0f, 1f)
    val curved = linear.toDouble().pow(cfg.linearity.coerceIn(0.5f, 3.0f).toDouble()).toFloat()
    return sign(signed) * curved
}

/**
 * Stateful quaternion steering filter with continuous unwrapping (no ±180° jump glitches)
 * and exponential moving average noise smoothing.
 */
class SteeringFilter {
    private var calQuat: Quaternion? = null
    private var lastWrappedDeg: Float? = null
    private var unwrappedDeg: Float = 0f
    private var smoothedDeg: Float = 0f

    val isCalibrated: Boolean
        get() = calQuat != null

    fun calibrate(currentQuat: Quaternion) {
        calQuat = currentQuat.normalized()
        lastWrappedDeg = 0f
        unwrappedDeg = 0f
        smoothedDeg = 0f
    }

    fun resetCalibration() {
        calQuat = null
        lastWrappedDeg = null
        unwrappedDeg = 0f
        smoothedDeg = 0f
    }

    fun update(currentQuat: Quaternion, cfg: SteeringConfig): SteeringSample {
        val norm = currentQuat.normalized()
        val cal = calQuat ?: run {
            calQuat = norm
            lastWrappedDeg = 0f
            unwrappedDeg = 0f
            smoothedDeg = 0f
            norm
        }

        val wrapped = computeWheelTwistDeg(cal, norm)
        val prev = lastWrappedDeg
        if (prev == null) {
            unwrappedDeg = wrapped
        } else {
            val delta = wrapTo180(wrapped - prev)
            unwrappedDeg = (unwrappedDeg + delta).coerceIn(-360f, 360f)
        }
        lastWrappedDeg = wrapped

        val alpha = (1f - cfg.smoothing.coerceIn(0f, 0.85f))
        smoothedDeg += alpha * (unwrappedDeg - smoothedDeg)
        val steer = normalizeSteeringAngle(smoothedDeg, cfg)
        return SteeringSample(
            rawTwistDeg = wrapped,
            calibratedDeg = smoothedDeg,
            normalizedSteer = steer,
        )
    }
}

data class SteeringSample(
    val rawTwistDeg: Float = 0f,
    val calibratedDeg: Float = 0f,
    val normalizedSteer: Float = 0f,
)
