package com.telemetrywheel.app.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Hardware quaternion gyroscope tracker using Android TYPE_GAME_ROTATION_VECTOR (100–200 Hz)
 * with automatic fallback to TYPE_ROTATION_VECTOR if absent.
 */
class GyroTracker(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    private val filter = SteeringFilter()

    @Volatile
    private var latestQuat: Quaternion = Quaternion.IDENTITY

    @Volatile
    var config: SteeringConfig = SteeringConfig()

    @Volatile
    var latestSample: SteeringSample = SteeringSample()
        private set

    private val _sampleFlow = MutableStateFlow(SteeringSample())
    val sampleFlow: StateFlow<SteeringSample> = _sampleFlow.asStateFlow()

    val hasHardwareSensor: Boolean
        get() = rotationSensor != null

    fun start() {
        val sensor = rotationSensor ?: return
        sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    fun calibrate() {
        filter.calibrate(latestQuat)
        val zeroed = SteeringSample(rawTwistDeg = 0f, calibratedDeg = 0f, normalizedSteer = 0f)
        latestSample = zeroed
        _sampleFlow.value = zeroed
    }

    override fun onSensorChanged(event: SensorEvent) {
        val q = Quaternion.fromRotationVector(event.values)
        latestQuat = q
        val sample = filter.update(q, config)
        latestSample = sample
        _sampleFlow.value = sample
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
