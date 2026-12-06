package com.telemetrywheel.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.telemetrywheel.app.haptics.HapticEngine
import com.telemetrywheel.app.net.PcDiscovery
import com.telemetrywheel.app.net.UdpWheelClient
import com.telemetrywheel.app.sensor.GyroTracker
import com.telemetrywheel.app.state.SettingsRepo
import com.telemetrywheel.app.ui.WheelScreen
import com.telemetrywheel.app.ui.theme.TelemetryWheelTheme

class MainActivity : ComponentActivity() {

    private lateinit var gyroTracker: GyroTracker
    private lateinit var hapticEngine: HapticEngine
    private lateinit var udpClient: UdpWheelClient
    private lateinit var pcDiscovery: PcDiscovery
    private lateinit var settingsRepo: SettingsRepo

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Keep screen awake & enable edge-to-edge immersive fullscreen cockpit
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        enterImmersiveMode()

        gyroTracker = GyroTracker(this)
        hapticEngine = HapticEngine(this)
        udpClient = UdpWheelClient(onTelemetryFrame = { frame -> hapticEngine.onTelemetry(frame) })
        pcDiscovery = PcDiscovery()
        settingsRepo = SettingsRepo(this)

        setContent {
            TelemetryWheelTheme {
                WheelScreen(
                    gyroTracker = gyroTracker,
                    udpClient = udpClient,
                    pcDiscovery = pcDiscovery,
                    hapticEngine = hapticEngine,
                    settingsRepo = settingsRepo,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        enterImmersiveMode()
        gyroTracker.start()
        pcDiscovery.start(lifecycleScope)
    }

    override fun onPause() {
        super.onPause()
        gyroTracker.stop()
        pcDiscovery.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        udpClient.disconnect()
    }

    private fun enterImmersiveMode() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
