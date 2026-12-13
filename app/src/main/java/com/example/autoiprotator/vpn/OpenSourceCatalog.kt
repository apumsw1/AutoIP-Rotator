package com.example.autoiprotator.vpn

import android.content.Context
import com.example.autoiprotator.model.ServerSource
import com.example.autoiprotator.model.VpnServerProfile
import com.example.autoiprotator.model.countryNameFromCode
import org.json.JSONObject
import java.util.Locale

data class OpenTorCountrySpec(
    val id: String,
    val countryCode: String,
    val name: String,
    val city: String,
    val loadPercent: Long
)

/**
 * Built-in real Tor Project circuit preferences (no fake Tor exit server IPs or fake VPS endpoints).
 * Traffic is routed through Guardian Project's tor-android daemon via LocalTorSocksBridge + tun2socks.
 */
object OpenSourceCatalog {

    val defaultSpecs: List<OpenTorCountrySpec> = listOf(
        OpenTorCountrySpec("tor_open_auto", "AUTO", "Tor Auto Circuit", "Best Guard/Exit", 14L),
        OpenTorCountrySpec("tor_open_de", "DE", "Tor Exit {DE}", "Germany Exit Preference", 22L),
        OpenTorCountrySpec("tor_open_nl", "NL", "Tor Exit {NL}", "Netherlands Exit Preference", 24L),
        OpenTorCountrySpec("tor_open_us", "US", "Tor Exit {US}", "United States Exit Preference", 28L),
        OpenTorCountrySpec("tor_open_gb", "GB", "Tor Exit {GB}", "United Kingdom Exit Preference", 26L),
        OpenTorCountrySpec("tor_open_ch", "CH", "Tor Exit {CH}", "Switzerland Exit Preference", 20L),
        OpenTorCountrySpec("tor_open_se", "SE", "Tor Exit {SE}", "Sweden Exit Preference", 21L),
        OpenTorCountrySpec("tor_open_ca", "CA", "Tor Exit {CA}", "Canada Exit Preference", 27L),
        OpenTorCountrySpec("tor_open_fr", "FR", "Tor Exit {FR}", "France Exit Preference", 29L)
    )

    // Official long-lived Tor Project Directory Authorities used solely to probe live Tor entry RTT
    val torDirectoryAnchors: List<Pair<String, Int>> = listOf(
        "131.188.40.189" to 443,   // gabelmoo (DE)
        "199.58.81.140" to 443,    // longclaw (US)
        "193.23.244.244" to 443,   // dannenberg (DE)
        "171.25.193.9" to 443,     // maatuska (SE)
        "204.13.164.118" to 443    // bastet (US)
    )

    fun buildProfiles(store: OpenSourceNodeStore): List<VpnServerProfile> {
        val latencies = store.getLatencies()
        val favorites = store.getFavorites()
        return defaultSpecs.map { spec ->
            val cc = spec.countryCode.uppercase(Locale.US)
            VpnServerProfile(
                id = spec.id,
                name = spec.name,
                countryCode = cc,
                countryName = if (cc == "AUTO") "Global Auto" else countryNameFromCode(cc),
                city = spec.city,
                endpoint = if (cc == "AUTO") "Tor Local Circuit (Auto)" else "Tor Local Circuit (ExitNodes {$cc})",
                latencyMs = latencies[spec.id] ?: -1L,
                loadPercent = spec.loadPercent,
                source = ServerSource.OPEN_SOURCE.wireValue,
                favorite = favorites.contains(spec.id)
            )
        }
    }
}

class OpenSourceNodeStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun getLatencies(): Map<String, Long> {
        val raw = prefs.getString(KEY_LATENCIES, null) ?: return emptyMap()
        return runCatching {
            val json = JSONObject(raw)
            buildMap {
                json.keys().forEach { k ->
                    put(k, json.optLong(k, -1L))
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun updateLatency(nodeId: String, latencyMs: Long) {
        val current = getLatencies().toMutableMap()
        current[nodeId] = latencyMs
        val json = JSONObject()
        current.forEach { (k, v) -> json.put(k, v) }
        prefs.edit().putString(KEY_LATENCIES, json.toString()).apply()
    }

    fun getFavorites(): Set<String> =
        prefs.getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()

    fun setFavorite(nodeId: String, favorite: Boolean) {
        val updated = getFavorites().toMutableSet()
        if (favorite) updated.add(nodeId) else updated.remove(nodeId)
        prefs.edit().putStringSet(KEY_FAVORITES, updated).apply()
    }

    private companion object {
        const val PREFS_NAME = "ultra_vpn_open_nodes_store"
        const val KEY_LATENCIES = "latencies_json"
        const val KEY_FAVORITES = "favorites_set"
    }
}
