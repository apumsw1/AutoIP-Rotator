package com.example.autoiprotator.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.autoiprotator.data.OpenVpnCredentialStatus
import com.example.autoiprotator.model.OpenVpnProfileItem
import com.example.autoiprotator.model.PublicServerMode
import com.example.autoiprotator.model.ServerCategory
import com.example.autoiprotator.model.TrafficMetrics
import com.example.autoiprotator.model.TunnelStatus
import com.example.autoiprotator.model.VpnServerProfile
import com.example.autoiprotator.model.countryCodeToFlag
import com.example.autoiprotator.ui.components.CentralShieldConnectButton
import com.example.autoiprotator.ui.components.Metallic3dPanel
import com.example.autoiprotator.ui.components.ThreeColumnDataPanel
import com.example.autoiprotator.ui.theme.JetBrainsMonoFontFamily
import com.example.autoiprotator.ui.theme.SpaceGroteskFontFamily
import com.example.autoiprotator.ui.theme.Ultra3dThemeColors

@Composable
fun UltraVpnHomeScreen(
    colors: Ultra3dThemeColors,
    animationsEnabled: Boolean,
    tunnelStatus: TunnelStatus,
    statusHeadline: String,
    statusDetail: String,
    activeServerLabel: String?,
    errorMessage: String?,
    trafficMetrics: TrafficMetrics,
    selectedCategory: ServerCategory,
    selectedPublicMode: PublicServerMode,
    selectedPublicServerId: String?,
    torNodes: List<VpnServerProfile>,
    wireGuardServers: List<VpnServerProfile>,
    openVpnProfiles: List<OpenVpnProfileItem>,
    credentialStatus: OpenVpnCredentialStatus,
    isProbingPrivate: Boolean,
    onSelectCategory: (ServerCategory) -> Unit,
    onOpenSettings: () -> Unit,
    onCentralShieldClicked: () -> Unit,
    onShieldCenterMeasured: (Offset) -> Unit,
    onSelectPublicMode: (PublicServerMode) -> Unit,
    onSelectPublicServer: (String) -> Unit,
    onProbePublicServers: () -> Unit,
    onToggleOpenVpnProfile: (String) -> Unit,
    onSelectAllOpenVpn: () -> Unit,
    onClearOpenVpnSelection: () -> Unit,
    onProbePrivateServers: () -> Unit,
    onPickOvpnFile: () -> Unit,
    onDeleteCustomOvpn: (String) -> Unit,
    onPickCredentialFile: () -> Unit,
    onSaveCredentials: (String, String) -> Unit,
    onClearCredentials: () -> Unit
) {
    var showCredentialDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Header: ULTRA VPN + Settings icon on upper-right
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
                        text = buildString {
                            append(statusHeadline)
                            if (!activeServerLabel.isNullOrBlank()) {
                                append(" • ")
                                append(activeServerLabel)
                            }
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = colors.accentGlow,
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

        // 2. Side-by-side 3D server navigation buttons: PUBLIC SERVER (left) | PRIVATE SERVER (right)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ServerNav3dButton(
                    title = "PUBLIC SERVER",
                    subtitle = "Tor • WireGuard",
                    icon = Icons.Filled.Public,
                    selected = selectedCategory == ServerCategory.PUBLIC,
                    colors = colors,
                    onClick = { onSelectCategory(ServerCategory.PUBLIC) },
                    modifier = Modifier.weight(1f)
                )
                ServerNav3dButton(
                    title = "PRIVATE SERVER",
                    subtitle = "${openVpnProfiles.count { it.isSelected }} / ${openVpnProfiles.size} .ovpn",
                    icon = Icons.Filled.Lock,
                    selected = selectedCategory == ServerCategory.PRIVATE,
                    colors = colors,
                    onClick = { onSelectCategory(ServerCategory.PRIVATE) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 3. THE ONE AND ONLY CENTRAL 3D SHIELD CONNECT BUTTON (no secondary button below)
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CentralShieldConnectButton(
                    tunnelStatus = tunnelStatus,
                    colors = colors,
                    animationsEnabled = animationsEnabled,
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
                    color = if (tunnelStatus == TunnelStatus.CONNECTED_NO_INTERNET) {
                        colors.warningAmber
                    } else {
                        colors.textSecondary
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
        }

        // 4. Strictly 3-Column Data Usage Panel: UPLOAD | DOWNLOAD | USED
        item {
            ThreeColumnDataPanel(
                metrics = trafficMetrics,
                colors = colors
            )
        }

        // 5. Public Server OR Private Server configuration panel
        item {
            AnimatedContent(
                targetState = selectedCategory,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "serverCategoryPanel"
            ) { category ->
                when (category) {
                    ServerCategory.PUBLIC -> PublicServerPanel(
                        colors = colors,
                        selectedMode = selectedPublicMode,
                        selectedServerId = selectedPublicServerId,
                        torNodes = torNodes,
                        wireGuardServers = wireGuardServers,
                        onSelectMode = onSelectPublicMode,
                        onSelectServer = onSelectPublicServer,
                        onProbe = onProbePublicServers
                    )
                    ServerCategory.PRIVATE -> PrivateServerPanel(
                        colors = colors,
                        profiles = openVpnProfiles,
                        credentialStatus = credentialStatus,
                        isProbing = isProbingPrivate,
                        onToggleProfile = onToggleOpenVpnProfile,
                        onSelectAll = onSelectAllOpenVpn,
                        onClearSelection = onClearOpenVpnSelection,
                        onProbe = onProbePrivateServers,
                        onPickOvpnFile = onPickOvpnFile,
                        onDeleteCustomOvpn = onDeleteCustomOvpn,
                        onOpenCredentialDialog = { showCredentialDialog = true },
                        onPickCredentialFile = onPickCredentialFile
                    )
                }
            }
        }
    }

    if (showCredentialDialog) {
        OpenVpnCredentialDialog(
            colors = colors,
            credentialStatus = credentialStatus,
            onDismiss = { showCredentialDialog = false },
            onPickCredentialFile = {
                showCredentialDialog = false
                onPickCredentialFile()
            },
            onSave = { user, pass ->
                onSaveCredentials(user, pass)
                showCredentialDialog = false
            },
            onClear = {
                onClearCredentials()
                showCredentialDialog = false
            }
        )
    }
}

@Composable
private fun ServerNav3dButton(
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
                .padding(horizontal = 12.dp, vertical = 11.dp),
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
                    fontSize = 12.sp,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PublicServerPanel(
    colors: Ultra3dThemeColors,
    selectedMode: PublicServerMode,
    selectedServerId: String?,
    torNodes: List<VpnServerProfile>,
    wireGuardServers: List<VpnServerProfile>,
    onSelectMode: (PublicServerMode) -> Unit,
    onSelectServer: (String) -> Unit,
    onProbe: () -> Unit
) {
    Metallic3dPanel(colors = colors, cornerRadius = 16.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "PUBLIC SERVER ROUTING",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = selectedMode.subtitle,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = colors.textSecondary
                    )
                }
                TextButton(onClick = onProbe) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Measure latency",
                        tint = colors.accentGlow,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("PROBE", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.accentGlow)
                }
            }

            // 6 Public Modes: Tor | WireGuard | Fastest | Global | Stable | Auto Select
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PublicServerMode.entries.forEach { mode ->
                    val active = mode == selectedMode
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (active) colors.accent.copy(alpha = 0.24f)
                                else colors.panelBottom.copy(alpha = 0.85f)
                            )
                            .border(
                                width = 1.dp,
                                color = if (active) colors.borderGlow else colors.borderGlow.copy(alpha = 0.28f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectMode(mode) }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = mode.label,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = if (active) colors.textPrimary else colors.textSecondary
                        )
                    }
                }
            }

            // Show relevant Public nodes for selected mode
            val visibleNodes = when (selectedMode) {
                PublicServerMode.TOR -> torNodes
                PublicServerMode.WIREGUARD -> wireGuardServers
                else -> wireGuardServers + torNodes
            }

            if (selectedMode == PublicServerMode.WIREGUARD && wireGuardServers.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.panelBottom.copy(alpha = 0.8f))
                        .border(1.dp, colors.warningAmber.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "No WireGuard peer configured yet. Import a real .conf profile, scan a WireGuard QR code in More, or sync a deployed Cloudflare Worker + Node Agent. Fake WireGuard endpoints are intentionally excluded.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            } else {
                visibleNodes.forEach { node ->
                    val isSelected = node.id == selectedServerId
                    val isTor = node.isOpenSourceTor()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        if (isSelected) colors.accentDim else colors.panelBottom,
                                        colors.panelShadow.copy(alpha = 0.85f)
                                    )
                                )
                            )
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) colors.borderGlow else colors.borderGlow.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectServer(node.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(text = countryCodeToFlag(node.countryCode), fontSize = 18.sp)
                            Column {
                                Text(
                                    text = node.name,
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isTor) "TOR ONION + TUN2SOCKS" else "WG • ${node.endpoint}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = if (node.latencyMs > 0L) "${node.latencyMs} ms" else "READY",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = if (node.latencyMs in 1..250) colors.accentGlow else colors.textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivateServerPanel(
    colors: Ultra3dThemeColors,
    profiles: List<OpenVpnProfileItem>,
    credentialStatus: OpenVpnCredentialStatus,
    isProbing: Boolean,
    onToggleProfile: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onProbe: () -> Unit,
    onPickOvpnFile: () -> Unit,
    onDeleteCustomOvpn: (String) -> Unit,
    onOpenCredentialDialog: () -> Unit,
    onPickCredentialFile: () -> Unit
) {
    val selectedCount = profiles.count { it.isSelected }

    Metallic3dPanel(colors = colors, cornerRadius = 16.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header + Selected count
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PRIVATE SERVER (.OVPN FAILOVER)",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Selected: $selectedCount of ${profiles.size} • OpenVPN 3 Native",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = colors.accentGlow
                    )
                }
                OutlinedButton(
                    onClick = onPickOvpnFile,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, colors.borderGlow)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = colors.accentGlow, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(".OVPN", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.textPrimary)
                }
            }

            // Keystore Credential Status Card (never shows password)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.panelBottom)
                    .border(
                        width = 1.dp,
                        color = if (credentialStatus.hasCredentials) colors.borderGlow.copy(alpha = 0.5f)
                        else colors.warningAmber,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Key,
                        contentDescription = "Credentials",
                        tint = if (credentialStatus.hasCredentials) colors.accentGlow else colors.warningAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = if (credentialStatus.hasCredentials) {
                                "Keystore Creds: ${credentialStatus.maskedUsername}"
                            } else {
                                "OpenVPN Credentials Required"
                            },
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = colors.textPrimary
                        )
                        Text(
                            text = if (credentialStatus.hasCredentials) {
                                "Encrypted in Android Keystore"
                            } else {
                                "Import openbook id pass.txt or enter credentials"
                            },
                            fontSize = 10.sp,
                            color = colors.textSecondary
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onPickCredentialFile) {
                        Icon(Icons.Filled.UploadFile, contentDescription = "Import file", tint = colors.accentGlow, modifier = Modifier.size(16.dp))
                    }
                    TextButton(onClick = onOpenCredentialDialog) {
                        Text("EDIT", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.accentGlow)
                    }
                }
            }

            // Toolbar: Select All | Clear | Probe
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SmallActionChip("SELECT ALL", colors, onClick = onSelectAll, modifier = Modifier.weight(1f))
                SmallActionChip("CLEAR", colors, onClick = onClearSelection, modifier = Modifier.weight(1f))
                SmallActionChip(
                    if (isProbing) "PROBING..." else "CHECK",
                    colors,
                    onClick = onProbe,
                    modifier = Modifier.weight(1f)
                )
            }

            if (profiles.isEmpty()) {
                Text(
                    text = "No .ovpn profiles found. Tap +.OVPN to import a configuration file.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            } else {
                profiles.forEach { profile ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (profile.isSelected) colors.accentDim.copy(alpha = 0.6f)
                                else colors.panelBottom.copy(alpha = 0.9f)
                            )
                            .border(
                                width = if (profile.isSelected) 1.5.dp else 1.dp,
                                color = if (profile.isSelected) colors.borderGlow else colors.borderGlow.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable(enabled = profile.parseError == null) {
                                onToggleProfile(profile.id)
                            }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (profile.isSelected) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                            contentDescription = "Select ${profile.name}",
                            tint = if (profile.isSelected) colors.accentGlow else colors.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(text = countryCodeToFlag(profile.countryCode), fontSize = 18.sp)
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = profile.name,
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${profile.fileName} • ${profile.proto} ${profile.remotePort} • ${profile.cipher}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (profile.parseError != null || profile.certExpiredWarning != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = colors.warningAmber,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = profile.parseError ?: profile.certExpiredWarning.orEmpty(),
                                        fontSize = 9.5.sp,
                                        color = colors.warningAmber,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = when {
                                    profile.parseError != null -> "INVALID"
                                    profile.isAvailable && profile.latencyMs > 0L -> "${profile.latencyMs}ms"
                                    profile.isAvailable -> "REACHABLE"
                                    else -> "OFFLINE"
                                },
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = if (profile.isAvailable) colors.accentGlow else colors.textSecondary
                            )
                            if (!profile.isBundled) {
                                IconButton(
                                    onClick = { onDeleteCustomOvpn(profile.id) },
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Delete custom profile",
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallActionChip(
    label: String,
    colors: Ultra3dThemeColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.panelBottom)
            .border(1.dp, colors.borderGlow.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 10.5.sp,
            color = colors.accentGlow,
            maxLines = 1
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
                    border = androidx.compose.foundation.BorderStroke(1.dp, colors.borderGlow)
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
                Text("Save", color = Color.Black, fontWeight = FontWeight.Bold)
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
