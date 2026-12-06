package com.telemetrywheel.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telemetrywheel.app.state.DiagnosticsSnapshot
import com.telemetrywheel.app.ui.theme.HudColors

@Composable
fun DiagnosticsSheet(
    diag: DiagnosticsSnapshot,
    hasGyroSensor: Boolean,
    onClose: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HudColors.BgDeep.copy(alpha = 0.90f))
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(16.dp))
                .background(HudColors.PanelElevated)
                .border(1.dp, HudColors.BorderSubtle, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "LIVE DIAGNOSTICS",
                    color = HudColors.Cyan,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.4.sp,
                )
                Button(
                    onClick = onClose,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HudColors.Cyan,
                        contentColor = HudColors.BgDeep,
                    ),
                ) {
                    Text("CLOSE", fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Left: Network & RTT Sparkline
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(HudColors.PanelDark)
                        .border(1.dp, HudColors.BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("UDP TRANSPORT & RTT", color = HudColors.Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    DiagRow("Endpoint", diag.endpoint.ifBlank { "Not connected" })
                    DiagRow("Status", if (diag.connected) "CONNECTED" else "DISCONNECTED")
                    DiagRow("Ping (RTT)", "${diag.rttMs} ms")
                    DiagRow("Control TX / Tel RX", "${diag.txHz} Hz  /  ${diag.rxHz} Hz")
                    DiagRow(
                        "Last Telemetry",
                        if (diag.telemetryAgeMs >= 0L) "${diag.telemetryAgeMs} ms ago" else "Never",
                    )

                    Spacer(Modifier.height(4.dp))
                    Text("RTT SPARKLINE (0–50 ms)", color = HudColors.TextMuted, fontSize = 9.sp)
                    RttSparkline(
                        samples = diag.rttHistory,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                }

                // Right: Gyro, Axes, Bitmask & Haptics
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(HudColors.PanelDark)
                        .border(1.dp, HudColors.BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("SENSORS, AXES & HAPTICS", color = HudColors.Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    DiagRow("Hardware Gyro", if (hasGyroSensor) "GAME_ROTATION_VECTOR" else "UNAVAILABLE")
                    DiagRow("Raw Twist Angle", "%+.2f°".format(diag.rawAngleDeg))
                    DiagRow("Calibrated Angle", "%+.2f°".format(diag.calibratedAngleDeg))
                    DiagRow("Steer Output", "%+.3f".format(diag.steerOut))
                    DiagRow("Throttle / Brake", "%.2f  /  %.2f".format(diag.throttleOut, diag.brakeOut))
                    DiagRow("Buttons Bitmask", "0x%04X".format(diag.buttonsMask))
                    DiagRow("Haptic Flags", "0x%02X  (rumble ${diag.rumbleIntensity})".format(diag.hapticFlags))
                }
            }
        }
    }
}

@Composable
private fun DiagRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = label, color = HudColors.TextSecondary, fontSize = 11.sp)
        Text(
            text = value,
            color = HudColors.TextPrimary,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun RttSparkline(samples: List<Int>, modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(HudColors.BgDeep)
            .padding(6.dp)
    ) {
        // Horizontal 10ms / 25ms reference lines
        val y10 = size.height * (1f - 10f / 50f)
        val y25 = size.height * (1f - 25f / 50f)
        drawLine(HudColors.BorderSubtle, Offset(0f, y10), Offset(size.width, y10), strokeWidth = 1f)
        drawLine(HudColors.BorderSubtle, Offset(0f, y25), Offset(size.width, y25), strokeWidth = 1f)

        if (samples.size < 2) return@Canvas
        val path = Path()
        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
        samples.forEachIndexed { idx, rtt ->
            val x = idx * stepX
            val norm = (rtt.coerceIn(0, 50) / 50f)
            val y = size.height * (1f - norm)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path = path, color = HudColors.Cyan, style = Stroke(width = 3f))
    }
}
