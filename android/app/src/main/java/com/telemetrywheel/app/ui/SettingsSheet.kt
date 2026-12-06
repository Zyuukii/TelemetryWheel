package com.telemetrywheel.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telemetrywheel.app.state.PaddleStyle
import com.telemetrywheel.app.state.WheelLayoutConfig
import com.telemetrywheel.app.state.WheelSettings
import com.telemetrywheel.app.ui.theme.HudColors
import kotlin.math.roundToInt

@Composable
fun SettingsSheet(
    settings: WheelSettings,
    onUpdate: (WheelSettings) -> Unit,
    onClose: () -> Unit,
) {
    val st = settings.steering
    val hap = settings.haptics
    val lay = settings.layout

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HudColors.BgDeep.copy(alpha = 0.88f))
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
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "WHEEL SETTINGS",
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
                    Text("DONE", fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // Left column: Steering & Ergonomics
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SectionLabel("STEERING & GYRO")
                    LabeledSlider(
                        label = "Max Lock Angle",
                        valueText = "${st.maxLockDeg.roundToInt()}°",
                        value = st.maxLockDeg,
                        range = 60f..180f,
                        onChange = { onUpdate(settings.copy(steering = st.copy(maxLockDeg = it))) },
                    )
                    LabeledSlider(
                        label = "Center Deadzone",
                        valueText = "%.1f°".format(st.deadzoneDeg),
                        value = st.deadzoneDeg,
                        range = 0f..8f,
                        onChange = { onUpdate(settings.copy(steering = st.copy(deadzoneDeg = it))) },
                    )
                    LabeledSlider(
                        label = "Linearity Curve",
                        valueText = "%.2f".format(st.linearity),
                        value = st.linearity,
                        range = 0.8f..2.2f,
                        onChange = { onUpdate(settings.copy(steering = st.copy(linearity = it))) },
                    )
                    LabeledSlider(
                        label = "Noise Smoothing",
                        valueText = "${(st.smoothing * 100).roundToInt()}%",
                        value = st.smoothing,
                        range = 0f..0.65f,
                        onChange = { onUpdate(settings.copy(steering = st.copy(smoothing = it))) },
                    )
                    LabeledSwitch(
                        label = "Invert Steering",
                        checked = st.invert,
                        onCheckedChange = { onUpdate(settings.copy(steering = st.copy(invert = it))) },
                    )

                    Spacer(Modifier.height(6.dp))
                    SectionLabel("ERGONOMIC PADDLES & PEDALS")

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PresetChip(
                            label = "Thumb (Bottom)",
                            selected = lay.paddleStyle == PaddleStyle.THUMB_BOTTOM,
                            onClick = {
                                onUpdate(settings.copy(layout = lay.copy(paddleStyle = PaddleStyle.THUMB_BOTTOM)))
                            },
                            modifier = Modifier.weight(1f),
                        )
                        PresetChip(
                            label = "Claw (Top Index)",
                            selected = lay.paddleStyle == PaddleStyle.CLAW_TOP,
                            onClick = {
                                onUpdate(settings.copy(layout = lay.copy(paddleStyle = PaddleStyle.CLAW_TOP)))
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    LabeledSwitch(
                        label = "Swap Gear Paddles (${if (lay.swapPaddles) "+ Left / − Right" else "Real F1: − Left / + Right"})",
                        checked = lay.swapPaddles,
                        onCheckedChange = { onUpdate(settings.copy(layout = lay.copy(swapPaddles = it))) },
                    )
                    LabeledSlider(
                        label = "Pedal Slider Width",
                        valueText = "${lay.pedalWidthDp.roundToInt()} dp",
                        value = lay.pedalWidthDp,
                        range = 72f..120f,
                        onChange = { onUpdate(settings.copy(layout = lay.copy(pedalWidthDp = it))) },
                    )
                }

                // Right column: Telemetry Haptics & Layout Reset
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SectionLabel("TELEMETRY HAPTICS (NATIVE VIBRATION)")
                    LabeledSwitch(
                        label = "Enable Haptic Feedback",
                        checked = hap.enabled,
                        onCheckedChange = { onUpdate(settings.copy(haptics = hap.copy(enabled = it))) },
                    )
                    LabeledSlider(
                        label = "Master Intensity",
                        valueText = "${(hap.intensity * 100).roundToInt()}%",
                        value = hap.intensity,
                        range = 0.1f..1.0f,
                        onChange = { onUpdate(settings.copy(haptics = hap.copy(intensity = it))) },
                    )
                    LabeledSwitch(
                        label = "Gear Shift Click",
                        checked = hap.gearShift,
                        onCheckedChange = { onUpdate(settings.copy(haptics = hap.copy(gearShift = it))) },
                    )
                    LabeledSwitch(
                        label = "RPM Redline Shift Buzz",
                        checked = hap.redline,
                        onCheckedChange = { onUpdate(settings.copy(haptics = hap.copy(redline = it))) },
                    )
                    LabeledSwitch(
                        label = "DRS Activation Pulse",
                        checked = hap.drs,
                        onCheckedChange = { onUpdate(settings.copy(haptics = hap.copy(drs = it))) },
                    )
                    LabeledSwitch(
                        label = "Kerb & Wheelspin Rumble",
                        checked = hap.kerbAndSlip,
                        onCheckedChange = { onUpdate(settings.copy(haptics = hap.copy(kerbAndSlip = it))) },
                    )

                    Spacer(Modifier.height(6.dp))
                    SectionLabel("BINDINGS & RESET")
                    Text(
                        text = "Controller mode (DS4 / Xbox 360) and Standard/Custom F1 25 button mappings are managed live in the Windows Desktop Companion app.",
                        color = HudColors.TextSecondary,
                        fontSize = 11.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = { onUpdate(settings.copy(layout = WheelLayoutConfig())) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HudColors.PanelDark,
                            contentColor = HudColors.TextPrimary,
                        ),
                    ) {
                        Text("RESET LAYOUT TO DEFAULT", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = HudColors.Cyan,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
    )
}

@Composable
private fun PresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) HudColors.CyanDim else HudColors.PanelDark)
            .border(1.dp, if (selected) HudColors.Cyan else HudColors.BorderSubtle, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) HudColors.Cyan else HudColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = label, color = HudColors.TextPrimary, fontSize = 12.sp)
            Text(text = valueText, color = HudColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = HudColors.Cyan,
                activeTrackColor = HudColors.Cyan,
                inactiveTrackColor = HudColors.BorderSubtle,
            ),
            modifier = Modifier.height(28.dp),
        )
    }
}

@Composable
private fun LabeledSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = HudColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = HudColors.BgDeep,
                checkedTrackColor = HudColors.Cyan,
                uncheckedTrackColor = HudColors.PanelDark,
            ),
        )
    }
}
