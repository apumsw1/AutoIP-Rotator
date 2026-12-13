package com.example.autoiprotator.ui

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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.autoiprotator.data.OpenVpnCredentialStatus
import com.example.autoiprotator.model.OpenVpnProfileItem
import com.example.autoiprotator.model.ServerCategory
import com.example.autoiprotator.model.VpnServerProfile
import com.example.autoiprotator.model.countryCodeToFlag
import com.example.autoiprotator.ui.components.Metallic3dPanel
import com.example.autoiprotator.ui.theme.JetBrainsMonoFontFamily
import com.example.autoiprotator.ui.theme.SpaceGroteskFontFamily
import com.example.autoiprotator.ui.theme.Ultra3dThemeColors

private enum class ServerFilterTab(val label: String) {
    ALL("All"),
    TOR("Tor"),
    WIREGUARD("WireGuard"),
    OPENVPN(".ovpn")
}

@Composable
fun ServersScreen(
    colors: Ultra3dThemeColors,
    selectedCategory: ServerCategory,
    selectedPublicServerId: String?,
    activeServerLabel: String?,
    torNodes: List<VpnServerProfile>,
    wireGuardServers: List<VpnServerProfile>,
    openVpnProfiles: List<OpenVpnProfileItem>,
    credentialStatus: OpenVpnCredentialStatus,
    isRefreshing: Boolean,
    onRefreshServers: () -> Unit,
    onSelectPublicServer: (String) -> Unit,
    onSelectCategory: (ServerCategory) -> Unit,
    onToggleOpenVpnProfile: (String) -> Unit,
    onSelectAllOpenVpn: () -> Unit,
    onClearOpenVpnSelection: () -> Unit,
    onPickOvpnFile: () -> Unit,
    onDeleteCustomOvpn: (String) -> Unit,
    onPickCredentialFile: () -> Unit,
    onSaveCredentials: (String, String) -> Unit,
    onClearCredentials: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var filterTab by remember { mutableStateOf(ServerFilterTab.ALL) }
    var showCredDialog by remember { mutableStateOf(false) }

    val q = searchQuery.trim().lowercase()

    val filteredTor = remember(torNodes, q) {
        torNodes.filter {
            q.isEmpty() ||
                it.name.lowercase().contains(q) ||
                it.countryName.lowercase().contains(q) ||
                it.countryCode.lowercase().contains(q) ||
                it.city.lowercase().contains(q)
        }
    }

    val filteredWg = remember(wireGuardServers, q) {
        wireGuardServers.filter {
            q.isEmpty() ||
                it.name.lowercase().contains(q) ||
                it.countryName.lowercase().contains(q) ||
                it.countryCode.lowercase().contains(q) ||
                it.city.lowercase().contains(q) ||
                it.endpoint.lowercase().contains(q)
        }
    }

    val filteredOvpn = remember(openVpnProfiles, q) {
        openVpnProfiles.filter {
            q.isEmpty() ||
                it.name.lowercase().contains(q) ||
                it.fileName.lowercase().contains(q) ||
                it.countryName.lowercase().contains(q) ||
                it.countryCode.lowercase().contains(q) ||
                it.remoteHost.lowercase().contains(q)
        }
    }

    val currentSelectionSummary = when {
        !activeServerLabel.isNullOrBlank() -> "Active: $activeServerLabel"
        selectedCategory == ServerCategory.PRIVATE -> {
            val count = openVpnProfiles.count { it.isSelected }
            if (count == 0) "OpenVPN: None selected" else "OpenVPN Failover Pool ($count selected)"
        }
        else -> {
            val match = (torNodes + wireGuardServers).firstOrNull { it.id == selectedPublicServerId }
            match?.let { "${countryCodeToFlag(it.countryCode)} ${it.name} (${it.countryName})" }
                ?: "No server selected"
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header + Refresh
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "SERVER SELECTION",
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    letterSpacing = 1.2.sp,
                    color = colors.textPrimary
                )
                Text(
                    text = currentSelectionSummary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.5.sp,
                    color = colors.accentGlow,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Metallic3dPanel(colors = colors, cornerRadius = 12.dp) {
                TextButton(onClick = onRefreshServers, enabled = !isRefreshing) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh servers",
                        tint = colors.accentGlow,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isRefreshing) "PROBING..." else "REFRESH",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.5.sp,
                        color = colors.textPrimary
                    )
                }
            }
        }

        // Search input + protocol filter
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search country, city, endpoint, or .ovpn...") },
                leadingIcon = {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = colors.accentGlow)
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accentGlow,
                    unfocusedBorderColor = colors.borderGlow.copy(alpha = 0.4f),
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary,
                    focusedPlaceholderColor = colors.textSecondary,
                    unfocusedPlaceholderColor = colors.textSecondary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ServerFilterTab.entries.forEach { tab ->
                    val active = filterTab == tab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) colors.accent.copy(alpha = 0.28f) else colors.panelBottom)
                            .border(
                                width = 1.dp,
                                color = if (active) colors.borderGlow else colors.borderGlow.copy(alpha = 0.28f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { filterTab = tab }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.label,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.5.sp,
                            color = if (active) colors.textPrimary else colors.textSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // WireGuard configured peers (real profiles only; never invented)
            if (filterTab == ServerFilterTab.ALL || filterTab == ServerFilterTab.WIREGUARD) {
                item {
                    SectionLabelRow(
                        title = "WIREGUARD NODES (${filteredWg.size})",
                        subtitle = "Configured .conf / QR / Cloudflare Worker peers",
                        colors = colors
                    )
                }
                if (filteredWg.isEmpty()) {
                    item {
                        Metallic3dPanel(colors = colors, cornerRadius = 14.dp) {
                            Text(
                                text = "No WireGuard server configured. Add a real .conf, scan QR, or sync your Cloudflare Worker in the More tab. No dummy servers are shown.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                } else {
                    items(filteredWg, key = { it.id }) { wg ->
                        val selected = selectedCategory == ServerCategory.PUBLIC && selectedPublicServerId == wg.id
                        PublicServerCard(
                            profile = wg,
                            protocolBadge = "WIREGUARD",
                            locationText = listOf(wg.city, wg.countryName).filter { it.isNotBlank() }.joinToString(", "),
                            selected = selected,
                            colors = colors,
                            onClick = { onSelectPublicServer(wg.id) }
                        )
                    }
                }
            }

            // Tor Onion Circuit Nodes
            if (filterTab == ServerFilterTab.ALL || filterTab == ServerFilterTab.TOR) {
                item {
                    SectionLabelRow(
                        title = "TOR ONION EXIT PREFERENCES (${filteredTor.size})",
                        subtitle = "Real Guardian Project Tor daemon + tun2socks",
                        colors = colors
                    )
                }
                items(filteredTor, key = { it.id }) { node ->
                    val selected = selectedCategory == ServerCategory.PUBLIC && selectedPublicServerId == node.id
                    PublicServerCard(
                        profile = node,
                        protocolBadge = "TOR ONION",
                        locationText = listOf(node.city, node.countryName).filter { it.isNotBlank() }.joinToString(", "),
                        selected = selected,
                        colors = colors,
                        onClick = { onSelectPublicServer(node.id) }
                    )
                }
            }

            // OpenVPN Private .ovpn Profiles
            if (filterTab == ServerFilterTab.ALL || filterTab == ServerFilterTab.OPENVPN) {
                item {
                    Metallic3dPanel(colors = colors, cornerRadius = 14.dp) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "OPENVPN PROFILES (.OVPN)",
                                        fontFamily = SpaceGroteskFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "${openVpnProfiles.count { it.isSelected }} of ${openVpnProfiles.size} selected for failover/rotation",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = colors.accentGlow
                                    )
                                }
                                OutlinedButton(
                                    onClick = onPickOvpnFile,
                                    border = BorderStroke(1.dp, colors.borderGlow),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, tint = colors.accentGlow, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(".OVPN", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.5.sp, color = colors.textPrimary)
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.panelBottom)
                                    .border(
                                        1.dp,
                                        if (credentialStatus.hasCredentials) colors.borderGlow.copy(alpha = 0.45f) else colors.warningAmber,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Key,
                                        contentDescription = null,
                                        tint = if (credentialStatus.hasCredentials) colors.accentGlow else colors.warningAmber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (credentialStatus.hasCredentials) {
                                            "Keystore Creds: ${credentialStatus.maskedUsername}"
                                        } else {
                                            "OpenVPN Auth Required"
                                        },
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.5.sp,
                                        color = colors.textPrimary
                                    )
                                }
                                Row {
                                    TextButton(onClick = onPickCredentialFile) {
                                        Icon(Icons.Filled.UploadFile, contentDescription = "Import file", tint = colors.accentGlow, modifier = Modifier.size(15.dp))
                                    }
                                    TextButton(onClick = { showCredDialog = true }) {
                                        Text("EDIT", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.5.sp, color = colors.accentGlow)
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MiniFilterBtn("SELECT ALL", colors, { onSelectCategory(ServerCategory.PRIVATE); onSelectAllOpenVpn() }, Modifier.weight(1f))
                                MiniFilterBtn("CLEAR", colors, onClearOpenVpnSelection, Modifier.weight(1f))
                                MiniFilterBtn("USE OVPN", colors, { onSelectCategory(ServerCategory.PRIVATE) }, Modifier.weight(1f))
                            }
                        }
                    }
                }

                items(filteredOvpn, key = { it.id }) { profile ->
                    OpenVpnServerCard(
                        profile = profile,
                        colors = colors,
                        onToggle = { onToggleOpenVpnProfile(profile.id) },
                        onDelete = { onDeleteCustomOvpn(profile.id) }
                    )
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
private fun SectionLabelRow(title: String, subtitle: String, colors: Ultra3dThemeColors) {
    Column(modifier = Modifier.padding(top = 4.dp)) {
        Text(
            text = title,
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 12.5.sp,
            letterSpacing = 0.8.sp,
            color = colors.accentGlow
        )
        Text(
            text = subtitle,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 10.sp,
            color = colors.textSecondary
        )
    }
}

@Composable
private fun PublicServerCard(
    profile: VpnServerProfile,
    protocolBadge: String,
    locationText: String,
    selected: Boolean,
    colors: Ultra3dThemeColors,
    onClick: () -> Unit
) {
    Metallic3dPanel(
        colors = colors,
        cornerRadius = 14.dp,
        highlighted = selected,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(text = countryCodeToFlag(profile.countryCode), fontSize = 20.sp)
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = profile.name,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (selected) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Selected",
                                tint = colors.accentGlow,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    Text(
                        text = "$locationText • $protocolBadge",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!profile.isOpenSourceTor() && profile.endpoint.isNotBlank()) {
                        Text(
                            text = profile.endpoint,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.5.sp,
                            color = colors.accentGlow,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                val available = profile.latencyMs > 0L
                Text(
                    text = if (available) "${profile.latencyMs} ms" else "—",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = if (available) colors.accentGlow else colors.textSecondary
                )
                Text(
                    text = if (available) "REACHABLE" else if (profile.isOpenSourceTor()) "TOR CIRCUIT" else "UNPROBED",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp,
                    color = colors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun OpenVpnServerCard(
    profile: OpenVpnProfileItem,
    colors: Ultra3dThemeColors,
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    Metallic3dPanel(
        colors = colors,
        cornerRadius = 14.dp,
        highlighted = profile.isSelected,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = profile.parseError == null, onClick = onToggle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (profile.isSelected) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                contentDescription = "Select ${profile.name}",
                tint = if (profile.isSelected) colors.accentGlow else colors.textSecondary,
                modifier = Modifier.size(21.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(text = countryCodeToFlag(profile.countryCode), fontSize = 19.sp)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profile.name,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${profile.countryName} • ${profile.proto} ${profile.remoteHost}:${profile.remotePort}",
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
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = colors.warningAmber, modifier = Modifier.size(12.dp))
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
                        profile.isAvailable && profile.latencyMs > 0L -> "${profile.latencyMs} ms"
                        profile.isAvailable -> "REACHABLE"
                        else -> "OFFLINE"
                    },
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = if (profile.isAvailable) colors.accentGlow else colors.textSecondary
                )
                if (!profile.isBundled) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(22.dp)) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = colors.textSecondary, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniFilterBtn(
    label: String,
    colors: Ultra3dThemeColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(colors.panelBottom)
            .border(1.dp, colors.borderGlow.copy(alpha = 0.45f), RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 10.sp,
            color = colors.accentGlow,
            maxLines = 1
        )
    }
}
