package com.telemetrywheel.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telemetrywheel.app.state.WheelLayoutConfig
import com.telemetrywheel.app.state.ZoneOffset
import com.telemetrywheel.app.ui.theme.HudColors
import kotlin.math.roundToInt

/**
 * Wraps a cockpit control zone so in EDIT mode it can be dragged freely, selected,
 * scaled, or hidden, while remaining completely transparent to multi-touch while driving.
 */
@Composable
fun EditableZone(
    zoneName: String,
    zone: ZoneOffset,
    editMode: Boolean,
    selected: Boolean,
    onSelect: () -> Unit,
    onDragDelta: (dx: Float, dy: Float) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!zone.visible && !editMode) return

    val baseMod = modifier
        .offset { IntOffset(zone.offsetX.roundToInt(), zone.offsetY.roundToInt()) }
        .scale(zone.scale.coerceIn(0.75f, 1.3f))
        .alpha(if (zone.visible) 1f else 0.35f)

    if (!editMode) {
        Box(modifier = baseMod) { content() }
        return
    }

    Box(
        modifier = baseMod
            .clip(RoundedCornerShape(10.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) HudColors.Cyan else HudColors.Amber,
                shape = RoundedCornerShape(10.dp),
            )
            .pointerInput(zoneName) {
                detectDragGestures(
                    onDragStart = { onSelect() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDragDelta(dragAmount.x, dragAmount.y)
                    },
                )
            },
    ) {
        content()
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .background(if (selected) HudColors.Cyan else HudColors.Amber)
                .padding(horizontal = 5.dp, vertical = 1.dp),
        ) {
            Text(
                text = zoneName,
                color = HudColors.BgDeep,
                fontSize = 8.sp,
                fontWeight = FontWeight.Black,
            )
        }
    }
}

/** Floating compact toolbar shown at the top of the cockpit while EDIT mode is active. */
@Composable
fun LayoutEditorToolbar(
    selectedZoneLabel: String,
    selectedZone: ZoneOffset,
    onScaleDelta: (Float) -> Unit,
    onToggleVisible: () -> Unit,
    onResetAll: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(HudColors.PanelElevated)
            .border(1.dp, HudColors.Cyan, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "EDIT: $selectedZoneLabel (${(selectedZone.scale * 100).roundToInt()}%)",
            color = HudColors.Cyan,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
        EditorPill("−") { onScaleDelta(-0.08f) }
        EditorPill("+") { onScaleDelta(0.08f) }
        EditorPill(if (selectedZone.visible) "HIDE" else "SHOW") { onToggleVisible() }
        Spacer(Modifier.width(4.dp))
        EditorPill("RESET ALL") { onResetAll() }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(HudColors.Cyan)
                .clickable(onClick = onDone)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text("SAVE", color = HudColors.BgDeep, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun EditorPill(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(HudColors.PanelDark)
            .border(1.dp, HudColors.BorderSubtle, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(label, color = HudColors.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

fun updateLayoutZone(
    layout: WheelLayoutConfig,
    zoneId: String,
    transform: (ZoneOffset) -> ZoneOffset,
): WheelLayoutConfig = when (zoneId) {
    "ACTIONS" -> layout.copy(actionPad = transform(layout.actionPad))
    "DPAD" -> layout.copy(dpad = transform(layout.dpad))
    "LEFT GEAR" -> layout.copy(gearLeft = transform(layout.gearLeft))
    "RIGHT GEAR" -> layout.copy(gearRight = transform(layout.gearRight))
    else -> layout
}

fun readLayoutZone(layout: WheelLayoutConfig, zoneId: String): ZoneOffset = when (zoneId) {
    "ACTIONS" -> layout.actionPad
    "DPAD" -> layout.dpad
    "LEFT GEAR" -> layout.gearLeft
    "RIGHT GEAR" -> layout.gearRight
    else -> layout.actionPad
}
