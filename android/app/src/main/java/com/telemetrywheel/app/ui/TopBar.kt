package com.telemetrywheel.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telemetrywheel.app.ui.theme.HudColors
import kotlin.math.roundToInt

/**
 * Slim functional-only top bar (zero wasted vertical space, no decorative brand banner).
 */
@Composable
fun TopBar(
    connected: Boolean,
    offlinePreview: Boolean,
    rttMs: Int,
    gyroEnabled: Boolean,
    steeringDeg: Float,
    pausePressed: Boolean,
    onToggleGyro: () -> Unit,
    onPauseChanged: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenConnect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Left: Signal bars + Live RTT latency
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenConnect)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            SignalBars(connected = connected, rttMs = rttMs)
            Spacer(Modifier.width(7.dp))
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            connected -> HudColors.Green
                            offlinePreview -> HudColors.Amber
                            else -> HudColors.Red
                        }
                    )
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = when {
                    connected -> "Connected  ${rttMs}ms"
                    offlinePreview -> "Offline Preview"
                    else -> "Disconnected"
                },
                color = if (connected) HudColors.TextPrimary else HudColors.TextSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
            )
        }

        // Right: GYRO toggle + live angle + PAUSE + Settings + Connection
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val gyroBg = if (gyroEnabled) HudColors.GreenDark else HudColors.PanelElevated
            val gyroBorder = if (gyroEnabled) HudColors.Green else HudColors.BorderSubtle
            val gyroText = if (gyroEnabled) HudColors.Green else HudColors.TextSecondary

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(gyroBg)
                    .border(1.dp, gyroBorder, RoundedCornerShape(14.dp))
                    .clickable(onClick = onToggleGyro)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = if (gyroEnabled) "GYRO ON" else "GYRO OFF",
                    color = gyroText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                )
            }

            val roundedDeg = steeringDeg.roundToInt()
            val sign = if (roundedDeg >= 0) "+" else ""
            Text(
                text = "$sign${roundedDeg}°",
                color = HudColors.TextPrimary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(38.dp),
            )

            // PAUSE hold/tap button (multi-touch isolated)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (pausePressed) HudColors.CyanDim else HudColors.PanelElevated)
                    .border(
                        1.dp,
                        if (pausePressed) HudColors.Cyan else HudColors.BorderSubtle,
                        RoundedCornerShape(14.dp),
                    )
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val anyDown = event.changes.any { it.pressed }
                                onPauseChanged(anyDown)
                            }
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Pause,
                    contentDescription = "Pause",
                    tint = HudColors.TextPrimary,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = "PAUSE",
                    color = HudColors.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                )
            }

            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "Settings",
                tint = HudColors.TextSecondary,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenSettings)
                    .padding(2.dp),
            )

            Icon(
                imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                contentDescription = "Connection",
                tint = HudColors.TextSecondary,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenConnect)
                    .padding(2.dp),
            )
        }
    }
}

@Composable
private fun SignalBars(connected: Boolean, rttMs: Int) {
    val activeBars = when {
        !connected -> 0
        rttMs <= 8 -> 4
        rttMs <= 18 -> 3
        rttMs <= 35 -> 2
        else -> 1
    }
    Canvas(modifier = Modifier.size(width = 18.dp, height = 14.dp)) {
        val barWidth = size.width / 6.5f
        val gap = barWidth * 0.7f
        for (i in 0 until 4) {
            val h = size.height * (0.32f + i * 0.22f)
            val x = i * (barWidth + gap)
            val y = size.height - h
            val color = if (i < activeBars) HudColors.Cyan else HudColors.BorderSubtle
            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(2f, 2f),
            )
        }
    }
}
