package com.example.autoiprotator.data

import android.content.Context
import com.example.autoiprotator.model.LogLevel
import com.example.autoiprotator.model.RotationEvent
import com.example.autoiprotator.model.TunnelProtocol
import com.example.autoiprotator.model.TunnelStatus
import com.example.autoiprotator.model.VpnLogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

class ConnectionStateManager(
    @Suppress("UNUSED_PARAMETER") context: Context
) {
    private val nextLogId = AtomicLong(1L)
    private val nextRotationId = AtomicLong(1L)

    private val _tunnelStatus = MutableStateFlow(TunnelStatus.DISCONNECTED)
    val tunnelStatus: StateFlow<TunnelStatus> = _tunnelStatus.asStateFlow()

    private val _activeProtocol = MutableStateFlow(TunnelProtocol.TOR)
    val activeProtocol: StateFlow<TunnelProtocol> = _activeProtocol.asStateFlow()

    private val _statusHeadline = MutableStateFlow("DISCONNECTED")
    val statusHeadline: StateFlow<String> = _statusHeadline.asStateFlow()

    private val _statusDetail = MutableStateFlow("Ready to establish verified VPN tunnel")
    val statusDetail: StateFlow<String> = _statusDetail.asStateFlow()

    private val _activeServerLabel = MutableStateFlow<String?>(null)
    val activeServerLabel: StateFlow<String?> = _activeServerLabel.asStateFlow()

    private val _activeServerLocation = MutableStateFlow<String?>(null)
    val activeServerLocation: StateFlow<String?> = _activeServerLocation.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _originalIpBeforeConnect = MutableStateFlow<String?>(null)
    val originalIpBeforeConnect: StateFlow<String?> = _originalIpBeforeConnect.asStateFlow()

    private val _currentPublicIp = MutableStateFlow<String?>(null)
    val currentPublicIp: StateFlow<String?> = _currentPublicIp.asStateFlow()

    private val _newVpnIp = MutableStateFlow<String?>(null)
    val newVpnIp: StateFlow<String?> = _newVpnIp.asStateFlow()

    private val _sessionDurationSec = MutableStateFlow(0L)
    val sessionDurationSec: StateFlow<Long> = _sessionDurationSec.asStateFlow()

    private val _isRotating = MutableStateFlow(false)
    val isRotating: StateFlow<Boolean> = _isRotating.asStateFlow()

    private val _rotationStatusText = MutableStateFlow("Idle")
    val rotationStatusText: StateFlow<String> = _rotationStatusText.asStateFlow()

    private val _nextRotationCountdownSec = MutableStateFlow<Int?>(null)
    val nextRotationCountdownSec: StateFlow<Int?> = _nextRotationCountdownSec.asStateFlow()

    private val _rotationHistory = MutableStateFlow<List<RotationEvent>>(emptyList())
    val rotationHistory: StateFlow<List<RotationEvent>> = _rotationHistory.asStateFlow()

    private val _logs = MutableStateFlow<List<VpnLogEntry>>(emptyList())
    val logs: StateFlow<List<VpnLogEntry>> = _logs.asStateFlow()

    private val _waveSeq = MutableStateFlow(0L)
    val waveSeq: StateFlow<Long> = _waveSeq.asStateFlow()

    private val _waveTargetConnected = MutableStateFlow(false)
    val waveTargetConnected: StateFlow<Boolean> = _waveTargetConnected.asStateFlow()

    fun setState(
        status: TunnelStatus,
        protocol: TunnelProtocol? = null,
        headline: String? = null,
        detail: String? = null,
        serverLabel: String? = _activeServerLabel.value,
        serverLocation: String? = _activeServerLocation.value,
        error: String? = null
    ) {
        val prev = _tunnelStatus.value
        _tunnelStatus.value = status
        if (protocol != null) _activeProtocol.value = protocol
        _activeServerLabel.value = serverLabel
        _activeServerLocation.value = serverLocation
        _errorMessage.value = error

        _statusHeadline.value = headline ?: when (status) {
            TunnelStatus.DISCONNECTED -> "DISCONNECTED"
            TunnelStatus.AUTO_SELECTING -> "SELECTING SERVER"
            TunnelStatus.CONNECTING -> "CONNECTING"
            TunnelStatus.CONNECTED -> "CONNECTED"
            TunnelStatus.CONNECTED_NO_INTERNET -> "CONNECTED — NO INTERNET"
            TunnelStatus.DISCONNECTING -> "DISCONNECTING"
            TunnelStatus.ERROR -> "ERROR"
        }
        if (detail != null) {
            _statusDetail.value = detail
        }

        if (status == TunnelStatus.DISCONNECTED || status == TunnelStatus.ERROR) {
            _sessionDurationSec.value = 0L
            _nextRotationCountdownSec.value = null
            _newVpnIp.value = null
        }

        if (!prev.isConnectedAny && status.isConnectedAny) {
            _waveTargetConnected.value = true
            _waveSeq.value = _waveSeq.value + 1L
        } else if (prev.isConnectedAny && (status == TunnelStatus.DISCONNECTED || status == TunnelStatus.ERROR)) {
            _waveTargetConnected.value = false
            _waveSeq.value = _waveSeq.value + 1L
        }
    }

    fun setOriginalIpBeforeConnect(ip: String?) {
        if (!ip.isNullOrBlank()) {
            _originalIpBeforeConnect.value = ip
        }
    }

    fun setCurrentPublicIp(ip: String?) {
        _currentPublicIp.value = ip
    }

    fun setNewVpnIp(ip: String?) {
        _newVpnIp.value = ip
        if (!ip.isNullOrBlank()) {
            _currentPublicIp.value = ip
        }
    }

    fun setSessionDurationSec(seconds: Long) {
        _sessionDurationSec.value = seconds.coerceAtLeast(0L)
    }

    fun setRotationState(
        rotating: Boolean,
        statusText: String? = null,
        countdownSec: Int? = _nextRotationCountdownSec.value
    ) {
        _isRotating.value = rotating
        if (statusText != null) _rotationStatusText.value = statusText
        _nextRotationCountdownSec.value = countdownSec
    }

    @Synchronized
    fun recordRotationEvent(
        fromServer: String,
        toServer: String,
        fromIp: String,
        toIp: String,
        ipChanged: Boolean,
        verified: Boolean,
        message: String
    ) {
        val event = RotationEvent(
            id = nextRotationId.getAndIncrement(),
            timestampMillis = System.currentTimeMillis(),
            fromServer = fromServer,
            toServer = toServer,
            fromIp = fromIp,
            toIp = toIp,
            ipChanged = ipChanged,
            verified = verified,
            message = message
        )
        _rotationHistory.value = (listOf(event) + _rotationHistory.value).take(50)
    }

    @Synchronized
    fun clearRotationHistory() {
        _rotationHistory.value = emptyList()
    }

    @Synchronized
    fun appendLog(level: LogLevel, source: String, rawMessage: String) {
        val sanitized = sanitizeLogMessage(rawMessage)
        val entry = VpnLogEntry(
            id = nextLogId.getAndIncrement(),
            timestampMillis = System.currentTimeMillis(),
            level = level,
            source = source,
            message = sanitized
        )
        _logs.value = (listOf(entry) + _logs.value).take(250)
    }

    @Synchronized
    fun clearLogs() {
        _logs.value = emptyList()
    }

    companion object {
        private val SENSITIVE_PATTERN = Regex(
            "(?i)(privatekey|presharedkey|password|pass|bearer|token)\\s*[:=]\\s*[^\\s,;]+"
        )

        fun sanitizeLogMessage(msg: String): String =
            SENSITIVE_PATTERN.replace(msg.trim()) { match ->
                val key = match.groupValues.getOrNull(1) ?: "SECRET"
                "$key=[REDACTED]"
            }
    }
}
