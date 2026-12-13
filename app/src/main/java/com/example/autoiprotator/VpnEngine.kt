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
import com.example.autoiprotator.model.Ipv6Handling
import com.example.autoiprotator.model.LogLevel
import com.example.autoiprotator.model.OpenVpnProfileItem
import com.example.autoiprotator.model.PreferredProtocol
import com.example.autoiprotator.model.PublicServerMode
import com.example.autoiprotator.model.ServerCategory
import com.example.autoiprotator.model.TunnelProtocol
import com.example.autoiprotator.model.TunnelStatus
import com.example.autoiprotator.model.VpnServerProfile
import com.example.autoiprotator.model.formatRotationIntervalLabel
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
import kotlinx.coroutines.currentCoroutineContext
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
    private val rotateGuard = AtomicBoolean(false)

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
    private var durationJob: Job? = null
    private var rotationJob: Job? = null
    private var activeConnectJob: Job? = null
    private var lastConnectCategory: ServerCategory = settingsStorage.getLastServerCategory()
    private var activeOvpnProfileId: String? = null
    private var activeWireGuardServerId: String? = null
    private var connectedAtMillis: Long = 0L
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
        refreshBaselinePublicIp()
    }

    fun getVpnPermissionIntent(): Intent? = VpnService.prepare(appContext)

    fun refreshBaselinePublicIp() {
        if (stateManager.tunnelStatus.value.isConnectedAny) return
        scope.launch {
            IpVerificationClient.verifyTunnelConnectivity().onSuccess { info ->
                stateManager.setOriginalIpBeforeConnect(info.ip)
                stateManager.setCurrentPublicIp(info.ip)
            }
        }
    }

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

    fun resolveEffectiveCategory(requested: ServerCategory): ServerCategory {
        return when (settingsStorage.settings.value.preferredProtocol) {
            PreferredProtocol.OPENVPN -> ServerCategory.PRIVATE
            PreferredProtocol.TOR -> {
                setPublicMode(PublicServerMode.TOR)
                ServerCategory.PUBLIC
            }
            PreferredProtocol.WIREGUARD -> {
                setPublicMode(PublicServerMode.WIREGUARD)
                ServerCategory.PUBLIC
            }
            PreferredProtocol.AUTO -> requested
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

        val effectiveCategory = resolveEffectiveCategory(category)
        lastConnectCategory = effectiveCategory
        settingsStorage.setLastServerCategory(effectiveCategory)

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

                // Capture real baseline public IP before opening VPN if not yet captured
                if (stateManager.originalIpBeforeConnect.value.isNullOrBlank()) {
                    stateManager.setState(
                        status = TunnelStatus.CONNECTING,
                        detail = "Recording original public IP..."
                    )
                    IpVerificationClient.verifyTunnelConnectivity().onSuccess { info ->
                        stateManager.setOriginalIpBeforeConnect(info.ip)
                        stateManager.setCurrentPublicIp(info.ip)
                    }
                }

                // Enforce strictly single active tunnel before starting next engine
                teardownAllEngines(silent = true)

                when (effectiveCategory) {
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
        rotateGuard.set(false)
        scope.launch {
            stateManager.setState(
                status = TunnelStatus.DISCONNECTING,
                detail = "Closing active tunnel and restoring routing..."
            )
            teardownAllEngines(silent = false)
            dataUsageManager.onDisconnected()
            stateManager.setRotationState(rotating = false, statusText = "Idle", countdownSec = null)
            stateManager.setState(
                status = TunnelStatus.DISCONNECTED,
                headline = "DISCONNECTED",
                detail = "Tunnel closed cleanly",
                serverLabel = null,
                serverLocation = null,
                error = null
            )
            stateManager.appendLog(LogLevel.INFO, "ENGINE", "VPN disconnected cleanly.")
            refreshBaselinePublicIp()
        }
    }

    fun notifyRotationSettingsChanged() {
        if (stateManager.tunnelStatus.value.isConnectedAny) {
            restartAutoRotationLoop()
        } else {
            val s = settingsStorage.settings.value
            val label = if (s.autoIpRotationEnabled) {
                "Armed (${formatRotationIntervalLabel(s.rotationIntervalSec)})"
            } else {
                "Manual"
            }
            stateManager.setRotationState(rotating = false, statusText = label, countdownSec = null)
        }
    }

    fun rotateIpNow() {
        val status = stateManager.tunnelStatus.value
        if (!status.isConnectedAny) {
            stateManager.appendLog(LogLevel.WARN, "ROTATION", "Connect VPN before rotating IP.")
            return
        }
        if (!rotateGuard.compareAndSet(false, true)) {
            stateManager.appendLog(LogLevel.WARN, "ROTATION", "IP rotation already in progress.")
            return
        }
        scope.launch {
            try {
                performLiveIpRotation()
            } finally {
                rotateGuard.set(false)
                if (stateManager.tunnelStatus.value.isConnectedAny && settingsStorage.settings.value.autoIpRotationEnabled) {
                    val nextInterval = settingsStorage.settings.value.rotationIntervalSec
                    stateManager.setRotationState(
                        rotating = false,
                        statusText = if (nextInterval <= 0) "Auto (Unlimited)" else "Auto (${formatRotationIntervalLabel(nextInterval)})",
                        countdownSec = if (nextInterval > 0) nextInterval else null
                    )
                }
            }
        }
    }

    private suspend fun performLiveIpRotation() {
        val protocol = stateManager.activeProtocol.value
        val prevIp = stateManager.currentPublicIp.value ?: _lastIpVerification.value?.ip ?: "Unknown"
        val prevServer = stateManager.activeServerLabel.value ?: protocol.displayName
        val settings = settingsStorage.settings.value
        val blockIpv6 = settings.ipv6Handling == Ipv6Handling.BLOCK_LEAKS

        stateManager.setRotationState(rotating = true, statusText = "Rotating IP...", countdownSec = null)
        stateManager.appendLog(LogLevel.INFO, "ROTATION", "Initiating live IP rotation on ${protocol.displayName} (from $prevIp)...")

        when (protocol) {
            TunnelProtocol.TOR -> {
                val torList = _torNodes.value
                val currentId = _selectedPublicServerId.value ?: "tor_open_auto"
                val curIdx = torList.indexOfFirst { it.id == currentId }
                val nextNode = if (torList.size > 1 && curIdx >= 0) {
                    torList[(curIdx + 1) % torList.size]
                } else {
                    torList.firstOrNull() ?: return
                }

                _selectedPublicServerId.value = nextNode.id
                val initialSeq = OpenSourceVpnState.snapshot.value.connectionSeq
                startForegroundServiceCompat(
                    OpenSourceVpnService.rotateIntent(
                        context = appContext,
                        countryCode = nextNode.countryCode,
                        killSwitch = settings.killSwitchEnabled,
                        blockIpv6Leaks = blockIpv6
                    )
                )

                val deadline = System.currentTimeMillis() + (settings.connectionTimeoutSec.coerceAtLeast(35) * 1000L)
                var rotatedOk = false
                while (
                    System.currentTimeMillis() < deadline &&
                    currentCoroutineContext().isActive
                ) {
                    val snap = OpenSourceVpnState.snapshot.value
                    if (snap.connected && snap.connectionSeq > initialSeq) {
                        val verify = IpVerificationClient.verifyTunnelConnectivity(
                            socksPort = snap.socksPort.takeIf { it > 0 }
                        )
                        if (verify.isSuccess) {
                            val info = verify.getOrThrow()
                            _lastIpVerification.value = info
                            stateManager.setNewVpnIp(info.ip)
                            val changed = info.ip != prevIp && info.ip.isNotBlank()
                            val loc = listOf(info.city, info.countryName).filter { it.isNotBlank() }.joinToString(", ")
                            stateManager.setState(
                                status = TunnelStatus.CONNECTED,
                                protocol = TunnelProtocol.TOR,
                                detail = "Verified Tor exit ${info.ip} (${info.countryCode})",
                                serverLabel = nextNode.name,
                                serverLocation = loc.ifBlank { nextNode.countryName }
                            )
                            val msg = if (changed) {
                                "Rotated $prevIp -> ${info.ip}"
                            } else {
                                "Circuit switched (${nextNode.countryCode}); exit IP remained ${info.ip}"
                            }
                            stateManager.recordRotationEvent(
                                fromServer = prevServer,
                                toServer = nextNode.name,
                                fromIp = prevIp,
                                toIp = info.ip,
                                ipChanged = changed,
                                verified = true,
                                message = msg
                            )
                            stateManager.setRotationState(rotating = false, statusText = msg)
                            stateManager.appendLog(if (changed) LogLevel.OK else LogLevel.WARN, "ROTATION", msg)
                            rotatedOk = true
                            break
                        }
                    }
                    if (!snap.connecting && !snap.connected && !snap.errorMessage.isNullOrBlank()) {
                        val err = snap.errorMessage
                        stateManager.recordRotationEvent(prevServer, nextNode.name, prevIp, prevIp, false, false, err)
                        stateManager.setRotationState(rotating = false, statusText = "Rotation failed: $err")
                        stateManager.appendLog(LogLevel.ERROR, "ROTATION", err)
                        return
                    }
                    delay(300L)
                }
                if (!rotatedOk) {
                    val timeoutMsg = "Tor exit rotation timed out."
                    stateManager.recordRotationEvent(prevServer, nextNode.name, prevIp, prevIp, false, false, timeoutMsg)
                    stateManager.setRotationState(rotating = false, statusText = timeoutMsg)
                    stateManager.appendLog(LogLevel.ERROR, "ROTATION", timeoutMsg)
                }
            }

            TunnelProtocol.OPENVPN -> {
                val pool = openVpnConfigManager.getSelectedProfilesForFailover().ifEmpty {
                    openVpnConfigManager.profiles.value.filter { it.parseError == null }
                }
                if (pool.size < 2) {
                    val msg = "Select at least 2 .ovpn profiles to rotate OpenVPN IPs."
                    stateManager.recordRotationEvent(prevServer, prevServer, prevIp, prevIp, false, false, msg)
                    stateManager.setRotationState(rotating = false, statusText = msg)
                    stateManager.appendLog(LogLevel.WARN, "ROTATION", msg)
                    return
                }
                val curIdx = pool.indexOfFirst { it.id == activeOvpnProfileId }
                val nextProfile = pool[(curIdx + 1) % pool.size]
                teardownOpenVpnOnly()
                delay(350L)
                val res = connectSingleOpenVpn(
                    profile = nextProfile,
                    timeoutSec = settings.connectionTimeoutSec,
                    fallbackDns = settings.customDns,
                    killSwitch = settings.killSwitchEnabled,
                    blockIpv6Leaks = blockIpv6
                )
                if (res.isSuccess) {
                    val newIp = stateManager.currentPublicIp.value ?: prevIp
                    val changed = newIp != prevIp && newIp.isNotBlank()
                    val msg = if (changed) "Rotated $prevIp -> $newIp" else "Switched to ${nextProfile.name} ($newIp)"
                    stateManager.recordRotationEvent(prevServer, nextProfile.name, prevIp, newIp, changed, true, msg)
                    stateManager.setRotationState(rotating = false, statusText = msg)
                } else {
                    val err = res.exceptionOrNull()?.message ?: "OpenVPN rotation failed"
                    stateManager.recordRotationEvent(prevServer, nextProfile.name, prevIp, prevIp, false, false, err)
                    stateManager.setRotationState(rotating = false, statusText = err)
                }
            }

            TunnelProtocol.WIREGUARD -> {
                val peers = _wireGuardServers.value
                if (peers.size < 2) {
                    val msg = "Add >=2 WireGuard peers (or use Tor / .ovpn) to rotate IPs."
                    stateManager.recordRotationEvent(prevServer, prevServer, prevIp, prevIp, false, false, msg)
                    stateManager.setRotationState(rotating = false, statusText = msg)
                    stateManager.appendLog(LogLevel.WARN, "ROTATION", msg)
                    return
                }
                val curIdx = peers.indexOfFirst { it.id == activeWireGuardServerId }
                val nextPeer = peers[(curIdx + 1) % peers.size]
                _selectedPublicServerId.value = nextPeer.id
                teardownWireGuardOnly()
                connectWireGuardServer(nextPeer)
                val newIp = stateManager.currentPublicIp.value ?: prevIp
                val ok = stateManager.tunnelStatus.value == TunnelStatus.CONNECTED
                val changed = ok && newIp != prevIp && newIp.isNotBlank()
                val msg = if (ok) {
                    if (changed) "Rotated $prevIp -> $newIp" else "Switched peer (${nextPeer.name}); IP $newIp"
                } else {
                    stateManager.errorMessage.value ?: "WireGuard peer switch failed"
                }
                stateManager.recordRotationEvent(prevServer, nextPeer.name, prevIp, newIp, changed, ok, msg)
                stateManager.setRotationState(rotating = false, statusText = msg)
            }
        }
    }

    private suspend fun connectPrivateOpenVpnWithFailover() {
        val selected = openVpnConfigManager.getSelectedProfilesForFailover()
        if (selected.isEmpty()) {
            stateManager.setState(
                status = TunnelStatus.ERROR,
                protocol = TunnelProtocol.OPENVPN,
                detail = "Select at least one valid .ovpn profile in Servers.",
                error = "No OpenVPN configuration selected."
            )
            stateManager.appendLog(LogLevel.WARN, "OPENVPN", "Connect aborted: zero valid .ovpn profiles selected.")
            return
        }

        val settings = settingsStorage.settings.value
        val maxRetriesPerNode = settings.retryAttempts.coerceIn(0, 2)
        val blockIpv6 = settings.ipv6Handling == Ipv6Handling.BLOCK_LEAKS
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
                    serverLabel = profile.name,
                    serverLocation = profile.countryName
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

                val result = connectSingleOpenVpn(
                    profile = profile,
                    timeoutSec = settings.connectionTimeoutSec,
                    fallbackDns = settings.customDns,
                    killSwitch = settings.killSwitchEnabled,
                    blockIpv6Leaks = blockIpv6
                )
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
            serverLocation = null,
            error = lastError
        )
    }

    private suspend fun connectSingleOpenVpn(
        profile: OpenVpnProfileItem,
        timeoutSec: Int,
        fallbackDns: String,
        killSwitch: Boolean,
        blockIpv6Leaks: Boolean
    ): Result<Unit> = runCatching {
        val initialSeq = OpenVpnRuntimeState.snapshot.value.connectionSeq
        val intent = UltraOpenVpnService.connectIntent(
            context = appContext,
            rawConfig = profile.rawConfig,
            serverName = profile.name,
            fallbackDns = fallbackDns,
            killSwitch = killSwitch,
            blockIpv6Leaks = blockIpv6Leaks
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
                    serverLabel = profile.name,
                    serverLocation = profile.countryName
                )
            }
            if (snap.connected && snap.connectionSeq > initialSeq) {
                stateManager.setState(
                    status = TunnelStatus.CONNECTING,
                    protocol = TunnelProtocol.OPENVPN,
                    detail = "Verifying OpenVPN tunnel DNS & HTTPS traffic...",
                    serverLabel = profile.name,
                    serverLocation = profile.countryName
                )
                val verification = IpVerificationClient.verifyTunnelConnectivity()
                ovpnBaselineTotalRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
                ovpnBaselineTotalTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
                dataUsageManager.resetSessionBaseline()
                activeOvpnProfileId = profile.id

                if (verification.isSuccess) {
                    val info = verification.getOrThrow()
                    _lastIpVerification.value = info
                    stateManager.setNewVpnIp(info.ip)
                    val loc = listOf(info.city, info.countryName).filter { it.isNotBlank() }.joinToString(", ")
                    stateManager.setState(
                        status = TunnelStatus.CONNECTED,
                        protocol = TunnelProtocol.OPENVPN,
                        detail = "Verified tunnel • DNS ${info.dnsLatencyMs}ms • Exit ${info.ip}",
                        serverLabel = profile.name,
                        serverLocation = loc.ifBlank { profile.countryName }
                    )
                    stateManager.appendLog(LogLevel.OK, "OPENVPN", "Verified connected via ${profile.name} -> ${info.ip}")
                } else {
                    stateManager.setState(
                        status = TunnelStatus.CONNECTED_NO_INTERNET,
                        protocol = TunnelProtocol.OPENVPN,
                        headline = "CONNECTED — NO INTERNET",
                        detail = verification.exceptionOrNull()?.message ?: "OpenVPN tunnel up, internet unreachable",
                        serverLabel = profile.name,
                        serverLocation = profile.countryName,
                        error = "Tunnel established without internet access"
                    )
                    stateManager.appendLog(LogLevel.WARN, "OPENVPN", "Tunnel up, but internet verification failed.")
                }
                onConnectedStarted(TunnelProtocol.OPENVPN)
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
        val blockIpv6 = settings.ipv6Handling == Ipv6Handling.BLOCK_LEAKS
        stateManager.setState(
            status = TunnelStatus.CONNECTING,
            protocol = TunnelProtocol.TOR,
            detail = "Bootstrapping Tor circuit (${node.countryCode})...",
            serverLabel = node.name,
            serverLocation = listOf(node.city, node.countryName).filter { it.isNotBlank() }.joinToString(", ")
        )
        stateManager.appendLog(LogLevel.INFO, "TOR", "Starting Tor circuit for ${node.name}")

        val initialSeq = OpenSourceVpnState.snapshot.value.connectionSeq
        val intent = OpenSourceVpnService.connectIntent(
            context = appContext,
            countryCode = node.countryCode,
            killSwitch = settings.killSwitchEnabled,
            blockIpv6Leaks = blockIpv6,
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
                    stateManager.setNewVpnIp(info.ip)
                    val loc = listOf(info.city, info.countryName).filter { it.isNotBlank() }.joinToString(", ")
                    stateManager.setState(
                        status = TunnelStatus.CONNECTED,
                        protocol = TunnelProtocol.TOR,
                        detail = "Verified Tor exit ${info.ip} (${info.countryCode})",
                        serverLabel = node.name,
                        serverLocation = loc.ifBlank { node.countryName }
                    )
                    stateManager.appendLog(LogLevel.OK, "TOR", "Verified Tor exit IP ${info.ip} via ${node.name}")
                } else {
                    stateManager.setState(
                        status = TunnelStatus.CONNECTED_NO_INTERNET,
                        protocol = TunnelProtocol.TOR,
                        headline = "CONNECTED — NO INTERNET",
                        detail = verification.exceptionOrNull()?.message ?: "Tor circuit active, exit unreachable",
                        serverLabel = node.name,
                        serverLocation = node.countryName,
                        error = "Tor circuit active without exit connectivity"
                    )
                    stateManager.appendLog(LogLevel.WARN, "TOR", "Tor circuit active but internet verification failed.")
                }
                onConnectedStarted(TunnelProtocol.TOR)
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
                    serverLocation = null,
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
            serverLocation = null,
            error = timeoutMsg
        )
        stateManager.appendLog(LogLevel.ERROR, "TOR", timeoutMsg)
    }

    private suspend fun connectWireGuardServer(server: VpnServerProfile) {
        val settings = settingsStorage.settings.value
        val blockIpv6 = settings.ipv6Handling == Ipv6Handling.BLOCK_LEAKS
        stateManager.setState(
            status = TunnelStatus.CONNECTING,
            protocol = TunnelProtocol.WIREGUARD,
            detail = "Starting WireGuard tunnel (${server.endpoint})...",
            serverLabel = server.name,
            serverLocation = listOf(server.city, server.countryName).filter { it.isNotBlank() }.joinToString(", ")
        )
        stateManager.appendLog(LogLevel.INFO, "WIREGUARD", "Bringing up interface for ${server.name}")

        try {
            val rawConf = server.toWireGuardConfigString(
                overrideDns = settings.customDns,
                blockIpv6Leaks = blockIpv6
            )
            val config = ByteArrayInputStream(rawConf.toByteArray(Charsets.UTF_8)).use {
                Config.parse(it)
            }
            withContext(Dispatchers.IO) {
                if (wgBackend.getState(wgTunnel) == Tunnel.State.UP) {
                    wgBackend.setState(wgTunnel, Tunnel.State.DOWN, null)
                }
                wgBackend.setState(wgTunnel, Tunnel.State.UP, config)
            }
            activeWireGuardServerId = server.id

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
                stateManager.setNewVpnIp(info.ip)
                val loc = listOf(info.city, info.countryName).filter { it.isNotBlank() }.joinToString(", ")
                stateManager.setState(
                    status = TunnelStatus.CONNECTED,
                    protocol = TunnelProtocol.WIREGUARD,
                    detail = "Handshake verified • DNS ${info.dnsLatencyMs}ms • Exit ${info.ip}",
                    serverLabel = server.name,
                    serverLocation = loc.ifBlank { server.countryName }
                )
                stateManager.appendLog(LogLevel.OK, "WIREGUARD", "Verified handshake & traffic via ${server.name} -> ${info.ip}")
            } else {
                stateManager.setState(
                    status = TunnelStatus.CONNECTED_NO_INTERNET,
                    protocol = TunnelProtocol.WIREGUARD,
                    headline = "CONNECTED — NO INTERNET",
                    detail = verification.exceptionOrNull()?.message ?: "Handshake succeeded, but DNS/HTTPS unreachable",
                    serverLabel = server.name,
                    serverLocation = server.countryName,
                    error = "WireGuard handshake active without internet access"
                )
                stateManager.appendLog(LogLevel.WARN, "WIREGUARD", "Handshake active but internet verification failed.")
            }
            onConnectedStarted(TunnelProtocol.WIREGUARD)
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
                serverLocation = null,
                error = msg
            )
            stateManager.appendLog(LogLevel.ERROR, "WIREGUARD", msg)
        }
    }

    private fun onConnectedStarted(protocol: TunnelProtocol) {
        if (connectedAtMillis <= 0L) {
            connectedAtMillis = System.currentTimeMillis()
        }
        startStatsPolling(protocol)
        startSessionDurationTimer()
        restartAutoRotationLoop()
    }

    private fun startSessionDurationTimer() {
        durationJob?.cancel()
        durationJob = scope.launch {
            while (isActive && stateManager.tunnelStatus.value.isConnectedAny) {
                val elapsed = ((System.currentTimeMillis() - connectedAtMillis) / 1000L).coerceAtLeast(0L)
                stateManager.setSessionDurationSec(elapsed)
                delay(1000L)
            }
        }
    }

    private fun restartAutoRotationLoop() {
        rotationJob?.cancel()
        val settings = settingsStorage.settings.value
        if (!settings.autoIpRotationEnabled) {
            stateManager.setRotationState(rotating = false, statusText = "Manual", countdownSec = null)
            return
        }
        if (settings.rotationIntervalSec <= 0) {
            stateManager.setRotationState(
                rotating = false,
                statusText = "Auto (Unlimited — Hold Current IP)",
                countdownSec = null
            )
            return
        }
        stateManager.setRotationState(
            rotating = false,
            statusText = "Auto (${formatRotationIntervalLabel(settings.rotationIntervalSec)})",
            countdownSec = settings.rotationIntervalSec
        )
        rotationJob = scope.launch {
            while (isActive && stateManager.tunnelStatus.value.isConnectedAny) {
                val interval = settingsStorage.settings.value.rotationIntervalSec
                if (interval <= 0) {
                    stateManager.setRotationState(
                        rotating = false,
                        statusText = "Auto (Unlimited — Hold Current IP)",
                        countdownSec = null
                    )
                    return@launch
                }
                for (rem in interval downTo 1) {
                    if (!isActive || !stateManager.tunnelStatus.value.isConnectedAny) return@launch
                    if (!settingsStorage.settings.value.autoIpRotationEnabled) {
                        stateManager.setRotationState(rotating = false, statusText = "Manual", countdownSec = null)
                        return@launch
                    }
                    stateManager.setRotationState(
                        rotating = false,
                        countdownSec = rem
                    )
                    delay(1000L)
                }
                if (stateManager.tunnelStatus.value.isConnectedAny &&
                    settingsStorage.settings.value.autoIpRotationEnabled &&
                    rotateGuard.compareAndSet(false, true)
                ) {
                    try {
                        performLiveIpRotation()
                    } finally {
                        rotateGuard.set(false)
                    }
                }
            }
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
            stateManager.setNewVpnIp(info.ip)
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

                // Skip drop detection while manual/scheduled rotation is actively swapping nodes
                if (!rotateGuard.get()) {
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
                }
                delay(settings.pollingIntervalMs)
            }
        }
    }

    private fun handleUnexpectedDrop(reason: String) {
        statsJob?.cancel()
        durationJob?.cancel()
        rotationJob?.cancel()
        connectedAtMillis = 0L
        dataUsageManager.onDisconnected()
        stateManager.setState(
            status = TunnelStatus.ERROR,
            detail = reason,
            serverLabel = null,
            serverLocation = null,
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
        durationJob?.cancel()
        durationJob = null
        rotationJob?.cancel()
        rotationJob = null
        connectedAtMillis = 0L
        teardownWireGuardOnly()
        teardownTorOnly()
        teardownOpenVpnOnly()
        if (!silent) delay(250L)
    }

    private suspend fun teardownWireGuardOnly() {
        activeWireGuardServerId = null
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
        activeOvpnProfileId = null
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
