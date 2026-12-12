package com.example.autoiprotator.model

import java.util.Locale

enum class MainNavTab(val label: String) {
    LOGS("Logs"),
    INFO("Info"),
    ULTRA_VPN("Ultra VPN"),
    ABOUT("About"),
    MORE("More")
}

enum class ServerCategory {
    PUBLIC,
    PRIVATE
}

enum class PublicServerMode(val label: String, val subtitle: String) {
    TOR("Tor", "Onion circuit + tun2socks"),
    WIREGUARD("WireGuard", "Kernel-grade UDP tunnel"),
    FASTEST("Fastest", "Lowest measured latency"),
    GLOBAL("Global", "Multi-region public pool"),
    STABLE("Stable", "Highest uptime & low jitter"),
    AUTO_SELECT("Auto Select", "Health-verified selection")
}

enum class TunnelProtocol(val wireValue: String, val displayName: String) {
    TOR("tor", "Tor Onion"),
    WIREGUARD("wireguard", "WireGuard"),
    OPENVPN("openvpn", "OpenVPN")
}

enum class TunnelStatus {
    DISCONNECTED,
    AUTO_SELECTING,
    CONNECTING,
    CONNECTED,
    CONNECTED_NO_INTERNET,
    DISCONNECTING,
    ERROR;

    val isActiveOrBusy: Boolean
        get() = this == AUTO_SELECTING ||
            this == CONNECTING ||
            this == CONNECTED ||
            this == CONNECTED_NO_INTERNET ||
            this == DISCONNECTING

    val isConnectedAny: Boolean
        get() = this == CONNECTED || this == CONNECTED_NO_INTERNET
}

enum class ServerSource(val wireValue: String) {
    OPEN_SOURCE("open"),
    WORKER("worker"),
    QR("qr"),
    MANUAL("manual")
}

enum class ThemeStyle(val label: String) {
    CYBER_3D("Cyber 3D Neon"),
    HIGH_CONTRAST("High Contrast 3D")
}

enum class LogLevel(val tag: String) {
    INFO("INFO"),
    OK("OK"),
    WARN("WARN"),
    ERROR("ERR")
}

data class VpnLogEntry(
    val id: Long,
    val timestampMillis: Long,
    val level: LogLevel,
    val source: String,
    val message: String
)

data class AppSettings(
    // App Settings
    val themeStyle: ThemeStyle = ThemeStyle.CYBER_3D,
    val animationsEnabled: Boolean = true,
    val languageCode: String = "en",
    val notificationsEnabled: Boolean = true,
    // Background Operation
    val backgroundServiceEnabled: Boolean = true,
    val persistentNotificationEnabled: Boolean = true,
    val autoReconnectEnabled: Boolean = false,
    val startOnBootEnabled: Boolean = false,
    val networkChangeHandlingEnabled: Boolean = true,
    // Connection Settings
    val defaultProtocol: TunnelProtocol = TunnelProtocol.TOR,
    val autoServerSelection: Boolean = true,
    val preferFastest: Boolean = true,
    val preferStable: Boolean = false,
    val connectionTimeoutSec: Int = 30,
    val retryAttempts: Int = 2,
    val customDns: String = "1.1.1.1",
    val killSwitchEnabled: Boolean = true,
    // Data Settings
    val trafficMonitoringEnabled: Boolean = true,
    val pollingIntervalMs: Long = 1000L,
    // Management API URL (optional, HTTPS only)
    val workerBaseUrl: String = ""
)

data class TrafficMetrics(
    val uploadBytesPerSec: Long = 0L,
    val downloadBytesPerSec: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val totalUsedBytes: Long = 0L
)

data class IpVerificationInfo(
    val ip: String,
    val countryCode: String,
    val countryName: String,
    val city: String,
    val isp: String,
    val dnsResolved: Boolean,
    val dnsLatencyMs: Long,
    val verifiedAtMillis: Long,
    val source: String
)

data class OpenVpnProfileItem(
    val id: String,
    val name: String,
    val fileName: String,
    val countryCode: String,
    val countryName: String,
    val remoteHost: String,
    val remotePort: Int,
    val proto: String,
    val cipher: String,
    val auth: String,
    val requiresAuth: Boolean,
    val hasCaCert: Boolean,
    val hasClientCert: Boolean,
    val hasClientKey: Boolean,
    val hasTlsAuth: Boolean,
    val certExpiredWarning: String? = null,
    val parseError: String? = null,
    val unsupportedDirectives: List<String> = emptyList(),
    val rawConfig: String,
    val latencyMs: Long = -1L,
    val isAvailable: Boolean = false,
    val isSelected: Boolean = false,
    val isBundled: Boolean = true
)

data class VpnServerProfile(
    val id: String,
    val name: String,
    val countryCode: String = "AUTO",
    val countryName: String = "Global Auto",
    val city: String = "",
    val endpoint: String = "",
    val serverPublicKey: String = "",
    val clientAddress: String = "10.0.0.2/32",
    val clientPrivateKey: String = "",
    val presharedKey: String? = null,
    val dns: String = "1.1.1.1, 1.0.0.1",
    val allowedIps: String = "0.0.0.0/0, ::/0",
    val mtu: Long = 1280L,
    val persistentKeepalive: Long = 25L,
    val latencyMs: Long = -1L,
    val loadPercent: Long = 0L,
    val source: String = ServerSource.MANUAL.wireValue,
    val favorite: Boolean = false,
    val lastFailedAtMillis: Long = 0L
) {
    fun isOpenSourceTor(): Boolean =
        source.equals(ServerSource.OPEN_SOURCE.wireValue, ignoreCase = true) ||
            id.startsWith("tor_open_")

    fun protocol(): TunnelProtocol =
        if (isOpenSourceTor()) TunnelProtocol.TOR else TunnelProtocol.WIREGUARD

    fun toWireGuardConfigString(): String {
        val sb = StringBuilder()
        sb.appendLine("[Interface]")
        sb.appendLine("PrivateKey = $clientPrivateKey")
        sb.appendLine("Address = $clientAddress")
        if (dns.isNotBlank()) {
            sb.appendLine("DNS = $dns")
        }
        sb.appendLine("MTU = $mtu")
        sb.appendLine()
        sb.appendLine("[Peer]")
        sb.appendLine("PublicKey = $serverPublicKey")
        if (!presharedKey.isNullOrBlank()) {
            sb.appendLine("PresharedKey = $presharedKey")
        }
        sb.appendLine("Endpoint = $endpoint")
        sb.appendLine("AllowedIPs = $allowedIps")
        if (persistentKeepalive > 0L) {
            sb.appendLine("PersistentKeepalive = $persistentKeepalive")
        }
        return sb.toString().trim()
    }
}

fun countryCodeToFlag(countryCode: String): String {
    val clean = countryCode.trim().uppercase(Locale.US)
    if (clean == "AUTO" || clean == "ALL") return "\u26A1"
    if (clean.length != 2 || !clean.all { it in 'A'..'Z' }) return "\uD83C\uDF10"
    val first = Character.codePointAt(clean, 0) - 'A'.code + 0x1F1E6
    val second = Character.codePointAt(clean, 1) - 'A'.code + 0x1F1E6
    return String(Character.toChars(first)) + String(Character.toChars(second))
}

fun countryNameFromCode(code: String): String {
    val clean = code.trim().uppercase(Locale.US)
    if (clean == "AUTO") return "Global Auto"
    if (clean == "UK") return "United Kingdom"
    if (clean.length != 2) return clean.ifBlank { "Global" }
    val locale = Locale.Builder().setRegion(clean).build()
    val display = locale.getDisplayCountry(Locale.ENGLISH)
    return if (display.isNullOrBlank()) clean else display
}

fun formatBytesPerSec(bytesPerSec: Long): String {
    val b = bytesPerSec.coerceAtLeast(0L)
    return when {
        b < 1024L -> "$b B/s"
        b < 1024L * 1024L -> String.format(Locale.US, "%.1f KB/s", b / 1024.0)
        else -> String.format(Locale.US, "%.2f MB/s", b / (1024.0 * 1024.0))
    }
}

fun formatTotalUsage(bytes: Long): String {
    val b = bytes.coerceAtLeast(0L)
    val mb = b / (1024.0 * 1024.0)
    return when {
        b == 0L -> "0 MB"
        mb < 1024.0 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }
}
