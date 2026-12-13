package com.example.autoiprotator.vpn

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.autoiprotator.MainActivity
import com.example.autoiprotator.UltraVpnApplication
import engine.Engine
import engine.Key
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.torproject.jni.TorService
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

data class OpenSourceTunnelSnapshot(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val countryCode: String = "AUTO",
    val socksPort: Int = -1,
    val statusNote: String = "",
    val errorMessage: String? = null,
    val connectionSeq: Long = 0L
)

object OpenSourceVpnState {
    private val _snapshot = MutableStateFlow(OpenSourceTunnelSnapshot())
    val snapshot: StateFlow<OpenSourceTunnelSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var baselineRx: Long = 0L
    @Volatile
    private var baselineTx: Long = 0L

    internal fun markConnecting(countryCode: String, note: String) {
        _snapshot.value = OpenSourceTunnelSnapshot(
            connected = false,
            connecting = true,
            countryCode = countryCode,
            socksPort = -1,
            statusNote = note,
            errorMessage = null,
            connectionSeq = _snapshot.value.connectionSeq
        )
    }

    internal fun updateProgress(note: String) {
        val current = _snapshot.value
        _snapshot.value = current.copy(statusNote = note)
    }

    internal fun markConnected(countryCode: String, socksPort: Int) {
        val totalRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
        val totalTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
        baselineRx = totalRx
        baselineTx = totalTx
        val nextSeq = _snapshot.value.connectionSeq + 1L
        _snapshot.value = OpenSourceTunnelSnapshot(
            connected = true,
            connecting = false,
            countryCode = countryCode,
            socksPort = socksPort,
            statusNote = "TOR_VERIFIED",
            errorMessage = null,
            connectionSeq = nextSeq
        )
    }

    internal fun markDisconnected(errorMessage: String? = null) {
        val keepSeq = _snapshot.value.connectionSeq
        _snapshot.value = OpenSourceTunnelSnapshot(
            connected = false,
            connecting = false,
            countryCode = "AUTO",
            socksPort = -1,
            statusNote = "",
            errorMessage = errorMessage,
            connectionSeq = keepSeq
        )
    }

    internal fun sampleTraffic(): Pair<Long, Long> {
        val snap = _snapshot.value
        if (!snap.connected) return 0L to 0L
        val rx = (TrafficStats.getTotalRxBytes() - baselineRx).coerceAtLeast(0L)
        val tx = (TrafficStats.getTotalTxBytes() - baselineTx).coerceAtLeast(0L)
        return rx to tx
    }
}

class OpenSourceVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var torService: TorService? = null
    @Volatile
    private var torBound = false
    @Volatile
    private var tunInterface: ParcelFileDescriptor? = null
    @Volatile
    private var socksBridge: LocalTorSocksBridge? = null
    @Volatile
    private var tun2SocksStarted = false
    @Volatile
    private var statusReceiverRegistered = false
    @Volatile
    private var statusDeferred: CompletableDeferred<Int>? = null
    @Volatile
    private var latestTorError: String? = null
    @Volatile
    private var tun2SocksThread: Thread? = null

    private val torStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            when (intent.action) {
                TorService.ACTION_STATUS -> {
                    val status = intent.getStringExtra(TorService.EXTRA_STATUS)
                    if (status == TorService.STATUS_ON) {
                        val port = torService?.socksPort?.takeIf { it > 0 }
                            ?: TorService.socksPort.takeIf { it > 0 }
                            ?: -1
                        if (port > 0) {
                            statusDeferred?.complete(port)
                        }
                    } else if (status == TorService.STATUS_STARTING) {
                        OpenSourceVpnState.updateProgress("Bootstrapping Tor circuit...")
                    }
                }
                TorService.ACTION_ERROR -> {
                    val msg = intent.getStringExtra(Intent.EXTRA_TEXT)
                        ?: "Tor daemon encountered an error."
                    latestTorError = msg
                }
            }
        }
    }

    private val torConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? TorService.LocalBinder
            torService = binder?.service
            val port = torService?.socksPort?.takeIf { it > 0 }
                ?: TorService.socksPort.takeIf { it > 0 }
                ?: -1
            if (port > 0) {
                statusDeferred?.complete(port)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            torService = null
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> {
                val country = normalizeCountry(intent.getStringExtra(EXTRA_COUNTRY_CODE))
                val blocking = intent.getBooleanExtra(EXTRA_KILL_SWITCH, true)
                val blockIpv6 = intent.getBooleanExtra(EXTRA_BLOCK_IPV6, true)
                val timeoutSec = intent.getIntExtra(EXTRA_TIMEOUT_SEC, 45).coerceIn(15, 90)
                promoteForeground("Bootstrapping Tor ($country)...")
                OpenSourceVpnState.markConnecting(country, "Bootstrapping Tor ($country)...")
                serviceScope.launch { connectInternal(country, blocking, blockIpv6, timeoutSec) }
            }
            ACTION_ROTATE -> {
                val country = normalizeCountry(intent.getStringExtra(EXTRA_COUNTRY_CODE))
                val blocking = intent.getBooleanExtra(EXTRA_KILL_SWITCH, true)
                val blockIpv6 = intent.getBooleanExtra(EXTRA_BLOCK_IPV6, true)
                promoteForeground("Switching Tor exit ($country)...")
                OpenSourceVpnState.markConnecting(country, "Switching Tor exit ($country)...")
                serviceScope.launch { rotateExitLive(country, blocking, blockIpv6) }
            }
            ACTION_DISCONNECT -> {
                teardownAll()
                OpenSourceVpnState.markDisconnected()
                stopForegroundCompat()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun connectInternal(
        countryCode: String,
        killSwitchBlocking: Boolean,
        blockIpv6Leaks: Boolean,
        timeoutSec: Int
    ) {
        try {
            teardownAll()
            latestTorError = null
            val dnsPort = findAvailableUdpPort()
            writeTorConfig(countryCode, dnsPort)
            registerTorReceiverIfNeeded()

            val deferred = CompletableDeferred<Int>()
            statusDeferred = deferred

            val torIntent = Intent(this, TorService::class.java)
            torBound = bindService(torIntent, torConnection, BIND_AUTO_CREATE)
            if (!torBound) {
                throw IllegalStateException("Could not bind TorService.")
            }

            val pollJob = serviceScope.launch {
                while (!deferred.isCompleted) {
                    val service = torService
                    val port = service?.socksPort?.takeIf { it > 0 }
                        ?: TorService.socksPort.takeIf { it > 0 }
                        ?: -1
                    val ctrl = service?.torControlConnection
                    if (ctrl != null) {
                        val bootstrap = runCatching { ctrl.getInfo("status/bootstrap-phase") }.getOrNull()
                        if (!bootstrap.isNullOrBlank()) {
                            val pct = Regex("PROGRESS=(\\d+)").find(bootstrap)?.groupValues?.getOrNull(1)
                            if (pct != null) {
                                OpenSourceVpnState.updateProgress("Tor bootstrap $pct% ($countryCode)...")
                                updateNotification("Tor bootstrap $pct% ($countryCode)...")
                            }
                            if (bootstrap.contains("PROGRESS=100") && port > 0) {
                                val circ = runCatching { ctrl.getInfo("status/circuit-established") }.getOrNull()
                                if (circ?.trim() == "1") {
                                    deferred.complete(port)
                                    break
                                }
                            }
                        }
                    }
                    delay(450L)
                }
            }

            val torSocksPort = withTimeoutOrNull(timeoutSec * 1000L) { deferred.await() }
            pollJob.cancel()

            if (torSocksPort == null || torSocksPort <= 0) {
                throw IllegalStateException(
                    latestTorError ?: "Tor circuit bootstrap timed out. Check network connectivity."
                )
            }

            OpenSourceVpnState.updateProgress("Starting SOCKS5 + DNS bridge...")
            val bridge = LocalTorSocksBridge(
                torSocksPort = torSocksPort,
                torDnsPort = dnsPort
            )
            bridge.start()
            socksBridge = bridge

            OpenSourceVpnState.updateProgress("Opening Android TUN interface...")
            val builder = Builder()
                .setSession("ULTRA VPN (Tor)")
                .setMtu(1500)
                .addAddress("10.10.0.2", 32)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("10.10.0.1")
            if (blockIpv6Leaks) {
                // Capture IPv6 traffic into TUN so dual-stack carrier/Wi-Fi IPv6 cannot bypass Tor
                runCatching {
                    builder.addAddress("fd00:10:10::2", 128)
                    builder.addRoute("::", 0)
                }
            }
            if (killSwitchBlocking) {
                builder.setBlocking(true)
            }
            // Exclude app's own UID so Tor daemon's outbound sockets don't loop into TUN
            runCatching { builder.addDisallowedApplication(packageName) }

            val pfd = builder.establish()
                ?: throw IllegalStateException("Android denied VPN TUN interface creation.")
            tunInterface = pfd

            val key = Key().apply {
                setMTU(1500L)
                setDevice("fd://${pfd.fd}")
                setProxy("socks5://127.0.0.1:${bridge.listenPort}")
                setLogLevel("silent")
            }
            Engine.insert(key)
            tun2SocksStarted = true

            val engineError = java.util.concurrent.atomic.AtomicReference<String?>(null)
            val t = Thread({
                runCatching { Engine.start() }
                    .onFailure {
                        engineError.set(it.message ?: "tun2socks engine stopped")
                        Log.w(TAG, "tun2socks Engine exited: ${it.message}")
                    }
            }, "ultra-tun2socks-engine")
            tun2SocksThread = t
            t.start()

            // Wait briefly and verify tun2socks did not immediately exit
            delay(850L)
            val errMsg = engineError.get()
            if (!t.isAlive || errMsg != null) {
                throw IllegalStateException(errMsg ?: "tun2socks bridge exited unexpectedly.")
            }

            // Do NOT mark CONNECTED until a real HTTPS request succeeds through Tor SOCKS5
            OpenSourceVpnState.updateProgress("Verifying Tor exit traffic...")
            val exitVerified = verifyTorSocksHttps(torSocksPort)
            if (!exitVerified) {
                throw IllegalStateException("Tor circuit built, but exit traffic verification failed.")
            }

            updateNotification("Tor Onion Tunnel Active ($countryCode)")
            OpenSourceVpnState.markConnected(countryCode = countryCode, socksPort = torSocksPort)
        } catch (e: Exception) {
            Log.e(TAG, "Tor VPN connect failed", e)
            teardownAll()
            OpenSourceVpnState.markDisconnected(
                errorMessage = e.message ?: "Failed to establish Tor VPN tunnel."
            )
            stopForegroundCompat()
            stopSelf()
        }
    }

    private suspend fun rotateExitLive(
        countryCode: String,
        killSwitchBlocking: Boolean,
        blockIpv6Leaks: Boolean
    ) {
        val ctrl = torService?.torControlConnection
        if (ctrl == null) {
            connectInternal(
                countryCode = countryCode,
                killSwitchBlocking = killSwitchBlocking,
                blockIpv6Leaks = blockIpv6Leaks,
                timeoutSec = 45
            )
            return
        }
        try {
            OpenSourceVpnState.updateProgress("Rotating Tor exit node ($countryCode)...")
            if (countryCode == "AUTO") {
                ctrl.resetConf(listOf("ExitNodes", "StrictNodes"))
            } else {
                val cc = countryCode.lowercase(Locale.US)
                ctrl.setConf(listOf("ExitNodes {$cc}", "StrictNodes 1"))
            }
            ctrl.signal("NEWNYM")
            val port = torService?.socksPort?.takeIf { it > 0 }
                ?: OpenSourceVpnState.snapshot.value.socksPort
            delay(1500L)
            if (!verifyTorSocksHttps(port)) {
                throw IllegalStateException("Rotated Tor exit failed connectivity verification.")
            }
            updateNotification("Tor Onion Tunnel Active ($countryCode)")
            OpenSourceVpnState.markConnected(countryCode = countryCode, socksPort = port)
        } catch (e: Exception) {
            Log.w(TAG, "Live Tor exit rotation failed, reconnecting: ${e.message}")
            connectInternal(
                countryCode = countryCode,
                killSwitchBlocking = killSwitchBlocking,
                blockIpv6Leaks = blockIpv6Leaks,
                timeoutSec = 45
            )
        }
    }

    private fun verifyTorSocksHttps(socksPort: Int): Boolean {
        if (socksPort <= 0) return false
        val endpoints = listOf(
            "https://www.cloudflare.com/cdn-cgi/trace",
            "https://api64.ipify.org?format=json"
        )
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksPort))
        for (url in endpoints) {
            val ok = runCatching {
                val conn = URL(url).openConnection(proxy) as HttpsURLConnection
                try {
                    conn.connectTimeout = 10_000
                    conn.readTimeout = 10_000
                    conn.useCaches = false
                    conn.responseCode in 200..299
                } finally {
                    conn.disconnect()
                }
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    private fun writeTorConfig(countryCode: String, dnsPort: Int) {
        val torrc = TorService.getTorrc(this)
        torrc.parentFile?.mkdirs()
        val lines = mutableListOf(
            "DNSPort 127.0.0.1:$dnsPort",
            "AutomapHostsOnResolve 1",
            "VirtualAddrNetworkIPv4 10.192.0.0/10",
            "ClientOnly 1",
            "AvoidDiskWrites 1"
        )
        if (countryCode != "AUTO" && countryCode.length == 2) {
            lines.add("ExitNodes {${countryCode.lowercase(Locale.US)}}")
            lines.add("StrictNodes 1")
        }
        torrc.writeText(lines.joinToString("\n") + "\n")
    }

    private fun registerTorReceiverIfNeeded() {
        if (statusReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(TorService.ACTION_STATUS)
            addAction(TorService.ACTION_ERROR)
        }
        ContextCompat.registerReceiver(
            this,
            torStatusReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        statusReceiverRegistered = true
    }

    private fun teardownAll() {
        if (tun2SocksStarted) {
            runCatching { Engine.stop() }
            tun2SocksStarted = false
        }
        tun2SocksThread = null
        runCatching { tunInterface?.close() }
        tunInterface = null
        runCatching { socksBridge?.stop() }
        socksBridge = null
        if (statusReceiverRegistered) {
            runCatching { unregisterReceiver(torStatusReceiver) }
            statusReceiverRegistered = false
        }
        if (torBound) {
            runCatching { unbindService(torConnection) }
            torBound = false
        }
        torService = null
        statusDeferred = null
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

    private fun findAvailableUdpPort(): Int {
        return runCatching {
            DatagramSocket(0, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        }.getOrDefault(5400)
    }

    private fun normalizeCountry(raw: String?): String {
        val clean = raw?.trim()?.uppercase(Locale.US).orEmpty()
        return if (clean.length == 2 && clean.all { it in 'A'..'Z' }) clean else "AUTO"
    }

    override fun onRevoke() {
        teardownAll()
        OpenSourceVpnState.markDisconnected("VPN permission revoked by system.")
        stopForegroundCompat()
        super.onRevoke()
    }

    override fun onDestroy() {
        teardownAll()
        OpenSourceVpnState.markDisconnected()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "UltraTorVpnService"
        private const val NOTIFICATION_ID = 2002
        const val ACTION_CONNECT = "com.example.autoiprotator.vpn.OPEN_CONNECT"
        const val ACTION_ROTATE = "com.example.autoiprotator.vpn.OPEN_ROTATE"
        const val ACTION_DISCONNECT = "com.example.autoiprotator.vpn.OPEN_DISCONNECT"
        const val EXTRA_COUNTRY_CODE = "extra_country_code"
        const val EXTRA_KILL_SWITCH = "extra_kill_switch"
        const val EXTRA_BLOCK_IPV6 = "extra_block_ipv6"
        const val EXTRA_TIMEOUT_SEC = "extra_timeout_sec"

        fun connectIntent(
            context: Context,
            countryCode: String,
            killSwitch: Boolean,
            blockIpv6Leaks: Boolean = true,
            timeoutSec: Int
        ): Intent = Intent(context, OpenSourceVpnService::class.java).apply {
            action = ACTION_CONNECT
            putExtra(EXTRA_COUNTRY_CODE, countryCode)
            putExtra(EXTRA_KILL_SWITCH, killSwitch)
            putExtra(EXTRA_BLOCK_IPV6, blockIpv6Leaks)
            putExtra(EXTRA_TIMEOUT_SEC, timeoutSec)
        }

        fun rotateIntent(
            context: Context,
            countryCode: String,
            killSwitch: Boolean = true,
            blockIpv6Leaks: Boolean = true
        ): Intent = Intent(context, OpenSourceVpnService::class.java).apply {
            action = ACTION_ROTATE
            putExtra(EXTRA_COUNTRY_CODE, countryCode)
            putExtra(EXTRA_KILL_SWITCH, killSwitch)
            putExtra(EXTRA_BLOCK_IPV6, blockIpv6Leaks)
        }

        fun disconnectIntent(context: Context): Intent =
            Intent(context, OpenSourceVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            }
    }
}
