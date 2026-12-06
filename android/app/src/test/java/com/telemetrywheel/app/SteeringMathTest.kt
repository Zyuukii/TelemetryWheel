package com.telemetrywheel.app

import com.telemetrywheel.app.sensor.Quaternion
import com.telemetrywheel.app.sensor.SteeringConfig
import com.telemetrywheel.app.sensor.SteeringFilter
import com.telemetrywheel.app.sensor.computeWheelTwistDeg
import com.telemetrywheel.app.sensor.normalizeSteeringAngle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SteeringMathTest {

    @Test
    fun clockwiseRotationSteersRightAndCounterClockwiseSteersLeft() {
        val cal = Quaternion.IDENTITY
        // Clockwise around screen normal (+Z) is negative Z angle
        val cw45 = Quaternion.fromAxisAngle(0f, 0f, 1f, -45f)
        val ccw60 = Quaternion.fromAxisAngle(0f, 0f, 1f, 60f)

        assertEquals(45f, computeWheelTwistDeg(cal, cw45), 0.1f)
        assertEquals(-60f, computeWheelTwistDeg(cal, ccw60), 0.1f)
    }

    @Test
    fun holdingPhoneAtTiltedPitchStillMeasuresPureWheelTwist() {
        // User holds phone tilted 55° toward their face (pitch around X)
        val baseGrip = Quaternion.fromAxisAngle(1f, 0f, 0f, 55f)
        // User twists phone 70° clockwise around its local screen-normal axis
        val twistedRight = baseGrip * Quaternion.fromAxisAngle(0f, 0f, 1f, -70f)
        assertEquals(70f, computeWheelTwistDeg(baseGrip, twistedRight), 0.2f)

        // Slight accidental pitch wobble while steering doesn't cause large error
        val pitchWobble = baseGrip *
            Quaternion.fromAxisAngle(0f, 0f, 1f, -30f) *
            Quaternion.fromAxisAngle(1f, 0f, 0f, 8f)
        assertEquals(30f, computeWheelTwistDeg(baseGrip, pitchWobble), 1.5f)
    }

    @Test
    fun deadzoneLinearityAndInvertWorkAsSpecified() {
        val cfg = SteeringConfig(
            maxLockDeg = 100f,
            deadzoneDeg = 10f,
            linearity = 1.0f,
            invert = false,
        )
        assertEquals(0f, normalizeSteeringAngle(5f, cfg), 1e-4f)
        assertEquals(0f, normalizeSteeringAngle(-10f, cfg), 1e-4f)
        assertEquals(0.5f, normalizeSteeringAngle(55f, cfg), 1e-4f)
        assertEquals(1.0f, normalizeSteeringAngle(150f, cfg), 1e-4f)

        val curved = cfg.copy(linearity = 2.0f)
        assertEquals(0.25f, normalizeSteeringAngle(55f, curved), 1e-4f)

        val inverted = cfg.copy(invert = true)
        assertEquals(-0.5f, normalizeSteeringAngle(55f, inverted), 1e-4f)
    }

    @Test
    fun steeringFilterUnwrapsContinuouslyAcross180DegreeBoundary() {
        val filter = SteeringFilter()
        val cfg = SteeringConfig(maxLockDeg = 200f, deadzoneDeg = 0f, linearity = 1f, smoothing = 0f)
        val cal = Quaternion.IDENTITY
        filter.calibrate(cal)

        // Step smoothly clockwise past +180° up to +200° (no snap to -160°)
        var lastSteer = 0f
        for (deg in listOf(45f, 90f, 140f, 175f, 190f, 200f)) {
            val q = Quaternion.fromAxisAngle(0f, 0f, 1f, -deg)
            val sample = filter.update(q, cfg)
            assertEquals(deg, sample.calibratedDeg, 0.5f)
            assertTrue(sample.normalizedSteer >= lastSteer)
            lastSteer = sample.normalizedSteer
        }
        assertEquals(1.0f, lastSteer, 0.01f)
    }
}
