package com.telemetrywheel.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telemetrywheel.app.ui.theme.HudColors
import kotlin.math.roundToInt

/**
 * Multi-touch isolated vertical analog pedal slider (0.0 .. 1.0).
 * Tracks its own dedicated PointerId so Brake, Throttle, Paddles, and Action buttons
 * can all be held/tapped simultaneously without dropping touches.
 */
@Composable
fun PedalSlider(
    label: String,
    value: Float,
    accentColor: Color,
    widthDp: Dp = 88.dp,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestCallback by rememberUpdatedState(onValueChange)
    val clamped = value.coerceIn(0f, 1f)
    val shape = RoundedCornerShape(18.dp)

    Box(
        modifier = modifier
            .width(widthDp)
            .fillMaxHeight()
            .clip(shape)
            .background(HudColors.PanelDark)
            .border(
                width = if (clamped > 0.02f) 1.5.dp else 1.dp,
                color = if (clamped > 0.02f) accentColor else HudColors.BorderSubtle,
                shape = shape,
            )
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var activeId: PointerId? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        val heightPx = size.height.toFloat().coerceAtLeast(1f)
                        val pad = heightPx * 0.08f
                        val usable = (heightPx - pad * 2f).coerceAtLeast(1f)

                        if (activeId == null) {
                            val down = event.changes.firstOrNull { it.pressed }
                            if (down != null) {
                                activeId = down.id
                                val norm = (1f - ((down.position.y - pad) / usable)).coerceIn(0f, 1f)
                                latestCallback(norm)
                                down.consume()
                            }
                        } else {
                            val tracked = event.changes.firstOrNull { it.id == activeId }
                            if (tracked == null || !tracked.pressed) {
                                activeId = null
                                latestCallback(0f)
                            } else {
                                val norm = (1f - ((tracked.position.y - pad) / usable)).coerceIn(0f, 1f)
                                latestCallback(norm)
                                tracked.consume()
                            }
                        }
                    }
                }
            },
    ) {
        // Glowing analog fill gradient rising from the bottom
        Canvas(modifier = Modifier.fillMaxSize().padding(5.dp)) {
            if (clamped > 0.005f) {
                val fillH = size.height * clamped
                val topY = size.height - fillH
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.92f),
                            accentColor.copy(alpha = 0.45f),
                            accentColor.copy(alpha = 0.18f),
                        ),
                        startY = topY,
                        endY = size.height,
                    ),
                    topLeft = Offset(0f, topY),
                    size = Size(size.width, fillH),
                    cornerRadius = CornerRadius(24f, 24f),
                )
            }
        }

        // Top italic label (BRAKE / THROTTLE)
        Text(
            text = label,
            color = HudColors.TextPrimary.copy(alpha = 0.85f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontStyle = FontStyle.Italic,
            letterSpacing = 1.2.sp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp),
        )

        // Bottom crisp numeric readout (0..100)
        Text(
            text = "${(clamped * 100f).roundToInt()}",
            color = HudColors.TextPrimary,
            fontSize = 22.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.ExtraBold,
            fontStyle = FontStyle.Italic,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp),
        )
    }
}
