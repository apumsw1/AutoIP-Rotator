package com.example.autoiprotator.viewmodel

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.autoiprotator.GeneratedWireGuardKeys
import com.example.autoiprotator.UltraVpnApplication
import com.example.autoiprotator.VpnEngineManager
import com.example.autoiprotator.data.OpenVpnCredentialStatus
import com.example.autoiprotator.model.AppSettings
import com.example.autoiprotator.model.IpVerificationInfo
import com.example.autoiprotator.model.LogLevel
import com.example.autoiprotator.model.MainNavTab
import com.example.autoiprotator.model.PreferredProtocol
import com.example.autoiprotator.model.PublicServerMode
import com.example.autoiprotator.model.ServerCategory
import com.example.autoiprotator.model.ServerSource
import com.example.autoiprotator.model.TunnelProtocol
import com.example.autoiprotator.model.TunnelStatus
import com.example.autoiprotator.network.CloudflareWorkerApiClient
import com.example.autoiprotator.network.IpVerificationClient
import com.example.autoiprotator.network.ServerLatencyProber
import com.example.autoiprotator.vpn.OpenSourceVpnState
import com.example.autoiprotator.vpn.WireGuardConfigParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class VpnViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as UltraVpnApplication
    private val settingsStorage = app.settingsStorage
    private val credentialManager = app.credentialManager
    private val dataUsageManager = app.dataUsageManager
    private val openVpnConfigManager = app.openVpnConfigManager
    private val stateManager = app.connectionStateManager
    private val engine = app.vpnEngineManager

    val settings: StateFlow<AppSettings> = settingsStorage.settings
    val trafficMetrics = dataUsageManager.metrics
    val openVpnProfiles = openVpnConfigManager.profiles
    val tunnelStatus = stateManager.tunnelStatus
    val activeProtocol = stateManager.activeProtocol
    val statusHeadline = stateManager.statusHeadline
    val statusDetail = stateManager.statusDetail
    val activeServerLabel = stateManager.activeServerLabel
    val activeServerLocation = stateManager.activeServerLocation
    val errorMessage = stateManager.errorMessage
    val originalIpBeforeConnect = stateManager.originalIpBeforeConnect
    val currentPublicIp = stateManager.currentPublicIp
    val newVpnIp = stateManager.newVpnIp
    val sessionDurationSec = stateManager.sessionDurationSec
    val isRotating = stateManager.isRotating
    val rotationStatusText = stateManager.rotationStatusText
    val nextRotationCountdownSec = stateManager.nextRotationCountdownSec
    val rotationHistory = stateManager.rotationHistory
    val logs = stateManager.logs
    val waveSeq = stateManager.waveSeq
    val waveTargetConnected = stateManager.waveTargetConnected

    val wireGuardServers = engine.wireGuardServers
    val torNodes = engine.torNodes
    val selectedPublicMode = engine.selectedPublicMode
    val selectedPublicServerId = engine.selectedPublicServerId
    val lastIpVerification = engine.lastIpVerification

    // Default screen on launch: Dashboard tab + last or Public Server category
    private val _selectedBottomTab = MutableStateFlow(MainNavTab.ULTRA_VPN)
    val selectedBottomTab: StateFlow<MainNavTab> = _selectedBottomTab.asStateFlow()

    private val _selectedServerCategory = MutableStateFlow(settingsStorage.getLastServerCategory())
    val selectedServerCategory: StateFlow<ServerCategory> = _selectedServerCategory.asStateFlow()

    private val _showSettings = MutableStateFlow(false)
    val showSettings: StateFlow<Boolean> = _showSettings.asStateFlow()

    private val _showQrScanner = MutableStateFlow(false)
    val showQrScanner: StateFlow<Boolean> = _showQrScanner.asStateFlow()

    private val _credentialStatus = MutableStateFlow(credentialManager.getOpenVpnCredentialStatus())
    val credentialStatus: StateFlow<OpenVpnCredentialStatus> = _credentialStatus.asStateFlow()

    private val _isProbingPrivate = MutableStateFlow(false)
    val isProbingPrivate: StateFlow<Boolean> = _isProbingPrivate.asStateFlow()

    private val _isProbingPublic = MutableStateFlow(false)
    val isProbingPublic: StateFlow<Boolean> = _isProbingPublic.asStateFlow()

    private val _isVerifyingIp = MutableStateFlow(false)
    val isVerifyingIp: StateFlow<Boolean> = _isVerifyingIp.asStateFlow()

    private val _manualIpInfo = MutableStateFlow<IpVerificationInfo?>(null)
    val manualIpInfo: StateFlow<IpVerificationInfo?> = _manualIpInfo.asStateFlow()

    private val _uiNotice = MutableStateFlow<String?>(null)
    val uiNotice: StateFlow<String?> = _uiNotice.asStateFlow()

    private val _pendingConnectAfterPermission = MutableStateFlow(false)

    init {
        stateManager.appendLog(LogLevel.INFO, "SYSTEM", "ULTRA VPN initialized with ${openVpnProfiles.value.size} OpenVPN profiles.")
        probePrivateAvailability()
        probePublicServers()

        // Functional startup Auto Connect when user enabled it and Android VPN consent is already granted
        val s = settingsStorage.settings.value
        if (s.autoConnectOnLaunch && !tunnelStatus.value.isActiveOrBusy && engine.getVpnPermissionIntent() == null) {
            stateManager.appendLog(LogLevel.INFO, "STARTUP", "Auto Connect on Launch active; initiating tunnel.")
            engine.connect(_selectedServerCategory.value)
        }
    }

    fun selectBottomTab(tab: MainNavTab) {
        _selectedBottomTab.value = tab
    }

    fun openServersScreen() {
        _selectedBottomTab.value = MainNavTab.SERVERS
    }

    fun selectServerCategory(category: ServerCategory) {
        _selectedServerCategory.value = category
        settingsStorage.setLastServerCategory(category)
    }

    fun setShowSettings(show: Boolean) {
        _showSettings.value = show
    }

    fun setShowQrScanner(show: Boolean) {
        _showQrScanner.value = show
    }

    fun clearNotice() {
        _uiNotice.value = null
    }

    fun selectPublicMode(mode: PublicServerMode) {
        engine.setPublicMode(mode)
    }

    fun selectPublicServer(serverId: String) {
        engine.selectPublicServer(serverId)
        _selectedServerCategory.value = ServerCategory.PUBLIC
        settingsStorage.setLastServerCategory(ServerCategory.PUBLIC)
        settingsStorage.updateSettings {
            it.copy(
                preferredProtocol = if (serverId.startsWith("tor_open_")) PreferredProtocol.TOR else PreferredProtocol.WIREGUARD
            )
        }
    }

    fun probePublicServers() {
        viewModelScope.launch {
            _isProbingPublic.value = true
            engine.probePublicServers()
            _isProbingPublic.value = false
        }
    }

    fun probeAllServers() {
        probePublicServers()
        probePrivateAvailability()
    }

    fun getVpnPermissionIntent(): Intent? = engine.getVpnPermissionIntent()

    fun onCentralShieldClicked(requestVpnPermission: (Intent) -> Unit) {
        val status = tunnelStatus.value
        if (status == TunnelStatus.CONNECTING ||
            status == TunnelStatus.AUTO_SELECTING ||
            status == TunnelStatus.DISCONNECTING
        ) {
            return
        }
        if (status.isConnectedAny) {
            engine.disconnect()
            return
        }
        val permIntent = engine.getVpnPermissionIntent()
        if (permIntent != null) {
            _pendingConnectAfterPermission.value = true
            requestVpnPermission(permIntent)
        } else {
            engine.connect(_selectedServerCategory.value)
        }
    }

    fun onVpnPermissionResult(granted: Boolean) {
        val pending = _pendingConnectAfterPermission.value
        _pendingConnectAfterPermission.value = false
        if (granted && pending) {
            engine.connect(_selectedServerCategory.value)
        } else if (!granted) {
            _uiNotice.value = "Android VPN permission is required to start the tunnel."
        }
    }

    fun rotateIpNow() {
        if (!tunnelStatus.value.isConnectedAny) {
            _uiNotice.value = "Connect VPN before rotating IP."
            return
        }
        engine.rotateIpNow()
    }

    fun clearRotationHistory() {
        stateManager.clearRotationHistory()
    }

    // --- Private Server (.ovpn) actions ---
    fun toggleOpenVpnProfile(profileId: String) {
        openVpnConfigManager.toggleSelection(profileId)
        _selectedServerCategory.value = ServerCategory.PRIVATE
        settingsStorage.setLastServerCategory(ServerCategory.PRIVATE)
        settingsStorage.updateSettings { it.copy(preferredProtocol = PreferredProtocol.OPENVPN) }
    }

    fun selectAllOpenVpnProfiles() {
        openVpnConfigManager.selectAll()
    }

    fun clearOpenVpnSelection() {
        openVpnConfigManager.clearSelection()
    }

    fun probePrivateAvailability() {
        viewModelScope.launch {
            _isProbingPrivate.value = true
            openVpnConfigManager.probeAllAvailability()
            _isProbingPrivate.value = false
        }
    }

    fun importOpenVpnFile(fileName: String, rawContent: String) {
        val res = openVpnConfigManager.importProfile(fileName, rawContent)
        res.onSuccess { item ->
            _uiNotice.value = "Imported ${item.fileName}"
            stateManager.appendLog(LogLevel.OK, "OPENVPN", "Imported private config: ${item.fileName}")
            probePrivateAvailability()
        }.onFailure { err ->
            _uiNotice.value = err.message ?: "Failed to import .ovpn profile"
        }
    }

    fun deleteCustomOpenVpnProfile(profileId: String) {
        openVpnConfigManager.deleteCustomProfile(profileId)
    }

    // --- Keystore Credential actions ---
    fun saveOpenVpnCredentials(username: String, password: String) {
        credentialManager.saveOpenVpnCredentials(username, password)
            .onSuccess { status ->
                _credentialStatus.value = status
                _uiNotice.value = "Credentials saved to Android Keystore."
                stateManager.appendLog(LogLevel.OK, "SECURITY", "OpenVPN credentials updated in Android Keystore.")
            }
            .onFailure { err ->
                _uiNotice.value = err.message ?: "Failed to store credentials."
            }
    }

    fun importOpenVpnCredentialsText(rawText: String) {
        credentialManager.importFromCredentialText(rawText)
            .onSuccess { status ->
                _credentialStatus.value = status
                _uiNotice.value = "Credentials imported securely into Android Keystore."
                stateManager.appendLog(LogLevel.OK, "SECURITY", "OpenVPN credentials imported into Android Keystore.")
            }
            .onFailure { err ->
                _uiNotice.value = err.message ?: "Could not parse credential file."
            }
    }

    fun clearOpenVpnCredentials() {
        _credentialStatus.value = credentialManager.clearOpenVpnCredentials()
        _uiNotice.value = "Stored OpenVPN credentials cleared."
        stateManager.appendLog(LogLevel.INFO, "SECURITY", "OpenVPN credentials removed from Keystore.")
    }

    // --- WireGuard / QR / Worker tools ---
    fun importWireGuardConfig(
        rawText: String,
        name: String,
        countryCode: String,
        source: ServerSource = ServerSource.MANUAL
    ) {
        WireGuardConfigParser.parse(rawText)
            .onSuccess { parsed ->
                val profile = WireGuardConfigParser.toServerProfile(
                    parsed = parsed,
                    name = name,
                    countryCode = countryCode,
                    city = "",
                    source = source
                )
                engine.addOrUpdateWireGuardServer(profile)
                engine.setPublicMode(PublicServerMode.WIREGUARD)
                engine.probePublicServers()
                _uiNotice.value = "WireGuard profile saved: ${profile.name}"
            }
            .onFailure { err ->
                _uiNotice.value = err.message ?: "Invalid WireGuard configuration."
            }
    }

    fun removeWireGuardServer(id: String) {
        engine.removeWireGuardServer(id)
    }

    fun generateWireGuardKeys(): GeneratedWireGuardKeys = VpnEngineManager.generateWireGuardKeyPair()

    fun checkWorkerHealth(url: String) {
        viewModelScope.launch {
            settingsStorage.updateSettings { it.copy(workerBaseUrl = url) }
            CloudflareWorkerApiClient.checkHealth(url)
                .onSuccess { msg ->
                    _uiNotice.value = msg
                    stateManager.appendLog(LogLevel.INFO, "WORKER", msg)
                }
                .onFailure { err ->
                    _uiNotice.value = err.message ?: "Worker health check failed"
                }
        }
    }

    fun syncWorkerServers(url: String, bearerToken: String) {
        viewModelScope.launch {
            settingsStorage.updateSettings { it.copy(workerBaseUrl = url) }
            if (bearerToken.isNotBlank()) {
                credentialManager.saveWorkerBearerToken(bearerToken)
            }
            val effectiveToken = bearerToken.ifBlank { credentialManager.getWorkerBearerToken() }
            CloudflareWorkerApiClient.fetchServers(url, effectiveToken)
                .onSuccess { fetched ->
                    if (fetched.isEmpty()) {
                        _uiNotice.value = "Worker returned 0 configured WireGuard nodes."
                    } else {
                        val measured = ServerLatencyProber.measureServers(fetched)
                        fetched.forEach { s ->
                            engine.addOrUpdateWireGuardServer(s.copy(latencyMs = measured[s.id] ?: -1L))
                        }
                        _uiNotice.value = "Synced ${fetched.size} WireGuard server(s) from Worker."
                    }
                }
                .onFailure { err ->
                    _uiNotice.value = err.message ?: "Worker server sync failed."
                }
        }
    }

    fun verifyIpAndDnsNow() {
        viewModelScope.launch {
            _isVerifyingIp.value = true
            val socksPort = if (tunnelStatus.value.isConnectedAny &&
                activeProtocol.value == TunnelProtocol.TOR
            ) {
                OpenSourceVpnState.snapshot.value.socksPort.takeIf { it > 0 }
            } else null

            IpVerificationClient.verifyTunnelConnectivity(socksPort = socksPort)
                .onSuccess { info ->
                    _manualIpInfo.value = info
                    stateManager.setCurrentPublicIp(info.ip)
                    if (tunnelStatus.value.isConnectedAny) {
                        stateManager.setNewVpnIp(info.ip)
                    } else {
                        stateManager.setOriginalIpBeforeConnect(info.ip)
                    }
                    stateManager.appendLog(
                        LogLevel.OK,
                        "VERIFY",
                        "IP=${info.ip} (${info.countryCode}) • DNS=${info.dnsLatencyMs}ms"
                    )
                }
                .onFailure { err ->
                    _uiNotice.value = err.message ?: "Verification failed."
                    stateManager.appendLog(LogLevel.ERROR, "VERIFY", err.message ?: "IP check failed")
                }
            _isVerifyingIp.value = false
        }
    }

    // --- Settings updates ---
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val before = settingsStorage.settings.value
        settingsStorage.updateSettings(transform)
        val after = settingsStorage.settings.value

        if (before.autoIpRotationEnabled != after.autoIpRotationEnabled ||
            before.rotationIntervalSec != after.rotationIntervalSec
        ) {
            engine.notifyRotationSettingsChanged()
        }

        if (before.preferredProtocol != after.preferredProtocol) {
            when (after.preferredProtocol) {
                PreferredProtocol.OPENVPN -> selectServerCategory(ServerCategory.PRIVATE)
                PreferredProtocol.TOR -> {
                    selectServerCategory(ServerCategory.PUBLIC)
                    engine.setPublicMode(PublicServerMode.TOR)
                }
                PreferredProtocol.WIREGUARD -> {
                    selectServerCategory(ServerCategory.PUBLIC)
                    engine.setPublicMode(PublicServerMode.WIREGUARD)
                }
                PreferredProtocol.AUTO -> Unit
            }
        }
    }

    fun resetDataUsage() {
        dataUsageManager.resetPersistedUsage()
        _uiNotice.value = "Persisted data usage reset to 0 MB."
    }

    fun clearLogs() {
        stateManager.clearLogs()
    }
}
