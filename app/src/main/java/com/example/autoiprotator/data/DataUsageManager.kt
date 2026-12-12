package com.example.autoiprotator.data

import android.content.Context
import com.example.autoiprotator.model.TrafficMetrics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks real VPN upload/download throughput and persists total used MB/GB across
 * disconnections and app restarts.
 */
class DataUsageManager(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private var persistedTotalBytes: Long = prefs.getLong(KEY_TOTAL_BYTES, 0L).coerceAtLeast(0L)
    private var lastSampleRxBytes: Long = 0L
    private var lastSampleTxBytes: Long = 0L
    private var lastSampleTimeMs: Long = 0L

    private val _metrics = MutableStateFlow(
        TrafficMetrics(totalUsedBytes = persistedTotalBytes)
    )
    val metrics: StateFlow<TrafficMetrics> = _metrics.asStateFlow()

    @Synchronized
    fun resetSessionBaseline() {
        lastSampleRxBytes = 0L
        lastSampleTxBytes = 0L
        lastSampleTimeMs = System.currentTimeMillis()
        _metrics.value = TrafficMetrics(
            uploadBytesPerSec = 0L,
            downloadBytesPerSec = 0L,
            sessionRxBytes = 0L,
            sessionTxBytes = 0L,
            totalUsedBytes = persistedTotalBytes
        )
    }

    @Synchronized
    fun recordSample(totalSessionRx: Long, totalSessionTx: Long) {
        val rx = totalSessionRx.coerceAtLeast(0L)
        val tx = totalSessionTx.coerceAtLeast(0L)
        val now = System.currentTimeMillis()

        val deltaRx = if (rx >= lastSampleRxBytes) rx - lastSampleRxBytes else 0L
        val deltaTx = if (tx >= lastSampleTxBytes) tx - lastSampleTxBytes else 0L
        val elapsedMs = (now - lastSampleTimeMs).coerceAtLeast(250L)

        val dlRate = if (lastSampleTimeMs > 0L) (deltaRx * 1000L) / elapsedMs else 0L
        val ulRate = if (lastSampleTimeMs > 0L) (deltaTx * 1000L) / elapsedMs else 0L

        if (deltaRx > 0L || deltaTx > 0L) {
            persistedTotalBytes += (deltaRx + deltaTx)
            prefs.edit().putLong(KEY_TOTAL_BYTES, persistedTotalBytes).apply()
        }

        lastSampleRxBytes = rx
        lastSampleTxBytes = tx
        lastSampleTimeMs = now

        _metrics.value = TrafficMetrics(
            uploadBytesPerSec = ulRate.coerceAtLeast(0L),
            downloadBytesPerSec = dlRate.coerceAtLeast(0L),
            sessionRxBytes = rx,
            sessionTxBytes = tx,
            totalUsedBytes = persistedTotalBytes
        )
    }

    @Synchronized
    fun onDisconnected() {
        prefs.edit().putLong(KEY_TOTAL_BYTES, persistedTotalBytes).apply()
        lastSampleRxBytes = 0L
        lastSampleTxBytes = 0L
        lastSampleTimeMs = 0L
        _metrics.value = TrafficMetrics(
            uploadBytesPerSec = 0L,
            downloadBytesPerSec = 0L,
            sessionRxBytes = 0L,
            sessionTxBytes = 0L,
            totalUsedBytes = persistedTotalBytes
        )
    }

    @Synchronized
    fun resetPersistedUsage() {
        persistedTotalBytes = 0L
        lastSampleRxBytes = 0L
        lastSampleTxBytes = 0L
        prefs.edit().putLong(KEY_TOTAL_BYTES, 0L).apply()
        _metrics.value = TrafficMetrics(totalUsedBytes = 0L)
    }

    private companion object {
        const val PREFS_NAME = "ultra_vpn_data_usage"
        const val KEY_TOTAL_BYTES = "persisted_total_used_bytes"
    }
}
