package com.telemetrywheel.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.HeadsetMic
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telemetrywheel.app.protocol.WheelButton
import com.telemetrywheel.app.ui.theme.HudColors

/**
 * Isolated multi-touch tactile button (press/release tracks its own PointerId).
 */
@Composable
fun TactileButton(
    label: String,
    pressed: Boolean,
    icon: ImageVector? = null,
    subLabel: String? = null,
    onPressedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestCb by rememberUpdatedState(onPressedChange)
    val shape = RoundedCornerShape(10.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(if (pressed) HudColors.CyanDim else HudColors.PanelDark)
            .border(
                width = if (pressed) 1.5.dp else 1.dp,
                color = if (pressed) HudColors.Cyan else HudColors.BorderSubtle,
                shape = shape,
            )
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var activeId: PointerId? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        if (activeId == null) {
                            val down = event.changes.firstOrNull { it.pressed }
                            if (down != null) {
                                activeId = down.id
                                latestCb(true)
                                down.consume()
                            }
                        } else {
                            val tracked = event.changes.firstOrNull { it.id == activeId }
                            if (tracked == null || !tracked.pressed) {
                                activeId = null
                                latestCb(false)
                            } else {
                                tracked.consume()
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(2.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (pressed) HudColors.Cyan else HudColors.TextPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (label.isNotEmpty()) {
                Text(
                    text = label,
                    color = if (pressed) HudColors.Cyan else HudColors.TextPrimary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = FontStyle.Italic,
                    maxLines = 1,
                )
            }
            if (subLabel != null) {
                Text(
                    text = subLabel,
                    color = HudColors.TextSecondary,
                    fontSize = 7.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Left 2x4 motorsport button grid matching the reference HUD. */
@Composable
fun ActionPadGrid(
    buttonsMask: Int,
    onButtonChange: (bit: Int, pressed: Boolean) -> Unit,
    onCalibrateClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val btnW = 50.dp
    val btnH = 42.dp

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TactileButton(
                label = "CAL",
                icon = Icons.Default.MyLocation,
                pressed = false,
                onPressedChange = { if (it) onCalibrateClick() },
                modifier = Modifier.size(btnW, btnH),
            )
            TactileButton(
                label = "MFD",
                icon = Icons.Default.Dashboard,
                pressed = (buttonsMask and WheelButton.MFD) != 0,
                onPressedChange = { onButtonChange(WheelButton.MFD, it) },
                modifier = Modifier.size(btnW, btnH),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TactileButton(
                label = "DRS",
                icon = Icons.Default.Speed,
                pressed = (buttonsMask and WheelButton.DRS) != 0,
                onPressedChange = { onButtonChange(WheelButton.DRS, it) },
                modifier = Modifier.size(btnW, btnH),
            )
            TactileButton(
                label = "ERS",
                icon = Icons.Default.Bolt,
                pressed = (buttonsMask and WheelButton.ERS) != 0,
                onPressedChange = { onButtonChange(WheelButton.ERS, it) },
                modifier = Modifier.size(btnW, btnH),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TactileButton(
                label = "PIT",
                icon = Icons.Default.LocalGasStation,
                pressed = (buttonsMask and WheelButton.PIT) != 0,
                onPressedChange = { onButtonChange(WheelButton.PIT, it) },
                modifier = Modifier.size(btnW, btnH),
            )
            TactileButton(
                label = "RADIO",
                icon = Icons.Default.HeadsetMic,
                pressed = (buttonsMask and WheelButton.RADIO) != 0,
                onPressedChange = { onButtonChange(WheelButton.RADIO, it) },
                modifier = Modifier.size(btnW, btnH),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TactileButton(
                label = "LOOK",
                icon = Icons.Default.CameraAlt,
                pressed = (buttonsMask and WheelButton.LOOK) != 0,
                onPressedChange = { onButtonChange(WheelButton.LOOK, it) },
                modifier = Modifier.size(btnW, btnH),
            )
            TactileButton(
                label = "X",
                subLabel = "RELEASE",
                icon = Icons.Default.Close,
                pressed = (buttonsMask and WheelButton.CLUTCH_RELEASE) != 0,
                onPressedChange = { onButtonChange(WheelButton.CLUTCH_RELEASE, it) },
                modifier = Modifier.size(btnW, btnH),
            )
        }
    }
}

/** Right vertical 4-way D-Pad stack for MFD navigation. */
@Composable
fun DPadStack(
    buttonsMask: Int,
    onButtonChange: (bit: Int, pressed: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sizeW = 46.dp
    val sizeH = 42.dp
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TactileButton(
            label = "",
            icon = Icons.Default.KeyboardArrowDown,
            pressed = (buttonsMask and WheelButton.DPAD_DOWN) != 0,
            onPressedChange = { onButtonChange(WheelButton.DPAD_DOWN, it) },
            modifier = Modifier.size(sizeW, sizeH),
        )
        TactileButton(
            label = "",
            icon = Icons.Default.KeyboardArrowUp,
            pressed = (buttonsMask and WheelButton.DPAD_UP) != 0,
            onPressedChange = { onButtonChange(WheelButton.DPAD_UP, it) },
            modifier = Modifier.size(sizeW, sizeH),
        )
        TactileButton(
            label = "",
            icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            pressed = (buttonsMask and WheelButton.DPAD_LEFT) != 0,
            onPressedChange = { onButtonChange(WheelButton.DPAD_LEFT, it) },
            modifier = Modifier.size(sizeW, sizeH),
        )
        TactileButton(
            label = "",
            icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            pressed = (buttonsMask and WheelButton.DPAD_RIGHT) != 0,
            onPressedChange = { onButtonChange(WheelButton.DPAD_RIGHT, it) },
            modifier = Modifier.size(sizeW, sizeH),
        )
    }
}

/** Ergonomic gear shift paddle (`- GEAR` / `+ GEAR`). */
@Composable
fun GearPaddle(
    isUpshift: Boolean,
    pressed: Boolean,
    onPressedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestCb by rememberUpdatedState(onPressedChange)
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .width(96.dp)
            .height(38.dp)
            .clip(shape)
            .background(if (pressed) HudColors.CyanDim else HudColors.PanelElevated)
            .border(
                width = if (pressed) 1.5.dp else 1.dp,
                color = if (pressed) HudColors.Cyan else HudColors.BorderSubtle,
                shape = shape,
            )
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var activeId: PointerId? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        if (activeId == null) {
                            val down = event.changes.firstOrNull { it.pressed }
                            if (down != null) {
                                activeId = down.id
                                latestCb(true)
                                down.consume()
                            }
                        } else {
                            val tracked = event.changes.firstOrNull { it.id == activeId }
                            if (tracked == null || !tracked.pressed) {
                                activeId = null
                                latestCb(false)
                            } else {
                                tracked.consume()
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (isUpshift) "+" else "−",
                color = HudColors.Cyan,
                fontSize = 16.sp,
                fontWeight = FontWeight.Black,
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = "GEAR",
                color = HudColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                fontStyle = FontStyle.Italic,
                letterSpacing = 1.sp,
            )
        }
    }
}
