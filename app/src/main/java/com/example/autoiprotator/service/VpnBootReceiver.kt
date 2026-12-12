package com.example.autoiprotator.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.example.autoiprotator.UltraVpnApplication
import com.example.autoiprotator.model.LogLevel

class VpnBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = context.applicationContext as? UltraVpnApplication ?: return
        val settings = app.settingsStorage.settings.value
        if (!settings.startOnBootEnabled) return

        if (VpnService.prepare(context) == null) {
            val category = app.settingsStorage.getLastServerCategory()
            app.connectionStateManager.appendLog(
                LogLevel.INFO,
                "BOOT",
                "Device booted with Start-on-Boot enabled; launching $category VPN."
            )
            app.vpnEngineManager.connect(category)
        } else {
            app.connectionStateManager.appendLog(
                LogLevel.WARN,
                "BOOT",
                "Start-on-Boot skipped: Android VPN permission requires interactive approval."
            )
        }
    }
}
