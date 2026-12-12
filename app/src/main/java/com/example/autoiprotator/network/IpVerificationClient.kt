package com.example.autoiprotator.network

import com.example.autoiprotator.model.IpVerificationInfo
import com.example.autoiprotator.model.PublicServerMode
import com.example.autoiprotator.model.VpnServerProfile
import com.example.autoiprotator.model.countryNameFromCode
import com.example.autoiprotator.vpn.OpenSourceCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL
import java.util.Locale

object IpVerificationClient {
    private const val TIMEOUT_MS = 10_000

    suspend fun verifyTunnelConnectivity(
        socksPort: Int? = null,
        dnsTestHost: String = "one.one.one.one"
    ): Result<IpVerificationInfo> = withContext(Dispatchers.IO) {
        val proxy = socksPort?.takeIf { it > 0 }?.let { port ->
            Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
        }

        val dnsStartNs = System.nanoTime()
        val dnsOk = if (proxy != null) {
            // Through Tor SOCKS5, remote DNS resolution happens on Tor exit when connecting by hostname
            true
        } else {
            runCatching {
                InetAddress.getAllByName(dnsTestHost).isNotEmpty()
            }.getOrDefault(false)
        }
        val dnsLatencyMs = ((System.nanoTime() - dnsStartNs) / 1_000_000L).coerceAtLeast(1L)

        // 1. Primary HTTPS endpoint: ipwho.is
        val primary = runCatching {
            val raw = fetchText("https://ipwho.is/", proxy)
            val json = JSONObject(raw)
            check(json.optBoolean("success", true)) {
                json.optString("message", "IP lookup failed")
            }
            val ip = json.optString("ip").trim()
            check(ip.isNotBlank()) { "IP missing in response" }
            val code = json.optString("country_code", "XX").uppercase(Locale.US)
            val country = json.optString("country").ifBlank { countryNameFromCode(code) }
            val city = json.optString("city", "")
            val isp = json.optJSONObject("connection")?.optString("isp", "") ?: ""
            IpVerificationInfo(
                ip = ip,
                countryCode = code,
                countryName = country,
                city = city,
                isp = isp,
                dnsResolved = dnsOk,
                dnsLatencyMs = dnsLatencyMs,
                verifiedAtMillis = System.currentTimeMillis(),
                source = if (proxy != null) "ipwho.is (Tor Exit)" else "ipwho.is"
            )
        }
        if (primary.isSuccess) return@withContext primary

        // 2. Fallback: Cloudflare trace
        val cf = runCatching {
            val raw = fetchText("https://www.cloudflare.com/cdn-cgi/trace", proxy)
            val map = raw.lines().mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1)
            }.toMap()
            val ip = map["ip"]?.trim().orEmpty()
            check(ip.isNotBlank()) { "Public IP unavailable" }
            val code = (map["loc"] ?: "XX").trim().uppercase(Locale.US)
            IpVerificationInfo(
                ip = ip,
                countryCode = code,
                countryName = countryNameFromCode(code),
                city = map["colo"]?.let { "Edge $it" }.orEmpty(),
                isp = if (proxy != null) "Tor Exit Circuit" else "Cloudflare Edge",
                dnsResolved = dnsOk,
                dnsLatencyMs = dnsLatencyMs,
                verifiedAtMillis = System.currentTimeMillis(),
                source = if (proxy != null) "cloudflare-trace (Tor)" else "cloudflare-trace"
            )
        }
        if (cf.isSuccess) return@withContext cf

        // 3. Final fallback: ipify.org
        runCatching {
            val raw = fetchText("https://api64.ipify.org?format=json", proxy)
            val ip = JSONObject(raw).optString("ip").trim()
            check(ip.isNotBlank()) { "Public IP unavailable from all verification endpoints." }
            IpVerificationInfo(
                ip = ip,
                countryCode = "XX",
                countryName = "Verified Exit",
                city = "",
                isp = if (proxy != null) "Tor Exit" else "Active Tunnel",
                dnsResolved = dnsOk,
                dnsLatencyMs = dnsLatencyMs,
                verifiedAtMillis = System.currentTimeMillis(),
                source = if (proxy != null) "ipify (Tor)" else "ipify"
            )
        }
    }

    private fun fetchText(url: String, proxy: Proxy?): String {
        val conn = (if (proxy != null) {
            URL(url).openConnection(proxy)
        } else {
            URL(url).openConnection()
        }) as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.useCaches = false
            conn.setRequestProperty("User-Agent", "UltraVPN/3.0")
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            return text
        } finally {
            conn.disconnect()
        }
    }
}

object ServerLatencyProber {
    private const val FAILED_COOLDOWN_MS = 120_000L

    suspend fun measureServers(servers: List<VpnServerProfile>): Map<String, Long> =
        withContext(Dispatchers.IO) {
            val hasTorNodes = servers.any { it.isOpenSourceTor() }
            val torBaseRtt = if (hasTorNodes) probeTorEntryLatency() else -1L
            coroutineScope {
                servers.map { server ->
                    async {
                        if (server.isOpenSourceTor()) {
                            server.id to torBaseRtt
                        } else {
                            server.id to probeWireGuardEndpoint(server.endpoint)
                        }
                    }
                }.awaitAll().toMap()
            }
        }

    fun selectBestServer(
        servers: List<VpnServerProfile>,
        mode: PublicServerMode,
        preferFastest: Boolean,
        preferStable: Boolean
    ): VpnServerProfile? {
        if (servers.isEmpty()) return null
        val now = System.currentTimeMillis()
        val eligible = servers.filter {
            it.lastFailedAtMillis <= 0L || (now - it.lastFailedAtMillis) > FAILED_COOLDOWN_MS
        }.ifEmpty { servers }

        return when (mode) {
            PublicServerMode.TOR -> {
                eligible.firstOrNull { it.isOpenSourceTor() && it.countryCode == "AUTO" }
                    ?: eligible.firstOrNull { it.isOpenSourceTor() }
            }
            PublicServerMode.WIREGUARD -> {
                eligible.filter { !it.isOpenSourceTor() }
                    .minWithOrNull(wireGuardComparator(preferFastest = true, preferStable = preferStable))
            }
            PublicServerMode.FASTEST -> {
                eligible.minWithOrNull(wireGuardComparator(preferFastest = true, preferStable = false))
            }
            PublicServerMode.STABLE -> {
                eligible.minWithOrNull(wireGuardComparator(preferFastest = false, preferStable = true))
            }
            PublicServerMode.GLOBAL -> {
                eligible.firstOrNull { it.isOpenSourceTor() && it.countryCode == "AUTO" }
                    ?: eligible.minWithOrNull(wireGuardComparator(preferFastest, preferStable))
            }
            PublicServerMode.AUTO_SELECT -> {
                eligible.minWithOrNull(wireGuardComparator(preferFastest, preferStable))
            }
        }
    }

    private fun wireGuardComparator(
        preferFastest: Boolean,
        preferStable: Boolean
    ): Comparator<VpnServerProfile> = compareBy(
        // Reachable WireGuard VPS endpoints first, then live Tor nodes
        { if (!it.isOpenSourceTor() && it.latencyMs > 0L) 0 else if (it.isOpenSourceTor() && it.latencyMs > 0L) 1 else 2 },
        { if (preferStable) it.loadPercent else 0L },
        {
            if (it.latencyMs <= 0L) Long.MAX_VALUE / 2
            else if (preferFastest) it.latencyMs
            else it.latencyMs + (it.loadPercent * 3L)
        },
        { if (it.favorite) 0 else 1 }
    )

    private fun probeTorEntryLatency(): Long {
        var bestRtt = Long.MAX_VALUE
        for ((host, port) in OpenSourceCatalog.torDirectoryAnchors) {
            val startNs = System.nanoTime()
            val ok = try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), 1400)
                }
                true
            } catch (_: Exception) {
                false
            }
            if (ok) {
                val rtt = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                if (rtt < bestRtt) bestRtt = rtt
            }
        }
        return if (bestRtt == Long.MAX_VALUE) -1L else bestRtt
    }

    /**
     * WireGuard runs strictly over UDP. Do NOT treat TCP 443/80/53 as WireGuard health.
     * Verifies DNS resolution and UDP socket route binding only; real WireGuard health
     * requires an actual Noise_IKpsk2 handshake via GoBackend.
     */
    private fun probeWireGuardEndpoint(endpoint: String): Long {
        val host = endpoint.substringBeforeLast(":").trim('[', ']', ' ')
        val port = endpoint.substringAfterLast(":").toIntOrNull() ?: return -1L
        if (host.isBlank() || port !in 1..65535) return -1L
        return try {
            val startNs = System.nanoTime()
            val addr = InetAddress.getByName(host)
            DatagramSocket().use { udp ->
                udp.connect(addr, port)
            }
            ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        } catch (_: Exception) {
            -1L
        }
    }
}
