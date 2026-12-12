package com.example.autoiprotator

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.example.autoiprotator.data.ConnectionStateManager
import com.example.autoiprotator.data.CredentialManager
import com.example.autoiprotator.data.DataUsageManager
import com.example.autoiprotator.data.OpenVpnConfigManager
import com.example.autoiprotator.data.SettingsStorage
import com.example.autoiprotator.vpn.OpenSourceNodeStore

class UltraVpnApplication : Application() {

    lateinit var settingsStorage: SettingsStorage
        private set
    lateinit var credentialManager: CredentialManager
        private set
    lateinit var dataUsageManager: DataUsageManager
        private set
    lateinit var openVpnConfigManager: OpenVpnConfigManager
        private set
    lateinit var openSourceNodeStore: OpenSourceNodeStore
        private set
    lateinit var connectionStateManager: ConnectionStateManager
        private set
    lateinit var vpnEngineManager: VpnEngineManager
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        createNotificationChannels()

        settingsStorage = SettingsStorage(this)
        credentialManager = CredentialManager(this)
        dataUsageManager = DataUsageManager(this)
        openVpnConfigManager = OpenVpnConfigManager(this)
        openSourceNodeStore = OpenSourceNodeStore(this)
        connectionStateManager = ConnectionStateManager(this)
        vpnEngineManager = VpnEngineManager(
            context = this,
            settingsStorage = settingsStorage,
            credentialManager = credentialManager,
            dataUsageManager = dataUsageManager,
            openVpnConfigManager = openVpnConfigManager,
            openSourceNodeStore = openSourceNodeStore,
            stateManager = connectionStateManager
        )
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val tunnelChannel = NotificationChannel(
            CHANNEL_VPN_TUNNEL,
            "ULTRA VPN Tunnel",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent status for active ULTRA VPN tunnels"
            setShowBadge(false)
        }

        val alertChannel = NotificationChannel(
            CHANNEL_VPN_ALERTS,
            "ULTRA VPN Connection Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Notifications for VPN connection and failover events"
        }

        manager.createNotificationChannel(tunnelChannel)
        manager.createNotificationChannel(alertChannel)
    }

    companion object {
        const val CHANNEL_VPN_TUNNEL = "ultra_vpn_tunnel"
        const val CHANNEL_VPN_ALERTS = "ultra_vpn_alerts"

        @Volatile
        lateinit var instance: UltraVpnApplication
            private set
    }
}
