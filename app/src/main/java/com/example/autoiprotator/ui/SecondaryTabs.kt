package com.example.autoiprotator.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.autoiprotator.GeneratedWireGuardKeys
import com.example.autoiprotator.model.AppSettings
import com.example.autoiprotator.model.IpVerificationInfo
import com.example.autoiprotator.model.LogLevel
import com.example.autoiprotator.model.TunnelProtocol
import com.example.autoiprotator.model.TunnelStatus
import com.example.autoiprotator.model.VpnLogEntry
import com.example.autoiprotator.ui.components.Metallic3dPanel
import com.example.autoiprotator.ui.theme.JetBrainsMonoFontFamily
import com.example.autoiprotator.ui.theme.SpaceGroteskFontFamily
import com.example.autoiprotator.ui.theme.Ultra3dThemeColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsTabView(
    colors: Ultra3dThemeColors,
    logs: List<VpnLogEntry>,
    onClearLogs: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "TUNNEL ENGINE LOGS",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = colors.textPrimary
            )
            TextButton(onClick = onClearLogs) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = null, tint = colors.accentGlow, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("CLEAR", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.accentGlow)
            }
        }

        Metallic3dPanel(colors = colors, cornerRadius = 16.dp, modifier = Modifier.weight(1f)) {
            if (logs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No logs recorded yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(logs, key = { it.id }) { entry ->
                        val levelColor = when (entry.level) {
                            LogLevel.OK -> colors.accentGlow
                            LogLevel.WARN -> colors.warningAmber
                            LogLevel.ERROR -> Color(0xFFFF4D6A)
                            LogLevel.INFO -> colors.textSecondary
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.panelBottom.copy(alpha = 0.75f))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = formatter.format(Date(entry.timestampMillis)),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = colors.textSecondary
                            )
                            Text(
                                text = "[${entry.level.tag}]",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = levelColor
                            )
                            Text(
                                text = "${entry.source}: ${entry.message}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InfoTabView(
    colors: Ultra3dThemeColors,
    tunnelStatus: TunnelStatus,
    activeProtocol: TunnelProtocol?,
    activeServerLabel: String?,
    settings: AppSettings,
    lastVerification: IpVerificationInfo?,
    manualVerification: IpVerificationInfo?,
    isVerifying: Boolean,
    onVerifyNow: () -> Unit
) {
    val activeInfo = manualVerification ?: lastVerification

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "TUNNEL DIAGNOSTICS & IP INFO",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = colors.textPrimary
            )
        }

        item {
            Metallic3dPanel(colors = colors, cornerRadius = 16.dp) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InfoRow("Tunnel State", tunnelStatus.name, colors)
                    InfoRow("Active Engine", activeProtocol?.displayName ?: "Idle", colors)
                    InfoRow("Preferred Protocol", settings.preferredProtocol.label, colors)
                    InfoRow("Active Node", activeServerLabel ?: "None", colors)
                    InfoRow("Kill Switch", if (settings.killSwitchEnabled) "Strict (setBlocking)" else "Standard", colors)
                    InfoRow("IPv6 Handling", settings.ipv6Handling.label, colors)
                    InfoRow("Custom DNS", settings.customDns, colors)
                }
            }
        }

        item {
            Metallic3dPanel(colors = colors, cornerRadius = 16.dp) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LIVE IP & DNS VERIFICATION",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = colors.textPrimary
                        )
                        Button(
                            onClick = onVerifyNow,
                            enabled = !isVerifying,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent)
                        ) {
                            Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isVerifying) "Checking..." else "Verify", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (activeInfo == null) {
                        Text(
                            text = "Tap Verify to query real DNS resolution and HTTPS public IP telemetry through your active interface.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    } else {
                        InfoRow("Public IP", activeInfo.ip, colors)
                        InfoRow("Country", "${activeInfo.countryName} (${activeInfo.countryCode})", colors)
                        InfoRow("City / ISP", "${activeInfo.city} • ${activeInfo.isp}", colors)
                        InfoRow("DNS Status", if (activeInfo.dnsResolved) "Resolved (${activeInfo.dnsLatencyMs} ms)" else "Failed", colors)
                        InfoRow("Source", activeInfo.source, colors)
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, colors: Ultra3dThemeColors) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            color = colors.textSecondary
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            color = colors.textPrimary,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun AboutTabView(colors: Ultra3dThemeColors) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "ABOUT ULTRA VPN",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = colors.textPrimary
            )
        }
        item {
            Metallic3dPanel(colors = colors, cornerRadius = 16.dp) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "ULTRA VPN v3.0.0",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = colors.accentGlow
                    )
                    Text(
                        text = "Native Kotlin & Jetpack Compose Android VPN client featuring three native engines:\n" +
                            "• OpenVPN 3 Native C++ Engine (Private .ovpn failover)\n" +
                            "• WireGuard GoBackend Kernel-Grade UDP Tunnel\n" +
                            "• Tor Onion Network + Local tun2socks Packet Bridge",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textPrimary
                    )
                }
            }
        }
        item {
            Metallic3dPanel(colors = colors, cornerRadius = 16.dp) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "SECURITY NOTICE",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = colors.warningAmber
                    )
                    Text(
                        text = "OpenVPN credentials imported into ULTRA VPN are stored using Android Keystore (AES-256-GCM EncryptedSharedPreferences) and never embedded in APK assets or logged.\n\n" +
                            "If your repository contains plaintext credentials in config/openbook id pass.txt, rotate those credentials on your VPN provider or remove the file from Git history before publishing.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
fun MoreTabView(
    colors: Ultra3dThemeColors,
    initialWorkerUrl: String,
    onOpenQrScanner: () -> Unit,
    onImportWireGuardConf: (rawText: String, name: String, countryCode: String) -> Unit,
    onGenerateKeys: () -> GeneratedWireGuardKeys,
    onCheckWorkerHealth: (String) -> Unit,
    onSyncWorkerServers: (String, String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var wgName by remember { mutableStateOf("") }
    var wgCountry by remember { mutableStateOf("US") }
    var wgConfText by remember { mutableStateOf("") }
    var generatedKeys by remember { mutableStateOf<GeneratedWireGuardKeys?>(null) }
    var workerUrl by remember(initialWorkerUrl) { mutableStateOf(initialWorkerUrl) }
    var workerToken by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "WIREGUARD TOOLS & WORKER API",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = colors.textPrimary
            )
        }

        // Import WireGuard Config or Scan QR
        item {
            Metallic3dPanel(colors = colors, cornerRadius = 16.dp) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ADD WIREGUARD SERVER",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = colors.textPrimary
                        )
                        OutlinedButton(
                            onClick = onOpenQrScanner,
                            border = BorderStroke(1.dp, colors.borderGlow)
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = null, tint = colors.accentGlow, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("SCAN QR", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.accentGlow)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = wgName,
                            onValueChange = { wgName = it },
                            label = { Text("Server Label") },
                            singleLine = true,
                            colors = textFieldColors(colors),
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = wgCountry,
                            onValueChange = { wgCountry = it.take(2).uppercase(Locale.US) },
                            label = { Text("CC") },
                            singleLine = true,
                            colors = textFieldColors(colors),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = wgConfText,
                        onValueChange = { wgConfText = it },
                        label = { Text("Paste [Interface] / [Peer] .conf") },
                        minLines = 4,
                        maxLines = 8,
                        colors = textFieldColors(colors),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onImportWireGuardConf(
                                wgConfText,
                                wgName.ifBlank { "WireGuard Node" },
                                wgCountry.ifBlank { "XX" }
                            )
                            wgConfText = ""
                        },
                        enabled = wgConfText.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Import WireGuard Config", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Curve25519 Key Generator
        item {
            Metallic3dPanel(colors = colors, cornerRadius = 16.dp) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CURVE25519 KEYPAIR GENERATOR",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = colors.textPrimary
                        )
                        OutlinedButton(
                            onClick = { generatedKeys = onGenerateKeys() },
                            border = BorderStroke(1.dp, colors.borderGlow)
                        ) {
                            Icon(Icons.Filled.Key, contentDescription = null, tint = colors.accentGlow, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("GENERATE", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.accentGlow)
                        }
                    }

                    generatedKeys?.let { keys ->
                        KeyLine("Public Key", keys.publicKey, colors) {
                            clipboard.setText(AnnotatedString(keys.publicKey))
                        }
                        KeyLine("Private Key", "******** (tap Copy)", colors) {
                            clipboard.setText(AnnotatedString(keys.privateKey))
                        }
                    }
                }
            }
        }

        // Cloudflare Worker Management API
        item {
            Metallic3dPanel(colors = colors, cornerRadius = 16.dp) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "CLOUDFLARE WORKER API",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Control plane only: syncs real WireGuard nodes provisioned via your Cloudflare Worker + Node Agent.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                    OutlinedTextField(
                        value = workerUrl,
                        onValueChange = { workerUrl = it },
                        label = { Text("Worker HTTPS URL") },
                        singleLine = true,
                        colors = textFieldColors(colors),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = workerToken,
                        onValueChange = { workerToken = it },
                        label = { Text("Bearer Token (optional)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = textFieldColors(colors),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onCheckWorkerHealth(workerUrl) },
                            enabled = workerUrl.isNotBlank(),
                            border = BorderStroke(1.dp, colors.borderGlow),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("HEALTH", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.accentGlow)
                        }
                        Button(
                            onClick = { onSyncWorkerServers(workerUrl, workerToken) },
                            enabled = workerUrl.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.CloudSync, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("SYNC NODES", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // About & Security Summary
        item {
            Metallic3dPanel(colors = colors, cornerRadius = 16.dp) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "ABOUT ULTRA VPN v3.0.0",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = colors.accentGlow
                    )
                    Text(
                        text = "Native Android VPN with OpenVPN 3 C++ Core, WireGuard GoBackend, Tor + tun2socks, IPv6 leak blocking, Keystore AES-256-GCM credentials, and automatic IP rotation.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyLine(
    label: String,
    value: String,
    colors: Ultra3dThemeColors,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.panelBottom)
            .border(1.dp, colors.borderGlow.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = colors.accentGlow)
            Text(value, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = colors.textPrimary)
        }
        TextButton(onClick = onCopy) {
            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy", tint = colors.accentGlow, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun textFieldColors(colors: Ultra3dThemeColors) = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = colors.accentGlow,
    unfocusedBorderColor = colors.borderGlow.copy(alpha = 0.4f),
    focusedTextColor = colors.textPrimary,
    unfocusedTextColor = colors.textPrimary,
    focusedLabelColor = colors.accentGlow,
    unfocusedLabelColor = colors.textSecondary
)
