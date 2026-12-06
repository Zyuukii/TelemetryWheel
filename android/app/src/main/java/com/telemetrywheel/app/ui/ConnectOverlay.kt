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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telemetrywheel.app.protocol.WireConstants
import com.telemetrywheel.app.state.DiscoveredPc
import com.telemetrywheel.app.ui.theme.HudColors

@Composable
fun ConnectOverlay(
    discoveredPcs: List<DiscoveredPc>,
    initialIp: String,
    initialPort: Int,
    onConnect: (ip: String, port: Int) -> Unit,
    onPreviewOffline: () -> Unit,
    onDismiss: (() -> Unit)? = null,
) {
    var ipText by remember(initialIp) { mutableStateOf(initialIp) }
    var portText by remember(initialPort) { mutableStateOf(initialPort.toString()) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HudColors.BgDeep.copy(alpha = 0.92f))
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(16.dp))
                .background(HudColors.PanelElevated)
                .border(1.dp, HudColors.BorderSubtle, RoundedCornerShape(16.dp))
                .padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Left: LAN Auto-Discovery
            Column(modifier = Modifier.weight(1.1f)) {
                Text(
                    text = "DISCOVERED PCS ON WI-FI",
                    color = HudColors.Cyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Start TelemetryWheel Desktop Companion on your PC (same Wi-Fi).",
                    color = HudColors.TextSecondary,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(10.dp))

                if (discoveredPcs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(HudColors.PanelDark)
                            .border(1.dp, HudColors.BorderSubtle, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Listening for PC beacon on UDP :${WireConstants.DEFAULT_DISCOVERY_PORT}...",
                            color = HudColors.TextMuted,
                            fontSize = 12.sp,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(128.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(discoveredPcs, key = { it.ip }) { pc ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(HudColors.PanelDark)
                                    .border(1.dp, HudColors.Cyan.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                                    .clickable { onConnect(pc.ip, pc.port) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text(
                                        text = pc.host,
                                        color = HudColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                    )
                                    Text(
                                        text = "${pc.ip}:${pc.port}  •  ${pc.mode.uppercase()}",
                                        color = HudColors.TextSecondary,
                                        fontSize = 11.sp,
                                    )
                                }
                                Text(
                                    text = "CONNECT →",
                                    color = HudColors.Cyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
            }

            // Right: Manual IP & Preview
            Column(modifier = Modifier.weight(0.9f)) {
                Text(
                    text = "MANUAL CONNECTION",
                    color = HudColors.Cyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                )
                Spacer(Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ipText,
                        onValueChange = { ipText = it },
                        label = { Text("PC LAN IP", fontSize = 11.sp) },
                        placeholder = { Text("192.168.1.100", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = HudColors.Cyan,
                            unfocusedBorderColor = HudColors.BorderSubtle,
                            focusedTextColor = HudColors.TextPrimary,
                            unfocusedTextColor = HudColors.TextPrimary,
                        ),
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter(Char::isDigit) },
                        label = { Text("Port", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(0.7f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = HudColors.Cyan,
                            unfocusedBorderColor = HudColors.BorderSubtle,
                            focusedTextColor = HudColors.TextPrimary,
                            unfocusedTextColor = HudColors.TextPrimary,
                        ),
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val parsedPort = portText.toIntOrNull() ?: WireConstants.DEFAULT_CONTROL_PORT
                            if (ipText.isNotBlank()) onConnect(ipText.trim(), parsedPort)
                        },
                        enabled = ipText.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HudColors.Cyan,
                            contentColor = HudColors.BgDeep,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("CONNECT", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onPreviewOffline,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("OFFLINE DEMO", color = HudColors.TextPrimary, fontSize = 11.sp)
                    }
                }

                if (onDismiss != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "CLOSE",
                            color = HudColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable(onClick = onDismiss)
                                .padding(6.dp),
                        )
                    }
                }
            }
        }
    }
}
