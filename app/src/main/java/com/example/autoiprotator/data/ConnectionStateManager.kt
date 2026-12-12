package com.example.autoiprotator.data

import android.content.Context
import com.example.autoiprotator.model.LogLevel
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

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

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
        error: String? = null
    ) {
        val prev = _tunnelStatus.value
        _tunnelStatus.value = status
        if (protocol != null) _activeProtocol.value = protocol
        _activeServerLabel.value = serverLabel
        _errorMessage.value = error

        _statusHeadline.value = headline ?: when (status) {
            TunnelStatus.DISCONNECTED -> "DISCONNECTED"
            TunnelStatus.AUTO_SELECTING -> "SELECTING SERVER"
            TunnelStatus.CONNECTING -> "CONNECTING"
            TunnelStatus.CONNECTED -> "CONNECTED"
            TunnelStatus.CONNECTED_NO_INTERNET -> "CONNECTED — NO INTERNET"
            TunnelStatus.DISCONNECTING -> "DISCONNECTING"
            TunnelStatus.ERROR -> "CONNECTION FAILED"
        }
        if (detail != null) {
            _statusDetail.value = detail
        }

        // Trigger full-screen wave when transitioning into verified CONNECTED or back out to DISCONNECTED/ERROR
        if (!prev.isConnectedAny && status.isConnectedAny) {
            _waveTargetConnected.value = true
            _waveSeq.value = _waveSeq.value + 1L
        } else if (prev.isConnectedAny && (status == TunnelStatus.DISCONNECTED || status == TunnelStatus.ERROR)) {
            _waveTargetConnected.value = false
            _waveSeq.value = _waveSeq.value + 1L
        }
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
