package com.example.autoiprotator

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.util.Log
import com.example.autoiprotator.data.ConnectionStateManager
import com.example.autoiprotator.data.CredentialManager
import com.example.autoiprotator.data.DataUsageManager
import com.example.autoiprotator.data.OpenVpnConfigManager
import com.example.autoiprotator.data.SettingsStorage
import com.example.autoiprotator.model.IpVerificationInfo
import com.example.autoiprotator.model.LogLevel
import com.example.autoiprotator.model.OpenVpnProfileItem
import com.example.autoiprotator.model.PublicServerMode
import com.example.autoiprotator.model.ServerCategory
import com.example.autoiprotator.model.TunnelProtocol
import com.example.autoiprotator.model.TunnelStatus
import com.example.autoiprotator.model.VpnServerProfile
import com.example.autoiprotator.network.IpVerificationClient
import com.example.autoiprotator.network.ServerLatencyProber
import com.example.autoiprotator.vpn.OpenSourceCatalog
import com.example.autoiprotator.vpn.OpenSourceNodeStore
import com.example.autoiprotator.vpn.OpenSourceVpnService
import com.example.autoiprotator.vpn.OpenSourceVpnState
import com.example.autoiprotator.vpn.OpenVpnRuntimeState
import com.example.autoiprotator.vpn.UltraOpenVpnService
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import com.wireguard.crypto.KeyPair
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean

data class GeneratedWireGuardKeys(
    val privateKey: String,
    val publicKey: String
)

class VpnEngineManager(
    private val context: Context,
    private val settingsStorage: SettingsStorage,
    @Suppress("UNUSED_PARAMETER") private val credentialManager: CredentialManager,
    private val dataUsageManager: DataUsageManager,
    private val openVpnConfigManager: OpenVpnConfigManager,
    private val openSourceNodeStore: OpenSourceNodeStore,
    private val stateManager: ConnectionStateManager
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectGuard = AtomicBoolean(false)

    private val wgBackend: GoBackend by lazy { GoBackend(appContext) }
    private val wgTunnel = object : Tunnel {
        override fun getName(): String = "ultra_vpn_wg0"
        override fun onStateChange(newState: Tunnel.State) {
            stateManager.appendLog(LogLevel.INFO, "WIREGUARD", "Kernel tunnel state -> $newState")
        }
    }

    private val _wireGuardServers = MutableStateFlow(settingsStorage.loadWireGuardServers())
    val wireGuardServers: StateFlow<List<VpnServerProfile>> = _wireGuardServers.asStateFlow()

    private val _torNodes = MutableStateFlow(OpenSourceCatalog.buildProfiles(openSourceNodeStore))
    val torNodes: StateFlow<List<VpnServerProfile>> = _torNodes.asStateFlow()

    private val _selectedPublicMode = MutableStateFlow(PublicServerMode.TOR)
    val selectedPublicMode: StateFlow<PublicServerMode> = _selectedPublicMode.asStateFlow()

    private val _selectedPublicServerId = MutableStateFlow<String?>("tor_open_auto")
    val selectedPublicServerId: StateFlow<String?> = _selectedPublicServerId.asStateFlow()

    private val _lastIpVerification = MutableStateFlow<IpVerificationInfo?>(null)
    val lastIpVerification: StateFlow<IpVerificationInfo?> = _lastIpVerification.asStateFlow()

    private var statsJob: Job? = null
    private var activeConnectJob: Job? = null
    private var lastConnectCategory: ServerCategory = settingsStorage.getLastServerCategory()
    private var ovpnBaselineTotalRx: Long = 0L
    private var ovpnBaselineTotalTx: Long = 0L

    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val s = settingsStorage.settings.value
            val status = stateManager.tunnelStatus.value
            if (s.networkChangeHandlingEnabled && status.isConnectedAny) {
                stateManager.appendLog(LogLevel.INFO, "NETWORK", "Underlying network changed; verifying tunnel reachability.")
                scope.launch { verifyActiveTunnelHealth() }
            } else if (s.autoReconnectEnabled && status == TunnelStatus.ERROR) {
                stateManager.appendLog(LogLevel.INFO, "NETWORK", "Network restored; auto-reconnecting VPN.")
                connect(lastConnectCategory)
            }
        }

        override fun onLost(network: Network) {
            val s = settingsStorage.settings.value
            if (s.networkChangeHandlingEnabled && stateManager.tunnelStatus.value.isConnectedAny) {
                stateManager.appendLog(LogLevel.WARN, "NETWORK", "Network interface lost; checking active tunnel.")
            }
        }
    }

    init {
        registerNetworkCallback()
    }

    fun getVpnPermissionIntent(): Intent? = VpnService.prepare(appContext)

    fun setPublicMode(mode: PublicServerMode) {
        _selectedPublicMode.value = mode
        if (mode == PublicServerMode.TOR && _selectedPublicServerId.value?.startsWith("tor_open_") != true) {
            _selectedPublicServerId.value = "tor_open_auto"
        } else if (mode == PublicServerMode.WIREGUARD && _selectedPublicServerId.value?.startsWith("tor_open_") == true) {
            _selectedPublicServerId.value = _wireGuardServers.value.firstOrNull()?.id
        }
    }

    fun selectPublicServer(serverId: String) {
        _selectedPublicServerId.value = serverId
        if (!serverId.startsWith("tor_open_")) {
            settingsStorage.setLastSelectedWireGuardId(serverId)
        }
    }

    fun addOrUpdateWireGuardServer(profile: VpnServerProfile) {
        val list = _wireGuardServers.value.filterNot { it.id == profile.id } + profile
        _wireGuardServers.value = list
        settingsStorage.saveWireGuardServers(list)
        _selectedPublicServerId.value = profile.id
        settingsStorage.setLastSelectedWireGuardId(profile.id)
        stateManager.appendLog(LogLevel.OK, "WIREGUARD", "Saved WireGuard node: ${profile.name} (${profile.endpoint})")
    }

    fun removeWireGuardServer(serverId: String) {
        val list = _wireGuardServers.value.filterNot { it.id == serverId }
        _wireGuardServers.value = list
        settingsStorage.saveWireGuardServers(list)
        if (_selectedPublicServerId.value == serverId) {
            _selectedPublicServerId.value = list.firstOrNull()?.id ?: "tor_open_auto"
        }
    }

    fun probePublicServers() {
        scope.launch {
            stateManager.appendLog(LogLevel.INFO, "PROBE", "Measuring Tor directory anchors & WireGuard UDP endpoints...")
            val combined = _torNodes.value + _wireGuardServers.value
            val measured = ServerLatencyProber.measureServers(combined)
            measured.forEach { (id, rtt) ->
                if (id.startsWith("tor_open_")) {
                    openSourceNodeStore.updateLatency(id, rtt)
                }
            }
            _torNodes.value = OpenSourceCatalog.buildProfiles(openSourceNodeStore)
            _wireGuardServers.value = _wireGuardServers.value.map { s ->
                s.copy(latencyMs = measured[s.id] ?: s.latencyMs)
            }
            settingsStorage.saveWireGuardServers(_wireGuardServers.value)
            stateManager.appendLog(LogLevel.OK, "PROBE", "Public server measurements updated.")
        }
    }

    fun connect(category: ServerCategory) {
        if (!connectGuard.compareAndSet(false, true)) {
            stateManager.appendLog(LogLevel.WARN, "ENGINE", "Connection operation already in progress.")
            return
        }
        val status = stateManager.tunnelStatus.value
        if (status == TunnelStatus.CONNECTING || status == TunnelStatus.DISCONNECTING || status == TunnelStatus.AUTO_SELECTING) {
            connectGuard.set(false)
            return
        }

        lastConnectCategory = category
        settingsStorage.setLastServerCategory(category)

        activeConnectJob?.cancel()
        activeConnectJob = scope.launch {
            try {
                if (VpnService.prepare(appContext) != null) {
                    stateManager.setState(
                        status = TunnelStatus.ERROR,
                        detail = "Android VPN permission is required before connecting.",
                        error = "Grant VPN permission when prompted."
                    )
                    return@launch
                }

                // Enforce strictly single active tunnel before starting next engine
                teardownAllEngines(silent = true)

                when (category) {
                    ServerCategory.PRIVATE -> connectPrivateOpenVpnWithFailover()
                    ServerCategory.PUBLIC -> connectPublicServer()
                }
            } finally {
                connectGuard.set(false)
            }
        }
    }

    fun disconnect() {
        activeConnectJob?.cancel()
        activeConnectJob = null
        connectGuard.set(false)
        scope.launch {
            stateManager.setState(
                status = TunnelStatus.DISCONNECTING,
                detail = "Closing active tunnel and restoring routing..."
            )
            teardownAllEngines(silent = false)
            dataUsageManager.onDisconnected()
            stateManager.setState(
                status = TunnelStatus.DISCONNECTED,
                headline = "DISCONNECTED",
                detail = "Tunnel closed cleanly",
                serverLabel = null,
                error = null
            )
            stateManager.appendLog(LogLevel.INFO, "ENGINE", "VPN disconnected cleanly.")
        }
    }

    private suspend fun connectPrivateOpenVpnWithFailover() {
        val selected = openVpnConfigManager.getSelectedProfilesForFailover()
        if (selected.isEmpty()) {
            stateManager.setState(
                status = TunnelStatus.ERROR,
                protocol = TunnelProtocol.OPENVPN,
                detail = "Select at least one valid .ovpn profile in Private Server.",
                error = "No Private Server configuration selected."
            )
            stateManager.appendLog(LogLevel.WARN, "OPENVPN", "Connect aborted: zero valid .ovpn profiles selected.")
            return
        }

        val settings = settingsStorage.settings.value
        val maxRetriesPerNode = settings.retryAttempts.coerceIn(0, 2)
        var lastError = "All selected OpenVPN configurations failed."

        for ((index, profile) in selected.withIndex()) {
            for (attempt in 0..maxRetriesPerNode) {
                val attemptLabel = if (selected.size > 1) {
                    "[${index + 1}/${selected.size}] ${profile.name}"
                } else {
                    profile.name
                }
                stateManager.setState(
                    status = TunnelStatus.CONNECTING,
                    protocol = TunnelProtocol.OPENVPN,
                    detail = "Connecting $attemptLabel (${profile.proto} ${profile.remoteHost}:${profile.remotePort})...",
                    serverLabel = profile.name
                )
                stateManager.appendLog(LogLevel.INFO, "OPENVPN", "Starting $attemptLabel (${profile.fileName})")

                if (profile.certExpiredWarning != null) {
                    stateManager.appendLog(LogLevel.WARN, "OPENVPN", profile.certExpiredWarning)
                }
                if (profile.unsupportedDirectives.isNotEmpty()) {
                    stateManager.appendLog(
                        LogLevel.WARN,
                        "OPENVPN",
                        "Unsupported directives noticed: ${profile.unsupportedDirectives.joinToString()}"
                    )
                }

                val result = connectSingleOpenVpn(profile, settings.connectionTimeoutSec, settings.customDns, settings.killSwitchEnabled)
                if (result.isSuccess) {
                    return
                }
                lastError = result.exceptionOrNull()?.message ?: "OpenVPN connection failed"
                stateManager.appendLog(LogLevel.ERROR, "OPENVPN", "$attemptLabel failed: $lastError")
                teardownOpenVpnOnly()
                delay(500L)
            }
        }

        dataUsageManager.onDisconnected()
        stateManager.setState(
            status = TunnelStatus.ERROR,
            protocol = TunnelProtocol.OPENVPN,
            detail = lastError,
            serverLabel = null,
            error = lastError
        )
    }

    private suspend fun connectSingleOpenVpn(
        profile: OpenVpnProfileItem,
        timeoutSec: Int,
        fallbackDns: String,
        killSwitch: Boolean
    ): Result<Unit> = runCatching {
        val initialSeq = OpenVpnRuntimeState.snapshot.value.connectionSeq
        val intent = UltraOpenVpnService.connectIntent(
            context = appContext,
            rawConfig = profile.rawConfig,
            serverName = profile.name,
            fallbackDns = fallbackDns,
            killSwitch = killSwitch
        )
        startForegroundServiceCompat(intent)

        val deadline = System.currentTimeMillis() + (timeoutSec * 1000L)
        var lastNote = ""
        while (System.currentTimeMillis() < deadline) {
            val snap = OpenVpnRuntimeState.snapshot.value
            if (snap.statusNote.isNotBlank() && snap.statusNote != lastNote) {
                lastNote = snap.statusNote
                stateManager.setState(
                    status = TunnelStatus.CONNECTING,
                    protocol = TunnelProtocol.OPENVPN,
                    detail = lastNote,
                    serverLabel = profile.name
                )
            }
            if (snap.connected && snap.connectionSeq > initialSeq) {
                // Verify real tunnel traffic & DNS before turning green!
                stateManager.setState(
                    status = TunnelStatus.CONNECTING,
                    protocol = TunnelProtocol.OPENVPN,
                    detail = "Verifying OpenVPN tunnel DNS & HTTPS traffic...",
                    serverLabel = profile.name
                )
                val verification = IpVerificationClient.verifyTunnelConnectivity()
                ovpnBaselineTotalRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
                ovpnBaselineTotalTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
                dataUsageManager.resetSessionBaseline()

                if (verification.isSuccess) {
                    val info = verification.getOrThrow()
                    _lastIpVerification.value = info
                    stateManager.setState(
                        status = TunnelStatus.CONNECTED,
                        protocol = TunnelProtocol.OPENVPN,
                        detail = "Verified tunnel • DNS ${info.dnsLatencyMs}ms • Exit ${info.ip}",
                        serverLabel = profile.name
                    )
                    stateManager.appendLog(LogLevel.OK, "OPENVPN", "Verified connected via ${profile.name} -> ${info.ip}")
                } else {
                    stateManager.setState(
                        status = TunnelStatus.CONNECTED_NO_INTERNET,
                        protocol = TunnelProtocol.OPENVPN,
                        headline = "CONNECTED — NO INTERNET",
                        detail = verification.exceptionOrNull()?.message ?: "OpenVPN tunnel up, internet unreachable",
                        serverLabel = profile.name,
                        error = "Tunnel established without internet access"
                    )
                    stateManager.appendLog(LogLevel.WARN, "OPENVPN", "Tunnel up, but internet verification failed.")
                }
                startStatsPolling(TunnelProtocol.OPENVPN)
                return@runCatching
            }
            if (!snap.connecting && !snap.connected && !snap.errorMessage.isNullOrBlank()) {
                throw IllegalStateException(snap.errorMessage)
            }
            delay(300L)
        }
        throw IllegalStateException("OpenVPN connection timed out after ${timeoutSec}s.")
    }

    private suspend fun connectPublicServer() {
        val settings = settingsStorage.settings.value
        val mode = _selectedPublicMode.value
        val selectedId = _selectedPublicServerId.value

        stateManager.setState(
            status = TunnelStatus.AUTO_SELECTING,
            detail = "Evaluating ${mode.label} availability..."
        )

        val allPublic = _torNodes.value + _wireGuardServers.value
        // Preserve manual selection unless Auto Select / Fastest / Stable / Global / mode requires selection
        val manualPick = selectedId?.let { id -> allPublic.firstOrNull { it.id == id } }
        val chosen = when (mode) {
            PublicServerMode.TOR -> {
                if (manualPick != null && manualPick.isOpenSourceTor()) manualPick
                else ServerLatencyProber.selectBestServer(_torNodes.value, mode, settings.preferFastest, settings.preferStable)
            }
            PublicServerMode.WIREGUARD -> {
                val wgList = _wireGuardServers.value
                if (wgList.isEmpty()) {
                    stateManager.setState(
                        status = TunnelStatus.ERROR,
                        protocol = TunnelProtocol.WIREGUARD,
                        detail = "No WireGuard server configured. Import a .conf / QR code or configure a Worker node.",
                        error = "WireGuard infrastructure not provisioned."
                    )
                    stateManager.appendLog(LogLevel.WARN, "WIREGUARD", "No WireGuard endpoints provisioned.")
                    return
                }
                if (manualPick != null && !manualPick.isOpenSourceTor() && !settings.autoServerSelection) {
                    manualPick
                } else {
                    ServerLatencyProber.selectBestServer(wgList, mode, settings.preferFastest, settings.preferStable)
                }
            }
            PublicServerMode.FASTEST,
            PublicServerMode.STABLE,
            PublicServerMode.GLOBAL,
            PublicServerMode.AUTO_SELECT -> {
                ServerLatencyProber.selectBestServer(allPublic, mode, settings.preferFastest, settings.preferStable)
            }
        }

        if (chosen == null) {
            stateManager.setState(
                status = TunnelStatus.ERROR,
                detail = "No usable Public Server available for ${mode.label}.",
                error = "No server available."
            )
            return
        }

        if (chosen.isOpenSourceTor()) {
            connectTorServer(chosen)
        } else {
            connectWireGuardServer(chosen)
        }
    }

    private suspend fun connectTorServer(node: VpnServerProfile) {
        val settings = settingsStorage.settings.value
        stateManager.setState(
            status = TunnelStatus.CONNECTING,
            protocol = TunnelProtocol.TOR,
            detail = "Bootstrapping Tor circuit (${node.countryCode})...",
            serverLabel = node.name
        )
        stateManager.appendLog(LogLevel.INFO, "TOR", "Starting Tor circuit for ${node.name}")

        val initialSeq = OpenSourceVpnState.snapshot.value.connectionSeq
        val intent = OpenSourceVpnService.connectIntent(
            context = appContext,
            countryCode = node.countryCode,
            killSwitch = settings.killSwitchEnabled,
            timeoutSec = settings.connectionTimeoutSec.coerceAtLeast(35)
        )
        startForegroundServiceCompat(intent)

        val deadline = System.currentTimeMillis() + (settings.connectionTimeoutSec.coerceAtLeast(40) * 1000L)
        var lastNote = ""
        while (System.currentTimeMillis() < deadline) {
            val snap = OpenSourceVpnState.snapshot.value
            if (snap.statusNote.isNotBlank() && snap.statusNote != lastNote) {
                lastNote = snap.statusNote
                stateManager.setState(
                    status = TunnelStatus.CONNECTING,
                    protocol = TunnelProtocol.TOR,
                    detail = lastNote,
                    serverLabel = node.name
                )
            }
            if (snap.connected && snap.connectionSeq > initialSeq) {
                dataUsageManager.resetSessionBaseline()
                val verification = IpVerificationClient.verifyTunnelConnectivity(
                    socksPort = snap.socksPort.takeIf { it > 0 }
                )
                if (verification.isSuccess) {
                    val info = verification.getOrThrow()
                    _lastIpVerification.value = info
                    stateManager.setState(
                        status = TunnelStatus.CONNECTED,
                        protocol = TunnelProtocol.TOR,
                        detail = "Verified Tor exit ${info.ip} (${info.countryCode})",
                        serverLabel = node.name
                    )
                    stateManager.appendLog(LogLevel.OK, "TOR", "Verified Tor exit IP ${info.ip} via ${node.name}")
                } else {
                    stateManager.setState(
                        status = TunnelStatus.CONNECTED_NO_INTERNET,
                        protocol = TunnelProtocol.TOR,
                        headline = "CONNECTED — NO INTERNET",
                        detail = verification.exceptionOrNull()?.message ?: "Tor circuit active, exit unreachable",
                        serverLabel = node.name,
                        error = "Tor circuit active without exit connectivity"
                    )
                    stateManager.appendLog(LogLevel.WARN, "TOR", "Tor circuit active but internet verification failed.")
                }
                startStatsPolling(TunnelProtocol.TOR)
                return
            }
            if (!snap.connecting && !snap.connected && !snap.errorMessage.isNullOrBlank()) {
                val err = snap.errorMessage
                markServerFailed(node.id)
                dataUsageManager.onDisconnected()
                stateManager.setState(
                    status = TunnelStatus.ERROR,
                    protocol = TunnelProtocol.TOR,
                    detail = err,
                    serverLabel = null,
                    error = err
                )
                stateManager.appendLog(LogLevel.ERROR, "TOR", "Tor failed: $err")
                return
            }
            delay(300L)
        }

        teardownTorOnly()
        markServerFailed(node.id)
        dataUsageManager.onDisconnected()
        val timeoutMsg = "Tor bootstrap timed out."
        stateManager.setState(
            status = TunnelStatus.ERROR,
            protocol = TunnelProtocol.TOR,
            detail = timeoutMsg,
            serverLabel = null,
            error = timeoutMsg
        )
        stateManager.appendLog(LogLevel.ERROR, "TOR", timeoutMsg)
    }

    private suspend fun connectWireGuardServer(server: VpnServerProfile) {
        val settings = settingsStorage.settings.value
        stateManager.setState(
            status = TunnelStatus.CONNECTING,
            protocol = TunnelProtocol.WIREGUARD,
            detail = "Starting WireGuard tunnel (${server.endpoint})...",
            serverLabel = server.name
        )
        stateManager.appendLog(LogLevel.INFO, "WIREGUARD", "Bringing up interface for ${server.name}")

        try {
            val rawConf = server.toWireGuardConfigString()
            val config = ByteArrayInputStream(rawConf.toByteArray(Charsets.UTF_8)).use {
                Config.parse(it)
            }
            withContext(Dispatchers.IO) {
                if (wgBackend.getState(wgTunnel) == Tunnel.State.UP) {
                    wgBackend.setState(wgTunnel, Tunnel.State.DOWN, null)
                }
                wgBackend.setState(wgTunnel, Tunnel.State.UP, config)
            }

            // Generate a tiny outbound query through the active tunnel to prompt Noise handshake,
            // then verify BOTH recent peer handshake and RX bytes > 0!
            stateManager.setState(
                status = TunnelStatus.CONNECTING,
                protocol = TunnelProtocol.WIREGUARD,
                detail = "Awaiting WireGuard peer handshake...",
                serverLabel = server.name
            )

            val handshakeDeadline = System.currentTimeMillis() + (settings.connectionTimeoutSec.coerceAtMost(20) * 1000L)
            var handshakeOk = false
            var rxPositive = false
            var triggerStarted = false

            while (System.currentTimeMillis() < handshakeDeadline) {
                if (!triggerStarted) {
                    triggerStarted = true
                    scope.launch { IpVerificationClient.verifyTunnelConnectivity() }
                }
                val stats = withContext(Dispatchers.IO) {
                    runCatching { wgBackend.getStatistics(wgTunnel) }.getOrNull()
                }
                if (stats != null) {
                    val peers = stats.peers()
                    val latestHandshake = peers.mapNotNull { stats.peer(it)?.latestHandshakeEpochMillis() }.maxOrNull() ?: 0L
                    val ageMs = if (latestHandshake > 0L) (System.currentTimeMillis() - latestHandshake) else Long.MAX_VALUE
                    handshakeOk = latestHandshake > 0L && ageMs in 0L..180_000L
                    rxPositive = stats.totalRx() > 0L
                    if (handshakeOk && rxPositive) break
                }
                delay(450L)
            }

            if (!handshakeOk) {
                throw IllegalStateException(
                    "WireGuard peer handshake did not complete (${server.endpoint}). Verify server public key, endpoint UDP port, and peer registration."
                )
            }

            dataUsageManager.resetSessionBaseline()
            val verification = IpVerificationClient.verifyTunnelConnectivity()
            if (verification.isSuccess) {
                val info = verification.getOrThrow()
                _lastIpVerification.value = info
                stateManager.setState(
                    status = TunnelStatus.CONNECTED,
                    protocol = TunnelProtocol.WIREGUARD,
                    detail = "Handshake verified • DNS ${info.dnsLatencyMs}ms • Exit ${info.ip}",
                    serverLabel = server.name
                )
                stateManager.appendLog(LogLevel.OK, "WIREGUARD", "Verified handshake & traffic via ${server.name} -> ${info.ip}")
            } else {
                stateManager.setState(
                    status = TunnelStatus.CONNECTED_NO_INTERNET,
                    protocol = TunnelProtocol.WIREGUARD,
                    headline = "CONNECTED — NO INTERNET",
                    detail = verification.exceptionOrNull()?.message ?: "Handshake succeeded, but DNS/HTTPS unreachable",
                    serverLabel = server.name,
                    error = "WireGuard handshake active without internet access"
                )
                stateManager.appendLog(LogLevel.WARN, "WIREGUARD", "Handshake active but internet verification failed.")
            }
            startStatsPolling(TunnelProtocol.WIREGUARD)
        } catch (e: Exception) {
            Log.e(TAG, "WireGuard connect failed", e)
            teardownWireGuardOnly()
            markServerFailed(server.id)
            dataUsageManager.onDisconnected()
            val msg = e.message ?: "WireGuard tunnel failed."
            stateManager.setState(
                status = TunnelStatus.ERROR,
                protocol = TunnelProtocol.WIREGUARD,
                detail = msg,
                serverLabel = null,
                error = msg
            )
            stateManager.appendLog(LogLevel.ERROR, "WIREGUARD", msg)
        }
    }

    private suspend fun verifyActiveTunnelHealth() {
        val status = stateManager.tunnelStatus.value
        if (!status.isConnectedAny) return
        val proto = stateManager.activeProtocol.value
        val socksPort = if (proto == TunnelProtocol.TOR) {
            OpenSourceVpnState.snapshot.value.socksPort.takeIf { it > 0 }
        } else null
        val check = IpVerificationClient.verifyTunnelConnectivity(socksPort = socksPort)
        if (check.isSuccess) {
            val info = check.getOrThrow()
            _lastIpVerification.value = info
            if (status == TunnelStatus.CONNECTED_NO_INTERNET) {
                stateManager.setState(
                    status = TunnelStatus.CONNECTED,
                    protocol = proto,
                    detail = "Tunnel internet restored • Exit ${info.ip}"
                )
            }
        } else {
            stateManager.setState(
                status = TunnelStatus.CONNECTED_NO_INTERNET,
                protocol = proto,
                headline = "CONNECTED — NO INTERNET",
                detail = check.exceptionOrNull()?.message ?: "Internet unreachable through active tunnel",
                error = "No internet access through active tunnel"
            )
        }
    }

    private fun startStatsPolling(protocol: TunnelProtocol) {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive && stateManager.tunnelStatus.value.isConnectedAny) {
                val settings = settingsStorage.settings.value
                if (settings.trafficMonitoringEnabled) {
                    val (rx, tx) = when (protocol) {
                        TunnelProtocol.WIREGUARD -> {
                            runCatching {
                                val st = wgBackend.getStatistics(wgTunnel)
                                st.totalRx() to st.totalTx()
                            }.getOrDefault(0L to 0L)
                        }
                        TunnelProtocol.OPENVPN -> {
                            val ovpnStats = UltraOpenVpnService.currentServiceInstance?.sampleStats()
                            if (ovpnStats != null && (ovpnStats.first > 0L || ovpnStats.second > 0L)) {
                                ovpnStats
                            } else {
                                val rx = (TrafficStats.getTotalRxBytes() - ovpnBaselineTotalRx).coerceAtLeast(0L)
                                val tx = (TrafficStats.getTotalTxBytes() - ovpnBaselineTotalTx).coerceAtLeast(0L)
                                rx to tx
                            }
                        }
                        TunnelProtocol.TOR -> OpenSourceVpnState.sampleTraffic()
                    }
                    dataUsageManager.recordSample(totalSessionRx = rx, totalSessionTx = tx)
                }

                // Detect unexpected background engine death
                when (protocol) {
                    TunnelProtocol.TOR -> {
                        val snap = OpenSourceVpnState.snapshot.value
                        if (!snap.connected && !snap.connecting) {
                            handleUnexpectedDrop(snap.errorMessage ?: "Tor service stopped unexpectedly")
                            break
                        }
                    }
                    TunnelProtocol.OPENVPN -> {
                        val snap = OpenVpnRuntimeState.snapshot.value
                        if (!snap.connected && !snap.connecting) {
                            handleUnexpectedDrop(snap.errorMessage ?: "OpenVPN tunnel closed")
                            break
                        }
                    }
                    TunnelProtocol.WIREGUARD -> {
                        val wgUp = runCatching { wgBackend.getState(wgTunnel) == Tunnel.State.UP }.getOrDefault(false)
                        if (!wgUp) {
                            handleUnexpectedDrop("WireGuard tunnel went down")
                            break
                        }
                    }
                }
                delay(settings.pollingIntervalMs)
            }
        }
    }

    private fun handleUnexpectedDrop(reason: String) {
        statsJob?.cancel()
        dataUsageManager.onDisconnected()
        stateManager.setState(
            status = TunnelStatus.ERROR,
            detail = reason,
            serverLabel = null,
            error = reason
        )
        stateManager.appendLog(LogLevel.ERROR, "ENGINE", "Unexpected disconnect: $reason")
        if (settingsStorage.settings.value.autoReconnectEnabled) {
            scope.launch {
                delay(2000L)
                if (stateManager.tunnelStatus.value == TunnelStatus.ERROR) {
                    stateManager.appendLog(LogLevel.INFO, "ENGINE", "Auto-reconnecting VPN...")
                    connect(lastConnectCategory)
                }
            }
        }
    }

    private suspend fun teardownAllEngines(silent: Boolean) {
        statsJob?.cancel()
        statsJob = null
        teardownWireGuardOnly()
        teardownTorOnly()
        teardownOpenVpnOnly()
        if (!silent) delay(250L)
    }

    private suspend fun teardownWireGuardOnly() {
        withContext(Dispatchers.IO) {
            runCatching {
                if (wgBackend.getState(wgTunnel) != Tunnel.State.DOWN) {
                    wgBackend.setState(wgTunnel, Tunnel.State.DOWN, null)
                }
            }
        }
    }

    private fun teardownTorOnly() {
        val snap = OpenSourceVpnState.snapshot.value
        if (snap.connected || snap.connecting) {
            runCatching { appContext.startService(OpenSourceVpnService.disconnectIntent(appContext)) }
        }
        OpenSourceVpnState.markDisconnected()
    }

    private fun teardownOpenVpnOnly() {
        val snap = OpenVpnRuntimeState.snapshot.value
        if (snap.connected || snap.connecting) {
            runCatching { appContext.startService(UltraOpenVpnService.disconnectIntent(appContext)) }
        }
        OpenVpnRuntimeState.markDisconnected()
    }

    private fun startForegroundServiceCompat(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.startForegroundService(intent)
        } else {
            appContext.startService(intent)
        }
    }

    private fun markServerFailed(serverId: String) {
        val now = System.currentTimeMillis()
        _wireGuardServers.value = _wireGuardServers.value.map {
            if (it.id == serverId) it.copy(lastFailedAtMillis = now) else it
        }
        _torNodes.value = _torNodes.value.map {
            if (it.id == serverId) it.copy(lastFailedAtMillis = now) else it
        }
    }

    private fun registerNetworkCallback() {
        runCatching {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(req, networkCallback)
        }
    }

    companion object {
        private const val TAG = "VpnEngineManager"

        fun generateWireGuardKeyPair(): GeneratedWireGuardKeys {
            val kp = KeyPair()
            return GeneratedWireGuardKeys(
                privateKey = kp.privateKey.toBase64(),
                publicKey = kp.publicKey.toBase64()
            )
        }
    }
}
