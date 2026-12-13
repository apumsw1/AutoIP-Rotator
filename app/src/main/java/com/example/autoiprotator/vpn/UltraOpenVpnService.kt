package com.example.autoiprotator.vpn

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.util.Log
import com.example.autoiprotator.MainActivity
import com.example.autoiprotator.UltraVpnApplication
import com.example.autoiprotator.data.ConnectionStateManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import net.openvpn.ovpn3.ClientAPI_Config
import net.openvpn.ovpn3.ClientAPI_Event
import net.openvpn.ovpn3.ClientAPI_LogInfo
import net.openvpn.ovpn3.ClientAPI_OpenVPNClient
import net.openvpn.ovpn3.ClientAPI_ProvideCreds
import net.openvpn.ovpn3.ClientAPI_StringVec
import java.net.InetAddress

data class OpenVpnRuntimeSnapshot(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val serverName: String = "",
    val statusNote: String = "",
    val errorMessage: String? = null,
    val bytesIn: Long = 0L,
    val bytesOut: Long = 0L,
    val connectionSeq: Long = 0L
)

object OpenVpnRuntimeState {
    private val _snapshot = MutableStateFlow(OpenVpnRuntimeSnapshot())
    val snapshot: StateFlow<OpenVpnRuntimeSnapshot> = _snapshot.asStateFlow()

    internal fun markConnecting(serverName: String, note: String) {
        _snapshot.value = OpenVpnRuntimeSnapshot(
            connected = false,
            connecting = true,
            serverName = serverName,
            statusNote = note,
            errorMessage = null,
            connectionSeq = _snapshot.value.connectionSeq
        )
    }

    internal fun updateProgress(note: String) {
        _snapshot.value = _snapshot.value.copy(statusNote = note)
    }

    internal fun markConnected(serverName: String) {
        _snapshot.value = OpenVpnRuntimeSnapshot(
            connected = true,
            connecting = false,
            serverName = serverName,
            statusNote = "OPENVPN_ESTABLISHED",
            errorMessage = null,
            connectionSeq = _snapshot.value.connectionSeq + 1L
        )
    }

    internal fun updateBytes(bytesIn: Long, bytesOut: Long) {
        _snapshot.value = _snapshot.value.copy(
            bytesIn = bytesIn.coerceAtLeast(0L),
            bytesOut = bytesOut.coerceAtLeast(0L)
        )
    }

    internal fun markDisconnected(errorMessage: String? = null) {
        _snapshot.value = OpenVpnRuntimeSnapshot(
            connected = false,
            connecting = false,
            serverName = "",
            statusNote = "",
            errorMessage = errorMessage,
            connectionSeq = _snapshot.value.connectionSeq
        )
    }
}

/**
 * Genuine OpenVPN 3 VpnService built on libovpn3.so (net.openvpn.ovpn3.ClientAPI_OpenVPNClient).
 * Supports automatic credential injection via Keystore CredentialManager without ever logging passwords.
 */
class UltraOpenVpnService : VpnService() {

    @Volatile
    private var activeClient: Ovpn3NativeClient? = null
    @Volatile
    private var workerThread: Thread? = null
    @Volatile
    private var tunBuilder: Builder? = null
    @Volatile
    private var hasAddedDns = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> {
                val profileContent = intent.getStringExtra(EXTRA_CONFIG).orEmpty()
                val serverName = intent.getStringExtra(EXTRA_SERVER_NAME).orEmpty().ifBlank { "OpenVPN Node" }
                val fallbackDns = intent.getStringExtra(EXTRA_FALLBACK_DNS).orEmpty().ifBlank { "1.1.1.1" }
                val killSwitch = intent.getBooleanExtra(EXTRA_KILL_SWITCH, true)
                val blockIpv6 = intent.getBooleanExtra(EXTRA_BLOCK_IPV6, true)

                if (profileContent.isBlank()) {
                    OpenVpnRuntimeState.markDisconnected("OpenVPN configuration is empty.")
                    stopSelf(startId)
                    return START_NOT_STICKY
                }

                promoteForeground("Connecting OpenVPN: $serverName...")
                OpenVpnRuntimeState.markConnecting(serverName, "Initializing OpenVPN 3 core...")
                startNativeConnection(profileContent, serverName, fallbackDns, killSwitch, blockIpv6)
            }
            ACTION_DISCONNECT -> {
                teardownNative()
                OpenVpnRuntimeState.markDisconnected()
                stopForegroundCompat()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startNativeConnection(
        profileContent: String,
        serverName: String,
        fallbackDns: String,
        killSwitch: Boolean,
        blockIpv6: Boolean
    ) {
        Thread({
            try {
                teardownNative()
                System.loadLibrary("ovpn3")

                val client = Ovpn3NativeClient(
                    service = this,
                    serverName = serverName,
                    fallbackDns = fallbackDns,
                    killSwitch = killSwitch,
                    blockIpv6 = blockIpv6
                )
                activeClient = client

                val cfg = ClientAPI_Config().apply {
                    content = profileContent
                    guiVersion = "UltraVPN_3.0"
                    compressionMode = "yes"
                    enableLegacyAlgorithms = true
                }
                val eval = client.eval_config(cfg)
                if (eval.error) {
                    throw IllegalStateException(
                        eval.message.ifBlank { "Invalid OpenVPN profile configuration." }
                    )
                }

                if (!eval.autologin) {
                    val creds = runCatching {
                        UltraVpnApplication.instance.credentialManager.getOpenVpnCredentialsInternal()
                    }.getOrNull()
                        ?: throw IllegalStateException(
                            "OpenVPN credentials not stored. Import openbook id pass.txt or save credentials in Security Settings."
                        )
                    val provideCreds = ClientAPI_ProvideCreds().apply {
                        username = creds.first
                        password = creds.second
                        cachePassword = true
                    }
                    val credStatus = client.provide_creds(provideCreds)
                    if (credStatus.error) {
                        throw IllegalStateException(
                            credStatus.message.ifBlank { "OpenVPN rejected credentials." }
                        )
                    }
                }

                OpenVpnRuntimeState.updateProgress("TLS handshake with $serverName...")
                workerThread = Thread.currentThread()
                val connectStatus = client.connect()
                if (connectStatus.error) {
                    val reason = connectStatus.message.ifBlank { connectStatus.status }
                    if (OpenVpnRuntimeState.snapshot.value.connected ||
                        OpenVpnRuntimeState.snapshot.value.connecting
                    ) {
                        OpenVpnRuntimeState.markDisconnected("OpenVPN error: $reason")
                    }
                }
            } catch (e: Throwable) {
                Log.e(TAG, "OpenVPN start failure", e)
                OpenVpnRuntimeState.markDisconnected(
                    e.message ?: "Failed to start OpenVPN 3 tunnel."
                )
            } finally {
                if (!OpenVpnRuntimeState.snapshot.value.connected) {
                    stopForegroundCompat()
                    stopSelf()
                }
            }
        }, "ultra-ovpn3-runner").start()
    }

    fun sampleStats(): Pair<Long, Long> {
        val client = activeClient ?: return 0L to 0L
        return runCatching {
            val stats = client.transport_stats()
            val rx = stats.bytesIn.coerceAtLeast(0L)
            val tx = stats.bytesOut.coerceAtLeast(0L)
            OpenVpnRuntimeState.updateBytes(rx, tx)
            rx to tx
        }.getOrDefault(0L to 0L)
    }

    private fun teardownNative() {
        val client = activeClient
        activeClient = null
        tunBuilder = null
        hasAddedDns = false
        if (client != null) {
            runCatching { client.stop() }
        }
        workerThread = null
    }

    private inner class Ovpn3NativeClient(
        private val service: UltraOpenVpnService,
        private val serverName: String,
        private val fallbackDns: String,
        private val killSwitch: Boolean,
        private val blockIpv6: Boolean
    ) : ClientAPI_OpenVPNClient() {

        private var hasIpv6RouteOrAddress = false

        override fun tun_builder_new(): Boolean {
            hasAddedDns = false
            hasIpv6RouteOrAddress = false
            tunBuilder = service.Builder().apply {
                setSession("ULTRA VPN ($serverName)")
                if (killSwitch) setBlocking(true)
            }
            return true
        }

        override fun tun_builder_set_layer(layer: Int): Boolean = layer == 3

        override fun tun_builder_set_remote_address(address: String?, ipv6: Boolean): Boolean =
            !address.isNullOrBlank()

        override fun tun_builder_add_address(
            address: String?,
            prefixLength: Int,
            gateway: String?,
            ipv6: Boolean,
            net30: Boolean
        ): Boolean {
            val addr = address?.trim().orEmpty()
            if (addr.isBlank()) return false
            return runCatching {
                if (ipv6) hasIpv6RouteOrAddress = true
                tunBuilder?.addAddress(addr, prefixLength) != null
            }.getOrDefault(false)
        }

        override fun tun_builder_set_route_metric_default(metric: Int): Boolean = true

        override fun tun_builder_reroute_gw(ipv4: Boolean, ipv6: Boolean, flags: Long): Boolean {
            val b = tunBuilder ?: return false
            return runCatching {
                if (ipv4) b.addRoute("0.0.0.0", 0)
                if (ipv6) {
                    b.addRoute("::", 0)
                    hasIpv6RouteOrAddress = true
                }
                true
            }.getOrDefault(false)
        }

        override fun tun_builder_add_route(
            address: String?,
            prefixLength: Int,
            metric: Int,
            ipv6: Boolean
        ): Boolean {
            val addr = address?.trim().orEmpty()
            if (addr.isBlank()) return false
            return runCatching {
                if (ipv6) hasIpv6RouteOrAddress = true
                tunBuilder?.addRoute(addr, prefixLength) != null
            }.getOrDefault(false)
        }

        override fun tun_builder_exclude_route(
            address: String?,
            prefixLength: Int,
            metric: Int,
            ipv6: Boolean
        ): Boolean {
            val addr = address?.trim().orEmpty()
            if (addr.isBlank() || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
            return runCatching {
                val inet = InetAddress.getByName(addr)
                tunBuilder?.excludeRoute(android.net.IpPrefix(inet, prefixLength))
                true
            }.getOrDefault(true)
        }

        override fun tun_builder_add_dns_server(address: String?, ipv6: Boolean): Boolean {
            val addr = address?.trim().orEmpty()
            if (addr.isBlank()) return false
            return runCatching {
                tunBuilder?.addDnsServer(addr)
                hasAddedDns = true
                true
            }.getOrDefault(false)
        }

        override fun tun_builder_add_search_domain(domain: String?): Boolean {
            val d = domain?.trim().orEmpty()
            if (d.isBlank()) return true
            return runCatching {
                tunBuilder?.addSearchDomain(d)
                true
            }.getOrDefault(true)
        }

        override fun tun_builder_set_mtu(mtu: Int): Boolean {
            return runCatching {
                tunBuilder?.setMtu(mtu.coerceIn(1200, 1500))
                true
            }.getOrDefault(false)
        }

        override fun tun_builder_set_session_name(name: String?): Boolean {
            if (!name.isNullOrBlank()) {
                runCatching { tunBuilder?.setSession("ULTRA VPN: $name") }
            }
            return true
        }

        override fun tun_builder_establish(): Int {
            val b = tunBuilder ?: return -1
            if (!hasAddedDns) {
                fallbackDns.split(",").map { it.trim() }.filter { it.isNotBlank() }.forEach { dns ->
                    runCatching { b.addDnsServer(dns) }
                }
            }
            if (blockIpv6 && !hasIpv6RouteOrAddress) {
                runCatching {
                    b.addAddress("fd00:10:10::3", 128)
                    b.addRoute("::", 0)
                }
            }
            val pfd = b.establish() ?: return -1
            return pfd.detachFd()
        }

        override fun tun_builder_get_local_networks(ipv6: Boolean): ClientAPI_StringVec =
            ClientAPI_StringVec()

        override fun socket_protect(socket: Int, remote: String?, ipv6: Boolean): Boolean =
            service.protect(socket)

        override fun pause_on_connection_timeout(): Boolean = false

        override fun log(info: ClientAPI_LogInfo?) {
            val line = info?.text?.trim().orEmpty()
            if (line.isBlank()) return
            val sanitized = ConnectionStateManager.sanitizeLogMessage(line)
            if (!OpenVpnRuntimeState.snapshot.value.connected) {
                OpenVpnRuntimeState.updateProgress(sanitized.take(90))
            }
        }

        override fun event(ev: ClientAPI_Event?) {
            if (ev == null) return
            val name = ev.name.trim().uppercase()
            val info = ConnectionStateManager.sanitizeLogMessage(ev.info.orEmpty())
            when (name) {
                "CONNECTED" -> {
                    updateNotification("OpenVPN Connected: $serverName")
                    OpenVpnRuntimeState.markConnected(serverName)
                }
                "DISCONNECTED",
                "CONNECTION_TIMEOUT",
                "AUTH_FAILED",
                "CERT_VERIFY_FAIL",
                "TLS_ERROR" -> {
                    val err = if (ev.error || name != "DISCONNECTED") {
                        "$name${if (info.isNotBlank()) ": $info" else ""}"
                    } else null
                    OpenVpnRuntimeState.markDisconnected(err)
                }
                else -> {
                    if (ev.fatal) {
                        OpenVpnRuntimeState.markDisconnected("$name: $info")
                    } else if (!OpenVpnRuntimeState.snapshot.value.connected) {
                        OpenVpnRuntimeState.updateProgress("$name${if (info.isNotBlank()) ": $info" else ""}")
                    }
                }
            }
        }
    }

    private fun promoteForeground(message: String) {
        val notification = buildNotification(message)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(message: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun buildNotification(message: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, UltraVpnApplication.CHANNEL_VPN_TUNNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("ULTRA VPN")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    override fun onRevoke() {
        teardownNative()
        OpenVpnRuntimeState.markDisconnected("VPN permission revoked by system.")
        stopForegroundCompat()
        super.onRevoke()
    }

    override fun onDestroy() {
        teardownNative()
        OpenVpnRuntimeState.markDisconnected()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "UltraOpenVpnService"
        private const val NOTIFICATION_ID = 2001
        const val ACTION_CONNECT = "com.example.autoiprotator.vpn.OVPN_CONNECT"
        const val ACTION_DISCONNECT = "com.example.autoiprotator.vpn.OVPN_DISCONNECT"
        const val EXTRA_CONFIG = "extra_ovpn_config"
        const val EXTRA_SERVER_NAME = "extra_ovpn_name"
        const val EXTRA_FALLBACK_DNS = "extra_ovpn_dns"
        const val EXTRA_KILL_SWITCH = "extra_ovpn_kill_switch"
        const val EXTRA_BLOCK_IPV6 = "extra_ovpn_block_ipv6"

        @Volatile
        var currentServiceInstance: UltraOpenVpnService? = null
            private set

        fun connectIntent(
            context: Context,
            rawConfig: String,
            serverName: String,
            fallbackDns: String,
            killSwitch: Boolean,
            blockIpv6Leaks: Boolean = true
        ): Intent = Intent(context, UltraOpenVpnService::class.java).apply {
            action = ACTION_CONNECT
            putExtra(EXTRA_CONFIG, rawConfig)
            putExtra(EXTRA_SERVER_NAME, serverName)
            putExtra(EXTRA_FALLBACK_DNS, fallbackDns)
            putExtra(EXTRA_KILL_SWITCH, killSwitch)
            putExtra(EXTRA_BLOCK_IPV6, blockIpv6Leaks)
        }

        fun disconnectIntent(context: Context): Intent =
            Intent(context, UltraOpenVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            }
    }

    override fun onCreate() {
        super.onCreate()
        currentServiceInstance = this
    }
}
