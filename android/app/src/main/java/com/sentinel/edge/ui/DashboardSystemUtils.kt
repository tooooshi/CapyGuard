package com.sentinel.edge.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import com.sentinel.edge.interceptor.SentinelDnsVpnService

/**
 * Android system status checks and DNS VPN service lifecycle helpers for the CapyGuard dashboard.
 */
internal object DashboardSystemUtils {

    private const val ACCESSIBILITY_SERVICE_NAME = "SentinelAccessibilityService"

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val next = splitter.next()
            if (next.contains(ACCESSIBILITY_SERVICE_NAME)) {
                return true
            }
        }
        return false
    }

    fun isBatteryOptimizationIgnored(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun startDnsVpnService(context: Context) {
        val intent = Intent(context, SentinelDnsVpnService::class.java).apply {
            action = SentinelDnsVpnService.ACTION_START
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun stopDnsVpnService(context: Context) {
        val intent = Intent(context, SentinelDnsVpnService::class.java).apply {
            action = SentinelDnsVpnService.ACTION_STOP
        }
        context.startService(intent)
    }
}
