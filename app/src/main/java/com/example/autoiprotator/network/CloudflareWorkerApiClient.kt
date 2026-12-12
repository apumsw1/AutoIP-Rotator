package com.example.autoiprotator.network

import android.net.Uri
import com.example.autoiprotator.model.ServerSource
import com.example.autoiprotator.model.VpnServerProfile
import com.example.autoiprotator.model.countryNameFromCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class PeerRegistrationResult(
    val serverId: String,
    val clientAddress: String,
    val dns: String,
    val mtu: Long,
    val allowedIps: String
)

object CloudflareWorkerApiClient {

    private const val TIMEOUT_MS = 12_000

    fun validateHttpsBaseUrl(rawUrl: String): String {
        val cleaned = rawUrl.trim().trimEnd('/')
        require(cleaned.isNotBlank()) { "Cloudflare Worker URL is required." }
        val uri = Uri.parse(cleaned)
        require(uri.scheme.equals("https", ignoreCase = true)) {
            "Cloudflare Worker URL must use HTTPS."
        }
        require(!uri.host.isNullOrBlank()) { "Invalid Cloudflare Worker host." }
        return cleaned
    }

    suspend fun checkHealth(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val valid = validateHttpsBaseUrl(baseUrl)
            val body = request(
                url = "$valid/api/health",
                method = "GET",
                bearerToken = null,
                jsonPayload = null
            )
            val json = JSONObject(body)
            check(json.optBoolean("ok", false)) { "Worker health check returned ok=false" }
            val nodeAgentReady = json.optBoolean("nodeAgentConfigured", false)
            if (nodeAgentReady) {
                "Worker API healthy • WireGuard node agent configured"
            } else {
                "Worker API reachable (management only — configure NODE_AGENT_URL for WireGuard peer provisioning)"
            }
        }
    }

    suspend fun fetchServers(
        baseUrl: String,
        bearerToken: String
    ): Result<List<VpnServerProfile>> = withContext(Dispatchers.IO) {
        runCatching {
            val valid = validateHttpsBaseUrl(baseUrl)
            val raw = request(
                url = "$valid/api/servers",
                method = "GET",
                bearerToken = bearerToken.takeIf { it.isNotBlank() },
                jsonPayload = null
            )
            val root = JSONObject(raw)
            val arr = root.optJSONArray("servers")
                ?: throw IllegalStateException("Worker response missing 'servers' array")
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val endpoint = obj.optString("endpoint").trim()
                    val serverPub = obj.optString("serverPublicKey").trim()
                    if (id.isBlank() || !endpoint.contains(":") || serverPub.length < 40) continue
                    val code = obj.optString("countryCode", "US").uppercase(Locale.US).take(2)
                    add(
                        VpnServerProfile(
                            id = id,
                            name = obj.optString("name").ifBlank { "$code WireGuard Node" },
                            countryCode = code,
                            countryName = obj.optString("countryName").ifBlank { countryNameFromCode(code) },
                            city = obj.optString("city", ""),
                            endpoint = endpoint,
                            serverPublicKey = serverPub,
                            clientAddress = obj.optString("clientAddress", "10.0.0.2/32"),
                            clientPrivateKey = "",
                            presharedKey = obj.optString("presharedKey").ifBlank { null },
                            dns = obj.optString("dns", "1.1.1.1, 1.0.0.1"),
                            allowedIps = obj.optString("allowedIps", "0.0.0.0/0, ::/0"),
                            mtu = obj.optLong("mtu", 1280L).coerceIn(1200L, 1500L),
                            persistentKeepalive = obj.optLong("persistentKeepalive", 25L).coerceIn(0L, 120L),
                            latencyMs = -1L,
                            loadPercent = obj.optLong("loadPercent", 15L).coerceIn(0L, 100L),
                            source = ServerSource.WORKER.wireValue
                        )
                    )
                }
            }
        }
    }

    suspend fun registerPeer(
        baseUrl: String,
        bearerToken: String,
        serverId: String,
        clientPublicKey: String
    ): Result<PeerRegistrationResult> = withContext(Dispatchers.IO) {
        runCatching {
            val valid = validateHttpsBaseUrl(baseUrl)
            val payload = JSONObject().apply {
                put("serverId", serverId)
                put("clientPublicKey", clientPublicKey)
            }.toString()
            val raw = request(
                url = "$valid/api/peers/register",
                method = "POST",
                bearerToken = bearerToken.takeIf { it.isNotBlank() },
                jsonPayload = payload
            )
            val json = JSONObject(raw)
            val clientAddress = json.optString("clientAddress").trim()
            check(clientAddress.isNotBlank()) { "Peer registration did not return clientAddress." }
            PeerRegistrationResult(
                serverId = json.optString("serverId", serverId),
                clientAddress = clientAddress,
                dns = json.optString("dns", "1.1.1.1, 1.0.0.1"),
                mtu = json.optLong("mtu", 1280L),
                allowedIps = json.optString("allowedIps", "0.0.0.0/0, ::/0")
            )
        }
    }

    private fun request(
        url: String,
        method: String,
        bearerToken: String?,
        jsonPayload: String?
    ): String {
        val conn = (URL(url).openConnection() as HttpURLConnection)
        try {
            conn.requestMethod = method
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/json")
            if (!bearerToken.isNullOrBlank()) {
                conn.setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            if (jsonPayload != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(jsonPayload)
                    writer.flush()
                }
            }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val responseText = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (status !in 200..299) {
                val msg = runCatching { JSONObject(responseText).optString("error") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: "Worker API error ($status)"
                throw IllegalStateException(msg)
            }
            return responseText
        } finally {
            conn.disconnect()
        }
    }
}
