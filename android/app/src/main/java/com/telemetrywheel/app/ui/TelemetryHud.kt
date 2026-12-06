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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telemetrywheel.app.protocol.DrsState
import com.telemetrywheel.app.protocol.TelemetryFrame
import com.telemetrywheel.app.protocol.formatLapTime
import com.telemetrywheel.app.ui.theme.HudColors

/**
 * Center F1 steering wheel telemetry screen:
 * - 15-segment RPM shift LED strip + DRS status badge
 * - Giant center Gear + Speed (km/h)
 * - Left column: LAP, CURRENT, LAST, FUEL
 * - Right column: POS, ERS 6-segment battery bar
 * - Bottom: Live Steering Axis Bar (acts as touch-steer fallback when GYRO OFF)
 */
@Composable
fun TelemetryHud(
    telemetry: TelemetryFrame,
    steerAxis: Float,
    touchSteerEnabled: Boolean,
    onTouchSteerChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = modifier
            .clip(shape)
            .background(HudColors.PanelDark)
            .border(1.dp, HudColors.BorderSubtle, shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Row 1: 15-LED RPM Shift Strip + DRS Indicator
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (telemetry.rpm > 0) "${telemetry.rpm}" else "RPM",
                color = HudColors.TextMuted,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.width(34.dp),
            )
            RpmLedStrip(
                revPct = telemetry.revPct,
                revBits = telemetry.revBits,
                modifier = Modifier
                    .weight(1f)
                    .height(11.dp)
                    .padding(horizontal = 6.dp),
            )
            DrsBadge(state = telemetry.drsState)
        }

        // Row 2: Left Data | Giant Center Gear + Speed | Right Data
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left telemetry stack
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                HudMetric(
                    label = "LAP",
                    value = if (telemetry.totalLaps > 0) "${telemetry.lap}/${telemetry.totalLaps}" else "${telemetry.lap}/—",
                    valueSize = 14,
                )
                HudMetric(
                    label = "CURRENT",
                    value = formatLapTime(telemetry.curLapMs),
                    valueSize = 13,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HudMetric(
                        label = "LAST",
                        value = formatLapTime(telemetry.lastLapMs),
                        valueSize = 10,
                    )
                    HudMetric(
                        label = "FUEL",
                        value = if (telemetry.fuelLaps > 0.05f) "%.1fL".format(telemetry.fuelLaps) else "—",
                        valueSize = 10,
                    )
                }
            }

            // Center Gear + Speed
            Column(
                modifier = Modifier.weight(1.1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val gearText = when {
                    telemetry.gear < 0 -> "R"
                    telemetry.gear == 0 -> "N"
                    else -> telemetry.gear.toString()
                }
                Text(
                    text = gearText,
                    color = HudColors.TextPrimary,
                    fontSize = 64.sp,
                    fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic,
                    lineHeight = 64.sp,
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = telemetry.speedKph.toString(),
                        color = HudColors.TextPrimary,
                        fontSize = 24.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        fontStyle = FontStyle.Italic,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "KM/H",
                        color = HudColors.TextMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }

            // Right telemetry stack (POS + ERS)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "POS",
                        color = HudColors.TextMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (telemetry.pos > 0) "P${telemetry.pos}" else "P—",
                        color = HudColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontStyle = FontStyle.Italic,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "ERS ${telemetry.ersPct}%",
                        color = HudColors.TextMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(3.dp))
                    ErsBar(ersPct = telemetry.ersPct)
                }
            }
        }

        // Row 3: Live Steering Axis Bar (also interactive touch-steer when GYRO OFF)
        SteeringAxisBar(
            steer = steerAxis,
            interactive = touchSteerEnabled,
            onTouchSteerChange = onTouchSteerChange,
            modifier = Modifier
                .fillMaxWidth()
                .height(if (touchSteerEnabled) 24.dp else 14.dp),
        )
    }
}

@Composable
private fun HudMetric(label: String, value: String, valueSize: Int) {
    Column {
        Text(
            text = label,
            color = HudColors.TextMuted,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
        )
        Text(
            text = value,
            color = HudColors.TextPrimary,
            fontSize = valueSize.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontStyle = FontStyle.Italic,
        )
    }
}

@Composable
private fun DrsBadge(state: DrsState) {
    val bg = when (state) {
        DrsState.ACTIVE -> HudColors.Green
        DrsState.AVAILABLE -> HudColors.GreenDark
        DrsState.OFF -> HudColors.PanelElevated
    }
    val fg = when (state) {
        DrsState.ACTIVE -> HudColors.BgDeep
        DrsState.AVAILABLE -> HudColors.Green
        DrsState.OFF -> HudColors.TextMuted
    }
    val border = when (state) {
        DrsState.ACTIVE, DrsState.AVAILABLE -> HudColors.Green
        DrsState.OFF -> HudColors.BorderSubtle
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = "DRS",
            color = fg,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}

@Composable
private fun RpmLedStrip(
    revPct: Int,
    revBits: Int,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val count = 15
        val gap = 3.dp.toPx()
        val ledW = (size.width - gap * (count - 1)) / count
        val useBits = revBits > 0
        val litFromPct = ((revPct.coerceIn(0, 100) / 100f) * count).toInt()

        for (i in 0 until count) {
            val isLit = if (useBits) ((revBits ushr i) and 1) != 0 else i < litFromPct
            val color = when {
                !isLit -> HudColors.BorderSubtle.copy(alpha = 0.55f)
                i < 5 -> HudColors.Cyan
                i < 10 -> HudColors.Green
                i < 13 -> HudColors.Red
                else -> HudColors.Purple
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (ledW + gap), 0f),
                size = Size(ledW, size.height),
                cornerRadius = CornerRadius(3f, 3f),
            )
        }
    }
}

@Composable
private fun ErsBar(ersPct: Int) {
    val segments = 6
    val lit = ((ersPct.coerceIn(0, 100) / 100f) * segments).toInt()
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (i in 0 until segments) {
            Box(
                modifier = Modifier
                    .width(12.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (i < lit) HudColors.Cyan else HudColors.BorderSubtle.copy(alpha = 0.5f))
            )
        }
    }
}

@Composable
private fun SteeringAxisBar(
    steer: Float,
    interactive: Boolean,
    onTouchSteerChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestCb by rememberUpdatedState(onTouchSteerChange)
    val clamped = steer.coerceIn(-1f, 1f)

    Box(
        modifier = modifier.pointerInput(interactive) {
            if (!interactive) return@pointerInput
            awaitPointerEventScope {
                var activeId: PointerId? = null
                while (true) {
                    val event = awaitPointerEvent()
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    if (activeId == null) {
                        val down = event.changes.firstOrNull { it.pressed }
                        if (down != null) {
                            activeId = down.id
                            val norm = ((down.position.x / w) * 2f - 1f).coerceIn(-1f, 1f)
                            latestCb(norm)
                            down.consume()
                        }
                    } else {
                        val tracked = event.changes.firstOrNull { it.id == activeId }
                        if (tracked == null || !tracked.pressed) {
                            activeId = null
                            latestCb(0f)
                        } else {
                            val norm = ((tracked.position.x / w) * 2f - 1f).coerceIn(-1f, 1f)
                            latestCb(norm)
                            tracked.consume()
                        }
                    }
                }
            }
        }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val midY = size.height / 2f
            val trackH = if (interactive) 6.dp.toPx() else 4.dp.toPx()
            drawRoundRect(
                color = HudColors.BorderSubtle,
                topLeft = Offset(0f, midY - trackH / 2f),
                size = Size(size.width, trackH),
                cornerRadius = CornerRadius(trackH, trackH),
            )
            // Center tick mark
            val centerX = size.width / 2f
            drawLine(
                color = HudColors.TextMuted,
                start = Offset(centerX, 1f),
                end = Offset(centerX, size.height - 1f),
                strokeWidth = 2f,
            )
            // Active steering fill from center
            val thumbX = centerX + clamped * (size.width / 2f - 8.dp.toPx())
            val fillLeft = minOf(centerX, thumbX)
            val fillW = kotlin.math.abs(thumbX - centerX)
            if (fillW > 1f) {
                drawRoundRect(
                    color = HudColors.Cyan.copy(alpha = 0.65f),
                    topLeft = Offset(fillLeft, midY - trackH / 2f),
                    size = Size(fillW, trackH),
                    cornerRadius = CornerRadius(trackH, trackH),
                )
            }
            // Glowing steering pill thumb
            val thumbW = if (interactive) 20.dp.toPx() else 14.dp.toPx()
            val thumbH = if (interactive) 12.dp.toPx() else 8.dp.toPx()
            drawRoundRect(
                color = HudColors.Cyan,
                topLeft = Offset(thumbX - thumbW / 2f, midY - thumbH / 2f),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbH, thumbH),
            )
        }
    }
}
