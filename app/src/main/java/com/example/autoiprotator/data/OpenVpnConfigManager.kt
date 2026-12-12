package com.example.autoiprotator.data

import android.content.Context
import com.example.autoiprotator.model.OpenVpnProfileItem
import com.example.autoiprotator.model.countryNameFromCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Date
import java.util.Locale

class OpenVpnConfigManager(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val customDir = File(appContext.filesDir, CUSTOM_OVPN_DIR).apply { mkdirs() }

    private val _profiles = MutableStateFlow<List<OpenVpnProfileItem>>(emptyList())
    val profiles: StateFlow<List<OpenVpnProfileItem>> = _profiles.asStateFlow()

    init {
        reloadProfiles()
    }

    @Synchronized
    fun reloadProfiles() {
        val selectedIds = getSelectedIds()
        val prevLatencies = _profiles.value.associate { it.id to it.latencyMs }
        val loaded = mutableListOf<OpenVpnProfileItem>()

        // 1. Automatically load bundled .ovpn profiles synced from repository config/
        val assetFiles = runCatching {
            appContext.assets.list(ASSET_OVPN_DIR)?.filter { it.endsWith(".ovpn", ignoreCase = true) }
                ?: emptyList()
        }.getOrDefault(emptyList())

        for (fileName in assetFiles.sorted()) {
            val raw = runCatching {
                appContext.assets.open("$ASSET_OVPN_DIR/$fileName").bufferedReader().use { it.readText() }
            }.getOrNull() ?: continue
            val id = "bundled_$fileName"
            val parsed = parseOvpnProfile(
                id = id,
                fileName = fileName,
                rawConfig = raw,
                isBundled = true,
                isSelected = selectedIds.contains(id)
            ).copy(latencyMs = prevLatencies[id] ?: -1L)
            loaded.add(parsed)
        }

        // 2. Load user-imported .ovpn profiles from private internal storage
        val customFiles = customDir.listFiles { f -> f.isFile && f.name.endsWith(".ovpn", true) }
            ?.sortedBy { it.name }
            .orEmpty()
        for (file in customFiles) {
            val raw = runCatching { file.readText() }.getOrNull() ?: continue
            val id = "custom_${file.name}"
            val parsed = parseOvpnProfile(
                id = id,
                fileName = file.name,
                rawConfig = raw,
                isBundled = false,
                isSelected = selectedIds.contains(id)
            ).copy(latencyMs = prevLatencies[id] ?: -1L)
            loaded.add(parsed)
        }

        // Default selection on first launch: select valid bundled profiles if user never cleared
        if (selectedIds.isEmpty() && !prefs.getBoolean(KEY_SELECTION_INITIALIZED, false) && loaded.isNotEmpty()) {
            val firstValidId = loaded.firstOrNull { it.parseError == null }?.id
            if (firstValidId != null) {
                prefs.edit()
                    .putStringSet(KEY_SELECTED_IDS, setOf(firstValidId))
                    .putBoolean(KEY_SELECTION_INITIALIZED, true)
                    .apply()
                _profiles.value = loaded.map { it.copy(isSelected = it.id == firstValidId) }
                return
            }
        }

        _profiles.value = loaded
    }

    fun toggleSelection(profileId: String) {
        val current = getSelectedIds().toMutableSet()
        if (current.contains(profileId)) {
            current.remove(profileId)
        } else {
            current.add(profileId)
        }
        saveSelectedIds(current)
    }

    fun selectAll() {
        val allValid = _profiles.value.filter { it.parseError == null }.map { it.id }.toSet()
        saveSelectedIds(allValid)
    }

    fun clearSelection() {
        saveSelectedIds(emptySet())
    }

    fun importProfile(fileName: String, rawContent: String): Result<OpenVpnProfileItem> = runCatching {
        val safeName = fileName.trim()
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .let { if (it.endsWith(".ovpn", ignoreCase = true)) it else "$it.ovpn" }
            .ifBlank { "imported_${System.currentTimeMillis()}.ovpn" }
        val preview = parseOvpnProfile(
            id = "custom_$safeName",
            fileName = safeName,
            rawConfig = rawContent,
            isBundled = false,
            isSelected = true
        )
        require(preview.parseError == null) {
            preview.parseError ?: "Invalid OpenVPN configuration."
        }
        File(customDir, safeName).writeText(rawContent)
        val selected = getSelectedIds().toMutableSet()
        selected.add(preview.id)
        saveSelectedIds(selected)
        reloadProfiles()
        _profiles.value.first { it.id == preview.id }
    }

    fun deleteCustomProfile(profileId: String) {
        val target = _profiles.value.firstOrNull { it.id == profileId && !it.isBundled } ?: return
        File(customDir, target.fileName).delete()
        val selected = getSelectedIds().toMutableSet()
        selected.remove(profileId)
        saveSelectedIds(selected)
        reloadProfiles()
    }

    fun getSelectedProfilesForFailover(): List<OpenVpnProfileItem> =
        _profiles.value.filter { it.isSelected && it.parseError == null }

    suspend fun probeAllAvailability(): Unit = withContext(Dispatchers.IO) {
        val current = _profiles.value
        if (current.isEmpty()) return@withContext
        val results = coroutineScope {
            current.map { item ->
                async {
                    if (item.parseError != null) {
                        item.id to (-1L to false)
                    } else {
                        val rtt = probeEndpoint(item.remoteHost, item.remotePort, item.proto)
                        item.id to (rtt to (rtt > 0L))
                    }
                }
            }.awaitAll().toMap()
        }
        _profiles.value = _profiles.value.map { item ->
            val res = results[item.id]
            if (res != null) {
                item.copy(latencyMs = res.first, isAvailable = res.second)
            } else {
                item
            }
        }
    }

    private fun probeEndpoint(host: String, port: Int, proto: String): Long {
        if (host.isBlank() || port !in 1..65535) return -1L
        return try {
            val addr = InetAddress.getByName(host)
            if (proto.equals("tcp", ignoreCase = true) || proto.equals("tcp-client", ignoreCase = true)) {
                val startNs = System.nanoTime()
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(addr, port), 2200)
                }
                ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            } else {
                // UDP endpoints cannot prove handshake via TCP; verify DNS resolution + socket route
                val startNs = System.nanoTime()
                DatagramSocket().use { udp ->
                    udp.connect(addr, port)
                }
                ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            }
        } catch (_: Exception) {
            -1L
        }
    }

    private fun getSelectedIds(): Set<String> =
        prefs.getStringSet(KEY_SELECTED_IDS, emptySet())?.toSet() ?: emptySet()

    private fun saveSelectedIds(ids: Set<String>) {
        prefs.edit()
            .putStringSet(KEY_SELECTED_IDS, ids)
            .putBoolean(KEY_SELECTION_INITIALIZED, true)
            .apply()
        _profiles.value = _profiles.value.map { it.copy(isSelected = ids.contains(it.id)) }
    }

    companion object {
        private const val PREFS_NAME = "ultra_vpn_ovpn_selection"
        private const val KEY_SELECTED_IDS = "selected_ovpn_ids"
        private const val KEY_SELECTION_INITIALIZED = "selection_initialized"
        private const val ASSET_OVPN_DIR = "ovpn"
        private const val CUSTOM_OVPN_DIR = "ovpn_profiles"

        private val KNOWN_SUPPORTED_DIRECTIVES = setOf(
            "client", "tls-client", "dev", "dev-type", "proto", "remote",
            "resolv-retry", "nobind", "persist-key", "persist-tun", "auth-user-pass",
            "verb", "mute", "cipher", "data-ciphers", "data-ciphers-fallback", "auth",
            "fast-io", "pull", "route-delay", "redirect-gateway", "route", "route-nopull",
            "dhcp-option", "keepalive", "ping", "ping-restart", "ping-exit", "tun-mtu",
            "mssfix", "fragment", "comp-lzo", "compress", "allow-compression",
            "remote-cert-tls", "ns-cert-type", "verify-x509-name", "key-direction",
            "reneg-sec", "hand-window", "connect-timeout", "setenv", "push-peer-info",
            "explicit-exit-notify", "auth-nocache", "float", "sndbuf", "rcvbuf",
            "txqueuelen", "script-security", "mute-replay-warnings"
        )

        fun parseOvpnProfile(
            id: String,
            fileName: String,
            rawConfig: String,
            isBundled: Boolean,
            isSelected: Boolean
        ): OpenVpnProfileItem {
            val trimmed = rawConfig.trim()
            if (trimmed.isBlank()) {
                return OpenVpnProfileItem(
                    id = id,
                    name = fileName.removeSuffix(".ovpn"),
                    fileName = fileName,
                    countryCode = "XX",
                    countryName = "Unknown",
                    remoteHost = "",
                    remotePort = 0,
                    proto = "tcp",
                    cipher = "",
                    auth = "",
                    requiresAuth = false,
                    hasCaCert = false,
                    hasClientCert = false,
                    hasClientKey = false,
                    hasTlsAuth = false,
                    parseError = "Configuration file is empty.",
                    rawConfig = rawConfig,
                    isSelected = isSelected,
                    isBundled = isBundled
                )
            }

            var remoteHost = ""
            var remotePort = 1194
            var proto = "udp"
            var cipher = "AES-256-GCM"
            var auth = "SHA256"
            var requiresAuth = false
            val unsupported = mutableListOf<String>()

            var inBlockTag: String? = null
            val blockBuffers = mutableMapOf<String, StringBuilder>()

            for (rawLine in trimmed.lines()) {
                val clean = rawLine.trim()
                if (clean.isEmpty() || clean.startsWith("#") || clean.startsWith(";")) continue

                if (inBlockTag == null && clean.startsWith("<") && clean.endsWith(">") && !clean.startsWith("</")) {
                    val tag = clean.removePrefix("<").removeSuffix(">").lowercase(Locale.US)
                    inBlockTag = tag
                    blockBuffers[tag] = StringBuilder()
                    continue
                }
                if (inBlockTag != null) {
                    if (clean.equals("</$inBlockTag>", ignoreCase = true)) {
                        inBlockTag = null
                    } else {
                        blockBuffers[inBlockTag]?.appendLine(rawLine)
                    }
                    continue
                }

                val parts = clean.split(Regex("\\s+"))
                val directive = parts.first().lowercase(Locale.US)
                if (!KNOWN_SUPPORTED_DIRECTIVES.contains(directive)) {
                    unsupported.add(directive)
                }
                when (directive) {
                    "remote" -> {
                        remoteHost = parts.getOrNull(1).orEmpty()
                        remotePort = parts.getOrNull(2)?.toIntOrNull() ?: 1194
                        val remoteProto = parts.getOrNull(3)
                        if (!remoteProto.isNullOrBlank()) proto = remoteProto.lowercase(Locale.US)
                    }
                    "proto" -> {
                        proto = parts.getOrNull(1)?.lowercase(Locale.US) ?: proto
                    }
                    "cipher" -> {
                        cipher = parts.getOrNull(1) ?: cipher
                    }
                    "data-ciphers" -> {
                        cipher = parts.getOrNull(1) ?: cipher
                    }
                    "auth" -> {
                        auth = parts.getOrNull(1) ?: auth
                    }
                    "auth-user-pass" -> {
                        requiresAuth = true
                    }
                }
            }

            val caPem = blockBuffers["ca"]?.toString().orEmpty()
            val certPem = blockBuffers["cert"]?.toString().orEmpty()
            val keyPem = blockBuffers["key"]?.toString().orEmpty()
            val hasCa = caPem.contains("BEGIN CERTIFICATE")
            val hasCert = certPem.contains("BEGIN CERTIFICATE")
            val hasKey = keyPem.contains("BEGIN") && keyPem.contains("PRIVATE KEY")
            val hasTlsAuth = blockBuffers.containsKey("tls-auth") || blockBuffers.containsKey("tls-crypt")

            val certWarning = listOfNotNull(
                checkCertificateExpiry("CA", caPem),
                checkCertificateExpiry("Client", certPem)
            ).joinToString("; ").ifBlank { null }

            val parseError = when {
                remoteHost.isBlank() -> "Missing 'remote' directive."
                remotePort !in 1..65535 -> "Invalid remote port: $remotePort"
                !hasCa && !trimmed.contains("ca ", ignoreCase = true) -> "Missing CA certificate (<ca>)."
                else -> null
            }

            val countryCode = detectCountryFromName(fileName, remoteHost)
            val displayName = formatServerName(fileName, countryCode)

            return OpenVpnProfileItem(
                id = id,
                name = displayName,
                fileName = fileName,
                countryCode = countryCode,
                countryName = countryNameFromCode(countryCode),
                remoteHost = remoteHost,
                remotePort = remotePort,
                proto = proto.uppercase(Locale.US),
                cipher = cipher,
                auth = auth,
                requiresAuth = requiresAuth,
                hasCaCert = hasCa,
                hasClientCert = hasCert,
                hasClientKey = hasKey,
                hasTlsAuth = hasTlsAuth,
                certExpiredWarning = certWarning,
                parseError = parseError,
                unsupportedDirectives = unsupported.distinct(),
                rawConfig = rawConfig,
                isSelected = isSelected,
                isBundled = isBundled
            )
        }

        private fun checkCertificateExpiry(label: String, pem: String): String? {
            if (!pem.contains("BEGIN CERTIFICATE")) return null
            return runCatching {
                val cf = CertificateFactory.getInstance("X.509")
                val cert = ByteArrayInputStream(pem.toByteArray(Charsets.UTF_8)).use {
                    cf.generateCertificate(it) as X509Certificate
                }
                val now = Date()
                when {
                    now.after(cert.notAfter) -> "$label certificate expired on ${cert.notAfter}"
                    now.before(cert.notBefore) -> "$label certificate not valid until ${cert.notBefore}"
                    else -> null
                }
            }.getOrElse { "$label certificate is malformed" }
        }

        fun detectCountryFromName(fileName: String, host: String): String {
            val lower = fileName.lowercase(Locale.US)
            val match = Regex("(?:^|[-_])(ca|de|fr|uk|gb|us|nl|sg|jp|ch|se|pl|au|in)\\d*(?:[-_.]|$)")
                .find(lower)
                ?.groupValues
                ?.getOrNull(1)
                ?.uppercase(Locale.US)
            return when (match) {
                "UK" -> "GB"
                null -> if (host.isNotBlank()) "XX" else "XX"
                else -> match
            }
        }

        private fun formatServerName(fileName: String, countryCode: String): String {
            val base = fileName.removeSuffix(".ovpn")
                .replace("vpnbook-", "Node ", ignoreCase = true)
                .replace("-", " ")
                .uppercase(Locale.US)
            val ccName = countryNameFromCode(countryCode)
            return if (countryCode != "XX") "$ccName • $base" else base
        }
    }
}
