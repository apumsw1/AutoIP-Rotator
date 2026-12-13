package com.example.autoiprotator.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.autoiprotator.data.OpenVpnCredentialStatus
import com.example.autoiprotator.model.AppSettings
import com.example.autoiprotator.model.Ipv6Handling
import com.example.autoiprotator.model.PreferredProtocol
import com.example.autoiprotator.model.ROTATION_INTERVAL_OPTIONS_SEC
import com.example.autoiprotator.model.RotationEvent
import com.example.autoiprotator.model.ThemeStyle
import com.example.autoiprotator.model.TrafficMetrics
import com.example.autoiprotator.model.TunnelStatus
import com.example.autoiprotator.model.formatTotalUsage
import com.example.autoiprotator.ui.components.Metallic3dPanel
import com.example.autoiprotator.ui.theme.JetBrainsMonoFontFamily
import com.example.autoiprotator.ui.theme.SpaceGroteskFontFamily
import com.example.autoiprotator.ui.theme.Ultra3dThemeColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    colors: Ultra3dThemeColors,
    settings: AppSettings,
    tunnelStatus: TunnelStatus,
    trafficMetrics: TrafficMetrics,
    credentialStatus: OpenVpnCredentialStatus,
    ovpnCount: Int,
    isRotating: Boolean,
    rotationHistory: List<RotationEvent>,
    onBack: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRotateIpNow: () -> Unit,
    onClearRotationHistory: () -> Unit,
    onResetDataUsage: () -> Unit,
    onPickOvpnFile: () -> Unit,
    onPickCredentialFile: () -> Unit,
    onSaveCredentials: (String, String) -> Unit,
    onClearCredentials: () -> Unit
) {
    val context = LocalContext.current
    var dnsInput by remember(settings.customDns) { mutableStateOf(settings.customDns) }
    var showCredDialog by remember { mutableStateOf(false) }
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Metallic3dPanel(colors = colors, cornerRadius = 12.dp, modifier = Modifier.size(42.dp)) {
                IconButton(onClick = onBack, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = colors.accentGlow
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = "ULTRA VPN SETTINGS",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                letterSpacing = 1.2.sp,
                color = colors.textPrimary
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. GENERAL SETTINGS
            item {
                SettingsSectionCard(title = "GENERAL SETTINGS", colors = colors) {
                    Text("App Theme (Red 3D)", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeStyle.entries.forEach { style ->
                            ChoicePill(
                                label = style.label,
                                selected = settings.themeStyle == style,
                                colors = colors,
                                onClick = { onUpdateSettings { it.copy(themeStyle = style) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Text("Language", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("en" to "English", "hi" to "Hindi", "es" to "Spanish").forEach { (code, name) ->
                            ChoicePill(
                                label = name,
                                selected = settings.languageCode == code,
                                colors = colors,
                                onClick = { onUpdateSettings { it.copy(languageCode = code) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    SettingsToggleRow(
                        title = "Startup Auto Connect",
                        subtitle = "Automatically connect VPN on app launch (when VPN permission is granted)",
                        checked = settings.autoConnectOnLaunch,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(autoConnectOnLaunch = v) } }
                    )
                    SettingsToggleRow(
                        title = "Notifications",
                        subtitle = "Show tunnel state, alerts & rotation status notifications",
                        checked = settings.notificationsEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(notificationsEnabled = v) } }
                    )
                    SettingsToggleRow(
                        title = "Haptic Feedback",
                        subtitle = "Tactile vibration feedback on 3D controls & rotation actions",
                        checked = settings.hapticFeedbackEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(hapticFeedbackEnabled = v) } }
                    )
                    SettingsToggleRow(
                        title = "3D Wave & Ring Animations",
                        subtitle = "Animated crimson energy rings and radial pulse waves",
                        checked = settings.animationsEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(animationsEnabled = v) } }
                    )
                }
            }

            // 2. VPN SETTINGS
            item {
                SettingsSectionCard(title = "VPN SETTINGS", colors = colors) {
                    Text("VPN Protocol Selection", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PreferredProtocol.entries.forEach { proto ->
                            ChoicePill(
                                label = proto.label,
                                selected = settings.preferredProtocol == proto,
                                colors = colors,
                                onClick = { onUpdateSettings { it.copy(preferredProtocol = proto) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    SettingsToggleRow(
                        title = "Auto Connect",
                        subtitle = "Start connecting last server profile automatically on launch",
                        checked = settings.autoConnectOnLaunch,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(autoConnectOnLaunch = v) } }
                    )
                    SettingsToggleRow(
                        title = "Auto Reconnect",
                        subtitle = "Automatically reconnect if active tunnel drops unexpectedly",
                        checked = settings.autoReconnectEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(autoReconnectEnabled = v) } }
                    )
                    SettingsToggleRow(
                        title = "Kill Switch (Builder.setBlocking)",
                        subtitle = "Blocks non-VPN sockets while active VpnService holds TUN",
                        checked = settings.killSwitchEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(killSwitchEnabled = v) } }
                    )
                    OutlinedButton(
                        onClick = {
                            runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
                        },
                        border = BorderStroke(1.dp, colors.borderGlow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Android System Always-On VPN Settings", color = colors.textPrimary, fontSize = 12.sp)
                    }

                    Text("IPv6 Handling", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Ipv6Handling.entries.forEach { mode ->
                            ChoicePill(
                                label = mode.label,
                                selected = settings.ipv6Handling == mode,
                                colors = colors,
                                onClick = { onUpdateSettings { it.copy(ipv6Handling = mode) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Text(
                        text = settings.ipv6Handling.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )

                    OutlinedTextField(
                        value = dnsInput,
                        onValueChange = { dnsInput = it },
                        label = { Text("DNS Settings (e.g. 1.1.1.1, 9.9.9.9)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accentGlow,
                            unfocusedBorderColor = colors.borderGlow.copy(alpha = 0.4f),
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onUpdateSettings { it.copy(customDns = dnsInput.trim().ifBlank { "1.1.1.1" }) } },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Apply DNS", color = Color.White, fontWeight = FontWeight.Bold)
                    }

                    Text("Connection Timeout", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 30, 45, 60).forEach { sec ->
                            ChoicePill(
                                label = "${sec}s",
                                selected = settings.connectionTimeoutSec == sec,
                                colors = colors,
                                onClick = { onUpdateSettings { it.copy(connectionTimeoutSec = sec) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Text("Failover Retry Attempts", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 1, 2).forEach { count ->
                            ChoicePill(
                                label = "$count",
                                selected = settings.retryAttempts == count,
                                colors = colors,
                                onClick = { onUpdateSettings { it.copy(retryAttempts = count) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Keystore Credentials & .ovpn import
                    Text(
                        text = if (credentialStatus.hasCredentials) {
                            "Keystore OpenVPN User: ${credentialStatus.maskedUsername} (AES-256-GCM)"
                        } else {
                            "No OpenVPN credentials stored in Android Keystore."
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.5.sp,
                        color = if (credentialStatus.hasCredentials) colors.accentGlow else colors.warningAmber
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showCredDialog = true },
                            border = BorderStroke(1.dp, colors.borderGlow),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Key, contentDescription = null, tint = colors.accentGlow, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Creds", color = colors.textPrimary, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onPickCredentialFile,
                            border = BorderStroke(1.dp, colors.borderGlow),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.UploadFile, contentDescription = null, tint = colors.accentGlow, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Pass File", color = colors.textPrimary, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onPickOvpnFile,
                            border = BorderStroke(1.dp, colors.borderGlow),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(".ovpn ($ovpnCount)", color = colors.textPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }

            // 3. IP ROTATION SETTINGS
            item {
                SettingsSectionCard(title = "IP ROTATION SETTINGS", colors = colors) {
                    SettingsToggleRow(
                        title = "Enable Automatic IP Rotation",
                        subtitle = "Rotate through verified nodes / Tor exits at fixed interval while connected",
                        checked = settings.autoIpRotationEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(autoIpRotationEnabled = v) } }
                    )

                    Text("Rotation Interval", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.textSecondary)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ROTATION_INTERVAL_OPTIONS_SEC.forEach { (sec, label) ->
                            val selected = settings.rotationIntervalSec == sec
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.accent.copy(alpha = 0.28f) else colors.panelBottom)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) colors.borderGlow else colors.borderGlow.copy(alpha = 0.28f),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onUpdateSettings { it.copy(rotationIntervalSec = sec) } }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = if (selected) colors.textPrimary else colors.textSecondary
                                )
                            }
                        }
                    }

                    Button(
                        onClick = onRotateIpNow,
                        enabled = tunnelStatus.isConnectedAny && !isRotating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            disabledContainerColor = colors.panelBottom
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Autorenew, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                isRotating -> "Rotating IP Now..."
                                !tunnelStatus.isConnectedAny -> "Manual Rotation (Connect VPN First)"
                                else -> "Manual Rotation — Rotate IP Now"
                            },
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Rotation History (${rotationHistory.size})",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = colors.textSecondary
                        )
                        if (rotationHistory.isNotEmpty()) {
                            TextButton(onClick = onClearRotationHistory) {
                                Icon(Icons.Filled.DeleteSweep, contentDescription = null, tint = colors.accentGlow, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("CLEAR", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = colors.accentGlow)
                            }
                        }
                    }

                    if (rotationHistory.isEmpty()) {
                        Text(
                            text = "No IP rotations recorded yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            rotationHistory.take(10).forEach { ev ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.panelBottom.copy(alpha = 0.85f))
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${timeFormat.format(Date(ev.timestampMillis))} • ${ev.fromServer} -> ${ev.toServer}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = "${ev.fromIp} -> ${ev.toIp} • ${ev.message}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 9.5.sp,
                                            color = colors.textSecondary
                                        )
                                    }
                                    Text(
                                        text = when {
                                            !ev.verified -> "FAILED"
                                            ev.ipChanged -> "CHANGED"
                                            else -> "SAME IP"
                                        },
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.5.sp,
                                        color = if (ev.ipChanged) colors.accentGlow else colors.warningAmber
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. BACKGROUND SETTINGS
            item {
                SettingsSectionCard(title = "BACKGROUND SETTINGS", colors = colors) {
                    SettingsToggleRow(
                        title = "Continue VPN While Screen Is Off",
                        subtitle = "Keep foreground VpnService active during sleep & screen lock",
                        checked = settings.backgroundServiceEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(backgroundServiceEnabled = v) } }
                    )
                    SettingsToggleRow(
                        title = "Persistent VPN Notification",
                        subtitle = "Ongoing foreground service notification required by Android",
                        checked = settings.persistentNotificationEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(persistentNotificationEnabled = v) } }
                    )
                    SettingsToggleRow(
                        title = "Reconnect After Network Changes",
                        subtitle = "Verify & restore tunnel when switching Wi-Fi / mobile data",
                        checked = settings.networkChangeHandlingEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(networkChangeHandlingEnabled = v) } }
                    )
                    SettingsToggleRow(
                        title = "Start VPN After Device Reboot",
                        subtitle = "Uses RECEIVE_BOOT_COMPLETED when system VPN consent exists",
                        checked = settings.startOnBootEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(startOnBootEnabled = v) } }
                    )
                    Text(
                        text = "Battery Optimization Guidance: OEM battery savers (Samsung, Xiaomi, OnePlus) may kill background tunnels unless set to Unrestricted.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                    OutlinedButton(
                        onClick = {
                            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}")
                                )
                            } else {
                                Intent(Settings.ACTION_SETTINGS)
                            }
                            runCatching { context.startActivity(intent) }
                                .onFailure {
                                    runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                                }
                        },
                        border = BorderStroke(1.dp, colors.borderGlow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.BatteryChargingFull, contentDescription = null, tint = colors.accentGlow)
                        Spacer(Modifier.width(6.dp))
                        Text("Disable Battery Optimization for ULTRA VPN", color = colors.textPrimary, fontSize = 12.sp)
                    }

                    SettingsToggleRow(
                        title = "Traffic Monitoring",
                        subtitle = "Sample live Upload / Download speed & usage",
                        checked = settings.trafficMonitoringEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(trafficMonitoringEnabled = v) } }
                    )
                    OutlinedButton(
                        onClick = onResetDataUsage,
                        border = BorderStroke(1.dp, colors.warningAmber),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = null, tint = colors.warningAmber)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Reset Persisted Used (${formatTotalUsage(trafficMetrics.totalUsedBytes)})",
                            color = colors.warningAmber
                        )
                    }
                }
            }
        }
    }

    if (showCredDialog) {
        OpenVpnCredentialDialog(
            colors = colors,
            credentialStatus = credentialStatus,
            onDismiss = { showCredDialog = false },
            onPickCredentialFile = {
                showCredDialog = false
                onPickCredentialFile()
            },
            onSave = { u, p ->
                onSaveCredentials(u, p)
                showCredDialog = false
            },
            onClear = {
                onClearCredentials()
                showCredDialog = false
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    colors: Ultra3dThemeColors,
    content: @Composable () -> Unit
) {
    Metallic3dPanel(colors = colors, cornerRadius = 16.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                letterSpacing = 1.0.sp,
                color = colors.accentGlow
            )
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    colors: Ultra3dThemeColors,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontFamily = SpaceGroteskFontFamily, fontSize = 13.sp, color = colors.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.panelBottom
            )
        )
    }
}

@Composable
private fun ChoicePill(
    label: String,
    selected: Boolean,
    colors: Ultra3dThemeColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.accent.copy(alpha = 0.28f) else colors.panelBottom)
            .border(
                width = 1.dp,
                color = if (selected) colors.borderGlow else colors.borderGlow.copy(alpha = 0.28f),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 10.sp,
            color = if (selected) colors.textPrimary else colors.textSecondary,
            maxLines = 1
        )
    }
}
