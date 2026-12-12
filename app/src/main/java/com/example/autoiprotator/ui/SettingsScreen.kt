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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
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
import com.example.autoiprotator.model.ThemeStyle
import com.example.autoiprotator.model.TrafficMetrics
import com.example.autoiprotator.model.TunnelProtocol
import com.example.autoiprotator.model.formatTotalUsage
import com.example.autoiprotator.ui.components.Metallic3dPanel
import com.example.autoiprotator.ui.theme.JetBrainsMonoFontFamily
import com.example.autoiprotator.ui.theme.SpaceGroteskFontFamily
import com.example.autoiprotator.ui.theme.Ultra3dThemeColors

@Composable
fun SettingsScreen(
    colors: Ultra3dThemeColors,
    settings: AppSettings,
    trafficMetrics: TrafficMetrics,
    credentialStatus: OpenVpnCredentialStatus,
    ovpnCount: Int,
    onBack: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onResetDataUsage: () -> Unit,
    onPickOvpnFile: () -> Unit,
    onPickCredentialFile: () -> Unit,
    onSaveCredentials: (String, String) -> Unit,
    onClearCredentials: () -> Unit
) {
    val context = LocalContext.current
    var dnsInput by remember(settings.customDns) { mutableStateOf(settings.customDns) }
    var showCredDialog by remember { mutableStateOf(false) }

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
            // 1. APP SETTINGS
            item {
                SettingsSectionCard(title = "APP SETTINGS", colors = colors) {
                    Text("Theme Mode", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.textSecondary)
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
                    SettingsToggleRow(
                        title = "3D Wave & Ring Animations",
                        subtitle = "Animated outer rings and radial theme transition",
                        checked = settings.animationsEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(animationsEnabled = v) } }
                    )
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
                        title = "Notifications",
                        subtitle = "Show tunnel state & failover alerts",
                        checked = settings.notificationsEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(notificationsEnabled = v) } }
                    )
                }
            }

            // 2. BACKGROUND OPERATION
            item {
                SettingsSectionCard(title = "BACKGROUND OPERATION", colors = colors) {
                    SettingsToggleRow(
                        title = "Run in Background Service",
                        subtitle = "Keep foreground VpnService alive when screen is off",
                        checked = settings.backgroundServiceEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(backgroundServiceEnabled = v) } }
                    )
                    SettingsToggleRow(
                        title = "Persistent Notification",
                        subtitle = "Ongoing foreground status notification",
                        checked = settings.persistentNotificationEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(persistentNotificationEnabled = v) } }
                    )
                    SettingsToggleRow(
                        title = "Auto-Reconnect",
                        subtitle = "Reconnect automatically if active tunnel drops",
                        checked = settings.autoReconnectEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(autoReconnectEnabled = v) } }
                    )
                    SettingsToggleRow(
                        title = "Start on Device Boot",
                        subtitle = "Attempt auto-connect after system reboot (when permitted)",
                        checked = settings.startOnBootEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(startOnBootEnabled = v) } }
                    )
                    SettingsToggleRow(
                        title = "Network Change Handling",
                        subtitle = "Re-verify tunnel on Wi-Fi / cellular switch",
                        checked = settings.networkChangeHandlingEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(networkChangeHandlingEnabled = v) } }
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
                        Text("Battery Optimization Exemption", color = colors.textPrimary)
                    }
                }
            }

            // 3. CONNECTION SETTINGS
            item {
                SettingsSectionCard(title = "CONNECTION SETTINGS", colors = colors) {
                    Text("Default Protocol", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TunnelProtocol.entries.forEach { proto ->
                            ChoicePill(
                                label = proto.displayName,
                                selected = settings.defaultProtocol == proto,
                                colors = colors,
                                onClick = { onUpdateSettings { it.copy(defaultProtocol = proto) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    SettingsToggleRow(
                        title = "Auto Server Selection",
                        subtitle = "Automatically choose health-verified servers",
                        checked = settings.autoServerSelection,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(autoServerSelection = v) } }
                    )
                    SettingsToggleRow(
                        title = "Prefer Fastest Node",
                        subtitle = "Rank endpoints by lowest verified RTT",
                        checked = settings.preferFastest,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(preferFastest = v) } }
                    )
                    SettingsToggleRow(
                        title = "Prefer Stable Node",
                        subtitle = "Avoid recently failed endpoints",
                        checked = settings.preferStable,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(preferStable = v) } }
                    )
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
                    OutlinedTextField(
                        value = dnsInput,
                        onValueChange = { dnsInput = it },
                        label = { Text("Custom DNS (e.g. 1.1.1.1)") },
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
                        Text("Apply DNS", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                    SettingsToggleRow(
                        title = "Strict Kill Switch (setBlocking)",
                        subtitle = "Block non-VPN traffic while tunnel service is active",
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
                        Text("Open Android Always-On VPN Settings", color = colors.textPrimary)
                    }
                }
            }

            // 4. DATA SETTINGS
            item {
                SettingsSectionCard(title = "DATA SETTINGS", colors = colors) {
                    SettingsToggleRow(
                        title = "Traffic Monitoring",
                        subtitle = "Sample live Upload / Download speeds from active tunnel",
                        checked = settings.trafficMonitoringEnabled,
                        colors = colors,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(trafficMonitoringEnabled = v) } }
                    )
                    Text("Polling Interval", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(500L to "500ms", 1000L to "1.0s", 2000L to "2.0s").forEach { (ms, label) ->
                            ChoicePill(
                                label = label,
                                selected = settings.pollingIntervalMs == ms,
                                colors = colors,
                                onClick = { onUpdateSettings { it.copy(pollingIntervalMs = ms) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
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

            // 5. SECURITY SETTINGS
            item {
                SettingsSectionCard(title = "SECURITY SETTINGS", colors = colors) {
                    Text(
                        text = if (credentialStatus.hasCredentials) {
                            "Keystore OpenVPN User: ${credentialStatus.maskedUsername} (AES-256-GCM)"
                        } else {
                            "No OpenVPN credentials stored in Android Keystore."
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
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
                            Text("Manage Creds", color = colors.textPrimary, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onPickCredentialFile,
                            border = BorderStroke(1.dp, colors.borderGlow),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.UploadFile, contentDescription = null, tint = colors.accentGlow, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Import Pass File", color = colors.textPrimary, fontSize = 12.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = onPickOvpnFile,
                        border = BorderStroke(1.dp, colors.borderGlow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Import Private .ovpn Profile ($ovpnCount loaded)", color = colors.textPrimary)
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
                checkedThumbColor = Color.Black,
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
            .background(if (selected) colors.accent.copy(alpha = 0.25f) else colors.panelBottom)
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
            fontSize = 10.5.sp,
            color = if (selected) colors.textPrimary else colors.textSecondary,
            maxLines = 1
        )
    }
}
