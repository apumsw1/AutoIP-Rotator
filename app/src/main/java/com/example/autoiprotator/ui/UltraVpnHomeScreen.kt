package com.example.autoiprotator.ui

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.autoiprotator.data.OpenVpnCredentialStatus
import com.example.autoiprotator.model.AppSettings
import com.example.autoiprotator.model.OpenVpnProfileItem
import com.example.autoiprotator.model.ROTATION_INTERVAL_OPTIONS_SEC
import com.example.autoiprotator.model.RotationEvent
import com.example.autoiprotator.model.ServerCategory
import com.example.autoiprotator.model.TrafficMetrics
import com.example.autoiprotator.model.TunnelProtocol
import com.example.autoiprotator.model.TunnelStatus
import com.example.autoiprotator.model.VpnServerProfile
import com.example.autoiprotator.model.countryCodeToFlag
import com.example.autoiprotator.model.formatRotationIntervalLabel
import com.example.autoiprotator.ui.components.CentralShieldConnectButton
import com.example.autoiprotator.ui.components.LiveTelemetry3dPanel
import com.example.autoiprotator.ui.components.Metallic3dPanel
import com.example.autoiprotator.ui.theme.JetBrainsMonoFontFamily
import com.example.autoiprotator.ui.theme.SpaceGroteskFontFamily
import com.example.autoiprotator.ui.theme.Ultra3dThemeColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UltraVpnHomeScreen(
    colors: Ultra3dThemeColors,
    settings: AppSettings,
    tunnelStatus: TunnelStatus,
    activeProtocol: TunnelProtocol,
    statusHeadline: String,
    statusDetail: String,
    activeServerLabel: String?,
    activeServerLocation: String?,
    errorMessage: String?,
    originalIpBeforeConnect: String?,
    currentPublicIp: String?,
    newVpnIp: String?,
    sessionDurationSec: Long,
    trafficMetrics: TrafficMetrics,
    selectedCategory: ServerCategory,
    selectedPublicMode: com.example.autoiprotator.model.PublicServerMode,
    selectedPublicServerId: String?,
    torNodes: List<VpnServerProfile>,
    wireGuardServers: List<VpnServerProfile>,
    openVpnProfiles: List<OpenVpnProfileItem>,
    isRotating: Boolean,
    rotationStatusText: String,
    nextRotationCountdownSec: Int?,
    latestRotation: RotationEvent?,
    isVerifyingIp: Boolean,
    onSelectCategory: (ServerCategory) -> Unit,
    onSelectPublicMode: (com.example.autoiprotator.model.PublicServerMode) -> Unit,
    onOpenServersScreen: () -> Unit,
    onOpenSettings: () -> Unit,
    onCentralShieldClicked: () -> Unit,
    onShieldCenterMeasured: (Offset) -> Unit,
    onRotateNow: () -> Unit,
    onToggleAutoRotate: (Boolean) -> Unit,
    onSelectRotationInterval: (Int) -> Unit,
    onVerifyIpNow: () -> Unit
) {
    val selectedPublicProfile = remember(torNodes, wireGuardServers, selectedPublicServerId) {
        (wireGuardServers + torNodes).firstOrNull { it.id == selectedPublicServerId }
            ?: torNodes.firstOrNull()
    }
    val selectedOvpnCount = openVpnProfiles.count { it.isSelected }
    val firstSelectedOvpn = openVpnProfiles.firstOrNull { it.isSelected }

    val displayServerName = activeServerLabel ?: when (selectedCategory) {
        ServerCategory.PUBLIC -> selectedPublicProfile?.name ?: "Tor Auto Circuit"
        ServerCategory.PRIVATE -> firstSelectedOvpn?.name ?: "No .ovpn selected ($selectedOvpnCount)"
    }
    val displayServerLocation = activeServerLocation ?: when (selectedCategory) {
        ServerCategory.PUBLIC -> selectedPublicProfile?.let {
            listOf(it.city, it.countryName).filter { p -> p.isNotBlank() }.joinToString(", ")
        } ?: "Global Auto"
        ServerCategory.PRIVATE -> firstSelectedOvpn?.countryName ?: "Select profile in Servers"
    }
    val displayCountryCode = when (selectedCategory) {
        ServerCategory.PUBLIC -> selectedPublicProfile?.countryCode ?: "AUTO"
        ServerCategory.PRIVATE -> firstSelectedOvpn?.countryCode ?: "XX"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Header: ULTRA VPN + Connection Status + visible Settings button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ULTRA VPN",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        letterSpacing = 2.0.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "$statusHeadline • ${activeProtocol.displayName}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = if (tunnelStatus == TunnelStatus.ERROR) colors.warningAmber else colors.accentGlow,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Metallic3dPanel(
                    colors = colors,
                    cornerRadius = 12.dp,
                    modifier = Modifier.size(44.dp)
                ) {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = "Settings",
                            tint = colors.accentGlow
                        )
                    }
                }
            }
        }

        // 2. 2-Type Server Option Selector: PUBLIC SERVICE | PRIVATE SERVER + active type quick strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PoolNav3dButton(
                        title = "PUBLIC SERVICE",
                        subtitle = "Tor (${torNodes.size}) • WG (${wireGuardServers.size})",
                        icon = Icons.Filled.Public,
                        selected = selectedCategory == ServerCategory.PUBLIC,
                        colors = colors,
                        onClick = { onSelectCategory(ServerCategory.PUBLIC) },
                        modifier = Modifier.weight(1f)
                    )
                    PoolNav3dButton(
                        title = "PRIVATE SERVER",
                        subtitle = "$selectedOvpnCount / ${openVpnProfiles.size} .ovpn",
                        icon = Icons.Filled.Lock,
                        selected = selectedCategory == ServerCategory.PRIVATE,
                        colors = colors,
                        onClick = { onSelectCategory(ServerCategory.PRIVATE) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Metallic3dPanel(colors = colors, cornerRadius = 12.dp, extrudeDepth = 3.dp) {
                    if (selectedCategory == ServerCategory.PUBLIC) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(
                                com.example.autoiprotator.model.PublicServerMode.TOR to "TOR",
                                com.example.autoiprotator.model.PublicServerMode.WIREGUARD to "WIREGUARD",
                                com.example.autoiprotator.model.PublicServerMode.FASTEST to "FASTEST"
                            ).forEach { (mode, label) ->
                                val active = selectedPublicMode == mode
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) colors.accent.copy(alpha = 0.28f) else colors.panelBottom)
                                        .border(
                                            width = 1.dp,
                                            color = if (active) colors.borderGlow else colors.borderGlow.copy(alpha = 0.25f),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clickable { onSelectPublicMode(mode) }
                                        .padding(vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) colors.textPrimary else colors.textSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenServersScreen)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "PRIVATE .OVPN POOL: $selectedOvpnCount ACTIVE OF ${openVpnProfiles.size}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "PICK .OVPN →",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.accentGlow
                            )
                        }
                    }
                }
            }
        }

        // 3. Main RED 3D Circular Connect Button + Honest Status / Error Banner
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CentralShieldConnectButton(
                    tunnelStatus = tunnelStatus,
                    colors = colors,
                    animationsEnabled = settings.animationsEnabled,
                    onShieldCenterMeasured = onShieldCenterMeasured,
                    onClick = onCentralShieldClicked
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (!errorMessage.isNullOrBlank() && tunnelStatus == TunnelStatus.ERROR) {
                        errorMessage
                    } else {
                        statusDetail
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = when (tunnelStatus) {
                        TunnelStatus.ERROR, TunnelStatus.CONNECTED_NO_INTERNET -> colors.warningAmber
                        else -> colors.textSecondary
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
        }

        // 4. Connection Duration + Upload Speed + Download Speed + Used Data
        item {
            LiveTelemetry3dPanel(
                durationSec = sessionDurationSec,
                metrics = trafficMetrics,
                colors = colors
            )
        }

        // 5. Selected Server & Location Card (tapping opens Server Selection Screen)
        item {
            Metallic3dPanel(
                colors = colors,
                cornerRadius = 16.dp,
                highlighted = tunnelStatus.isConnectedAny,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenServersScreen)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(text = countryCodeToFlag(displayCountryCode), fontSize = 24.sp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SELECTED SERVER & LOCATION",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                color = colors.accentGlow
                            )
                            Text(
                                text = displayServerName,
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = displayServerLocation,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "CHANGE",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.5.sp,
                            color = colors.accentGlow
                        )
                        Spacer(Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Filled.SwapHoriz,
                            contentDescription = "Select Server",
                            tint = colors.accentGlow,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // 6. Public IP Telemetry Card: Current IP | Original IP | New VPN IP
        item {
            Metallic3dPanel(colors = colors, cornerRadius = 16.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "PUBLIC IP VERIFICATION",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = colors.textPrimary
                        )
                        TextButton(
                            onClick = onVerifyIpNow,
                            enabled = !isVerifyingIp,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Refresh IP",
                                tint = colors.accentGlow,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isVerifyingIp) "CHECKING..." else "CHECK IP",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp,
                                color = colors.accentGlow
                            )
                        }
                    }

                    IpBadgeRow("Current Public IP", currentPublicIp ?: "Checking...", colors, highlight = true)
                    IpBadgeRow("Original IP (Before VPN)", originalIpBeforeConnect ?: "Pending check", colors)
                    IpBadgeRow(
                        label = "New VPN IP (After VPN)",
                        value = when {
                            !tunnelStatus.isConnectedAny -> "Connect to assign"
                            newVpnIp != null && newVpnIp == originalIpBeforeConnect -> "$newVpnIp (Unchanged)"
                            newVpnIp != null -> newVpnIp
                            else -> "Verifying..."
                        },
                        colors = colors
                    )
                }
            }
        }

        // 7. IP Rotation Status Card + Live Rotate Now Trigger
        item {
            Metallic3dPanel(colors = colors, cornerRadius = 16.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "IP ROTATION STATUS",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = colors.textPrimary
                            )
                            val rotSummary = buildString {
                                append(if (settings.autoIpRotationEnabled) "Auto ON" else "Auto OFF")
                                append(" • Interval ${formatRotationIntervalLabel(settings.rotationIntervalSec)}")
                                if (settings.rotationIntervalSec <= 0 && tunnelStatus.isConnectedAny) {
                                    append(" • No Auto Switch")
                                } else if (nextRotationCountdownSec != null && nextRotationCountdownSec > 0 && tunnelStatus.isConnectedAny) {
                                    append(" • Next in ${nextRotationCountdownSec}s")
                                }
                            }
                            Text(
                                text = rotSummary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp,
                                color = colors.accentGlow
                            )
                        }
                        Button(
                            onClick = onRotateNow,
                            enabled = tunnelStatus.isConnectedAny && !isRotating,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                disabledContainerColor = colors.panelBottom
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Autorenew,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isRotating) "ROTATING..." else "ROTATE NOW",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto IP Rotation",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = colors.textPrimary
                            )
                            Text(
                                text = if (settings.rotationIntervalSec <= 0) {
                                    "Unlimited selected — holds IP until manual rotation"
                                } else {
                                    "Tap an interval below to change rotation timer"
                                },
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                color = colors.textSecondary
                            )
                        }
                        Switch(
                            checked = settings.autoIpRotationEnabled,
                            onCheckedChange = onToggleAutoRotate,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = colors.accent,
                                uncheckedThumbColor = colors.textSecondary,
                                uncheckedTrackColor = colors.panelBottom
                            )
                        )
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ROTATION_INTERVAL_OPTIONS_SEC.forEach { (sec, label) ->
                            val selected = settings.rotationIntervalSec == sec
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (selected) colors.accent.copy(alpha = 0.30f) else colors.panelBottom)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) colors.borderGlow else colors.borderGlow.copy(alpha = 0.28f),
                                        shape = RoundedCornerShape(9.dp)
                                    )
                                    .clickable { onSelectRotationInterval(sec) }
                                    .padding(horizontal = 11.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) colors.textPrimary else colors.textSecondary
                                )
                            }
                        }
                    }

                    Text(
                        text = latestRotation?.let { ev ->
                            "${ev.message} (${ev.fromServer} -> ${ev.toServer})"
                        } ?: rotationStatusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PoolNav3dButton(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    colors: Ultra3dThemeColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Metallic3dPanel(
        colors = colors,
        cornerRadius = 14.dp,
        highlighted = selected,
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (selected) colors.accentGlow else colors.textSecondary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    letterSpacing = 0.7.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = if (selected) colors.accentGlow else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun IpBadgeRow(
    label: String,
    value: String,
    colors: Ultra3dThemeColors,
    highlight: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.panelBottom.copy(alpha = 0.85f))
            .border(
                width = 1.dp,
                color = if (highlight) colors.borderGlow.copy(alpha = 0.55f) else colors.borderGlow.copy(alpha = 0.22f),
                shape = RoundedCornerShape(10.dp)
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 10.5.sp,
            color = colors.textSecondary
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = if (highlight) colors.accentGlow else colors.textPrimary
        )
    }
}

@Composable
fun OpenVpnCredentialDialog(
    colors: Ultra3dThemeColors,
    credentialStatus: OpenVpnCredentialStatus,
    onDismiss: () -> Unit,
    onPickCredentialFile: () -> Unit,
    onSave: (String, String) -> Unit,
    onClear: () -> Unit
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panelTop,
        title = {
            Text(
                text = "OpenVPN Keystore Credentials",
                fontFamily = SpaceGroteskFontFamily,
                color = colors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (credentialStatus.hasCredentials) {
                        "Active encrypted user: ${credentialStatus.maskedUsername}. Enter new values to overwrite, or import openbook id pass.txt."
                    } else {
                        "Credentials are encrypted via Android Keystore (AES-256-GCM) and never logged or displayed."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accentGlow,
                        unfocusedBorderColor = colors.borderGlow.copy(alpha = 0.4f),
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accentGlow,
                        unfocusedBorderColor = colors.borderGlow.copy(alpha = 0.4f),
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = onPickCredentialFile,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, colors.borderGlow)
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, tint = colors.accentGlow)
                    Spacer(Modifier.width(6.dp))
                    Text("Import openbook id pass.txt", color = colors.textPrimary)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(username, password) },
                enabled = username.isNotBlank() && password.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent)
            ) {
                Text("Save", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                if (credentialStatus.hasCredentials) {
                    TextButton(onClick = onClear) {
                        Text("Clear", color = colors.warningAmber)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        }
    )
}
