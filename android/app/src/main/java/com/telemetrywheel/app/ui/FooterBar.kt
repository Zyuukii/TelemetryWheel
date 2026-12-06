package com.telemetrywheel.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telemetrywheel.app.ui.theme.HudColors

/** Utility button row directly under the center Telemetry Screen: SET | EDIT | DIAG */
@Composable
fun UtilityTileRow(
    editActive: Boolean,
    onOpenSet: () -> Unit,
    onToggleEdit: () -> Unit,
    onOpenDiag: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        UtilityTile(label = "SET", icon = Icons.Default.Tune, active = false, onClick = onOpenSet)
        UtilityTile(label = "EDIT", icon = Icons.Default.GridView, active = editActive, onClick = onToggleEdit)
        UtilityTile(label = "DIAG", icon = Icons.Default.MonitorHeart, active = false, onClick = onOpenDiag)
    }
}

@Composable
private fun UtilityTile(
    label: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .width(68.dp)
            .height(36.dp)
            .clip(shape)
            .background(if (active) HudColors.CyanDim else HudColors.PanelDark)
            .border(1.dp, if (active) HudColors.Cyan else HudColors.BorderSubtle, shape)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) HudColors.Cyan else HudColors.TextPrimary,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            color = if (active) HudColors.Cyan else HudColors.TextSecondary,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
        )
    }
}

/** Bottom calibration status strip matching the reference screenshot footer. */
@Composable
fun FooterBar(
    gyroEnabled: Boolean,
    editActive: Boolean,
    calibrationMessage: String,
    onToggleEdit: () -> Unit,
    onCalibrate: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = if (gyroEnabled) calibrationMessage else "Gyro OFF — drag the steering bar under speed to steer",
            color = HudColors.TextSecondary,
            fontSize = 10.sp,
            maxLines = 1,
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (editActive) "Done editing" else "Edit layout",
                color = if (editActive) HudColors.Cyan else HudColors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable(onClick = onToggleEdit)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(HudColors.CyanDim)
                    .border(1.dp, HudColors.Cyan, RoundedCornerShape(14.dp))
                    .clickable(onClick = onCalibrate)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "CALIBRATE STEERING",
                    color = HudColors.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                )
            }
        }
    }
}
