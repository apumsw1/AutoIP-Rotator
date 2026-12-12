package com.example.autoiprotator.data

import android.content.Context
import com.example.autoiprotator.BuildConfig
import com.example.autoiprotator.model.AppSettings
import com.example.autoiprotator.model.ServerCategory
import com.example.autoiprotator.model.ServerSource
import com.example.autoiprotator.model.ThemeStyle
import com.example.autoiprotator.model.TunnelProtocol
import com.example.autoiprotator.model.VpnServerProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class SettingsStorage(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value).let { s ->
            s.copy(
                connectionTimeoutSec = s.connectionTimeoutSec.coerceIn(10, 90),
                retryAttempts = s.retryAttempts.coerceIn(0, 5),
                pollingIntervalMs = s.pollingIntervalMs.coerceIn(500L, 5000L),
                customDns = s.customDns.trim().ifBlank { "1.1.1.1" },
                workerBaseUrl = s.workerBaseUrl.trim()
            )
        }
        _settings.value = next
        saveSettings(next)
    }

    private fun loadSettings(): AppSettings {
        val themeRaw = prefs.getString(KEY_THEME, ThemeStyle.CYBER_3D.name)
        val theme = runCatching { ThemeStyle.valueOf(themeRaw ?: "") }
            .getOrDefault(ThemeStyle.CYBER_3D)
        val protoRaw = prefs.getString(KEY_DEFAULT_PROTO, TunnelProtocol.TOR.name)
        val proto = runCatching { TunnelProtocol.valueOf(protoRaw ?: "") }
            .getOrDefault(TunnelProtocol.TOR)
        return AppSettings(
            themeStyle = theme,
            animationsEnabled = prefs.getBoolean(KEY_ANIMATIONS, true),
            languageCode = prefs.getString(KEY_LANGUAGE, "en") ?: "en",
            notificationsEnabled = prefs.getBoolean(KEY_NOTIFICATIONS, true),
            backgroundServiceEnabled = prefs.getBoolean(KEY_BG_SERVICE, true),
            persistentNotificationEnabled = prefs.getBoolean(KEY_PERSISTENT_NOTIF, true),
            autoReconnectEnabled = prefs.getBoolean(KEY_AUTO_RECONNECT, false),
            startOnBootEnabled = prefs.getBoolean(KEY_START_ON_BOOT, false),
            networkChangeHandlingEnabled = prefs.getBoolean(KEY_NET_CHANGE, true),
            defaultProtocol = proto,
            autoServerSelection = prefs.getBoolean(KEY_AUTO_SELECT, true),
            preferFastest = prefs.getBoolean(KEY_PREFER_FASTEST, true),
            preferStable = prefs.getBoolean(KEY_PREFER_STABLE, false),
            connectionTimeoutSec = prefs.getInt(KEY_TIMEOUT_SEC, 30),
            retryAttempts = prefs.getInt(KEY_RETRY_ATTEMPTS, 2),
            customDns = prefs.getString(KEY_CUSTOM_DNS, "1.1.1.1") ?: "1.1.1.1",
            killSwitchEnabled = prefs.getBoolean(KEY_KILL_SWITCH, true),
            trafficMonitoringEnabled = prefs.getBoolean(KEY_TRAFFIC_MON, true),
            pollingIntervalMs = prefs.getLong(KEY_POLL_MS, 1000L),
            workerBaseUrl = prefs.getString(KEY_WORKER_URL, BuildConfig.DEFAULT_WORKER_URL)
                ?: BuildConfig.DEFAULT_WORKER_URL
        )
    }

    private fun saveSettings(s: AppSettings) {
        prefs.edit()
            .putString(KEY_THEME, s.themeStyle.name)
            .putBoolean(KEY_ANIMATIONS, s.animationsEnabled)
            .putString(KEY_LANGUAGE, s.languageCode)
            .putBoolean(KEY_NOTIFICATIONS, s.notificationsEnabled)
            .putBoolean(KEY_BG_SERVICE, s.backgroundServiceEnabled)
            .putBoolean(KEY_PERSISTENT_NOTIF, s.persistentNotificationEnabled)
            .putBoolean(KEY_AUTO_RECONNECT, s.autoReconnectEnabled)
            .putBoolean(KEY_START_ON_BOOT, s.startOnBootEnabled)
            .putBoolean(KEY_NET_CHANGE, s.networkChangeHandlingEnabled)
            .putString(KEY_DEFAULT_PROTO, s.defaultProtocol.name)
            .putBoolean(KEY_AUTO_SELECT, s.autoServerSelection)
            .putBoolean(KEY_PREFER_FASTEST, s.preferFastest)
            .putBoolean(KEY_PREFER_STABLE, s.preferStable)
            .putInt(KEY_TIMEOUT_SEC, s.connectionTimeoutSec)
            .putInt(KEY_RETRY_ATTEMPTS, s.retryAttempts)
            .putString(KEY_CUSTOM_DNS, s.customDns)
            .putBoolean(KEY_KILL_SWITCH, s.killSwitchEnabled)
            .putBoolean(KEY_TRAFFIC_MON, s.trafficMonitoringEnabled)
            .putLong(KEY_POLL_MS, s.pollingIntervalMs)
            .putString(KEY_WORKER_URL, s.workerBaseUrl)
            .apply()
    }

    fun getLastServerCategory(): ServerCategory {
        val raw = prefs.getString(KEY_LAST_CATEGORY, ServerCategory.PUBLIC.name)
        return runCatching { ServerCategory.valueOf(raw ?: "") }
            .getOrDefault(ServerCategory.PUBLIC)
    }

    fun setLastServerCategory(category: ServerCategory) {
        prefs.edit().putString(KEY_LAST_CATEGORY, category.name).apply()
    }

    fun getLastSelectedWireGuardId(): String? =
        prefs.getString(KEY_LAST_WG_ID, null)

    fun setLastSelectedWireGuardId(id: String?) {
        prefs.edit().putString(KEY_LAST_WG_ID, id).apply()
    }

    fun loadWireGuardServers(): List<VpnServerProfile> {
        val raw = prefs.getString(KEY_WG_SERVERS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val endpoint = obj.optString("endpoint")
                    val serverPub = obj.optString("serverPublicKey")
                    val priv = obj.optString("clientPrivateKey")
                    if (endpoint.isBlank() || serverPub.isBlank() || priv.isBlank()) continue
                    add(
                        VpnServerProfile(
                            id = obj.optString("id"),
                            name = obj.optString("name"),
                            countryCode = obj.optString("countryCode", "US"),
                            countryName = obj.optString("countryName", "United States"),
                            city = obj.optString("city", ""),
                            endpoint = endpoint,
                            serverPublicKey = serverPub,
                            clientAddress = obj.optString("clientAddress", "10.0.0.2/32"),
                            clientPrivateKey = priv,
                            presharedKey = obj.optString("presharedKey").ifBlank { null },
                            dns = obj.optString("dns", "1.1.1.1, 1.0.0.1"),
                            allowedIps = obj.optString("allowedIps", "0.0.0.0/0, ::/0"),
                            mtu = obj.optLong("mtu", 1280L),
                            persistentKeepalive = obj.optLong("persistentKeepalive", 25L),
                            latencyMs = obj.optLong("latencyMs", -1L),
                            loadPercent = obj.optLong("loadPercent", 0L),
                            source = obj.optString("source", ServerSource.MANUAL.wireValue),
                            favorite = obj.optBoolean("favorite", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveWireGuardServers(servers: List<VpnServerProfile>) {
        val arr = JSONArray()
        servers.filter { !it.isOpenSourceTor() }.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("countryCode", s.countryCode)
                    put("countryName", s.countryName)
                    put("city", s.city)
                    put("endpoint", s.endpoint)
                    put("serverPublicKey", s.serverPublicKey)
                    put("clientAddress", s.clientAddress)
                    put("clientPrivateKey", s.clientPrivateKey)
                    put("presharedKey", s.presharedKey ?: "")
                    put("dns", s.dns)
                    put("allowedIps", s.allowedIps)
                    put("mtu", s.mtu)
                    put("persistentKeepalive", s.persistentKeepalive)
                    put("latencyMs", s.latencyMs)
                    put("loadPercent", s.loadPercent)
                    put("source", s.source)
                    put("favorite", s.favorite)
                }
            )
        }
        prefs.edit().putString(KEY_WG_SERVERS_JSON, arr.toString()).apply()
    }

    private companion object {
        const val PREFS_NAME = "ultra_vpn_settings"
        const val KEY_THEME = "theme_style"
        const val KEY_ANIMATIONS = "animations_enabled"
        const val KEY_LANGUAGE = "language_code"
        const val KEY_NOTIFICATIONS = "notifications_enabled"
        const val KEY_BG_SERVICE = "bg_service_enabled"
        const val KEY_PERSISTENT_NOTIF = "persistent_notif"
        const val KEY_AUTO_RECONNECT = "auto_reconnect"
        const val KEY_START_ON_BOOT = "start_on_boot"
        const val KEY_NET_CHANGE = "net_change_handling"
        const val KEY_DEFAULT_PROTO = "default_protocol"
        const val KEY_AUTO_SELECT = "auto_server_selection"
        const val KEY_PREFER_FASTEST = "prefer_fastest"
        const val KEY_PREFER_STABLE = "prefer_stable"
        const val KEY_TIMEOUT_SEC = "conn_timeout_sec"
        const val KEY_RETRY_ATTEMPTS = "retry_attempts"
        const val KEY_CUSTOM_DNS = "custom_dns"
        const val KEY_KILL_SWITCH = "kill_switch"
        const val KEY_TRAFFIC_MON = "traffic_monitoring"
        const val KEY_POLL_MS = "polling_interval_ms"
        const val KEY_WORKER_URL = "worker_base_url"
        const val KEY_LAST_CATEGORY = "last_server_category"
        const val KEY_LAST_WG_ID = "last_wg_id"
        const val KEY_WG_SERVERS_JSON = "wg_servers_json"
    }
}
