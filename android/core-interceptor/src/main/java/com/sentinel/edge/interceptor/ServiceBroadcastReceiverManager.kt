package com.sentinel.edge.interceptor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log

/**
 * Manages Direct Boot unlock, package-change, and screen-off broadcast receivers
 * for [SentinelAccessibilityService].
 */
internal class ServiceBroadcastReceiverManager(
    private val context: Context,
    private val onUserUnlocked: () -> Unit,
    private val onPackagesChanged: () -> Unit,
    private val onScreenOff: () -> Unit
) {
    private companion object {
        const val TAG = "CapyGuardReceivers"
    }

    private var isUnlockReceiverRegistered = false
    private var isPackageReceiverRegistered = false
    private var isScreenReceiverRegistered = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action
            if (action == Intent.ACTION_USER_UNLOCKED || action == Intent.ACTION_BOOT_COMPLETED) {
                onUserUnlocked()
            }
        }
    }

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            onPackagesChanged()
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                onScreenOff()
            }
        }
    }

    fun registerUnlockReceiver() {
        if (isUnlockReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_UNLOCKED)
            addAction(Intent.ACTION_BOOT_COMPLETED)
        }
        isUnlockReceiverRegistered = registerReceiverSafe(unlockReceiver, filter, "unlock receiver")
    }

    fun unregisterUnlockReceiver() {
        if (!isUnlockReceiverRegistered) return
        unregisterReceiverSafe(unlockReceiver)
        isUnlockReceiverRegistered = false
    }

    fun registerOperationalReceivers() {
        if (!isPackageReceiverRegistered) {
            val packageFilter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
            }
            isPackageReceiverRegistered = registerReceiverSafe(
                packageChangeReceiver,
                packageFilter,
                "package change receiver"
            )
        }
        if (!isScreenReceiverRegistered) {
            val screenFilter = IntentFilter(Intent.ACTION_SCREEN_OFF)
            isScreenReceiverRegistered = registerReceiverSafe(
                screenReceiver,
                screenFilter,
                "screen receiver"
            )
        }
    }

    fun unregisterAll() {
        unregisterUnlockReceiver()
        if (isPackageReceiverRegistered) {
            unregisterReceiverSafe(packageChangeReceiver)
            isPackageReceiverRegistered = false
        }
        if (isScreenReceiverRegistered) {
            unregisterReceiverSafe(screenReceiver)
            isScreenReceiverRegistered = false
        }
    }

    private fun registerReceiverSafe(
        receiver: BroadcastReceiver,
        filter: IntentFilter,
        label: String
    ): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        true
    } catch (t: Throwable) {
        Log.w(TAG, "Unable to register $label", t)
        false
    }

    private fun unregisterReceiverSafe(receiver: BroadcastReceiver) {
        try {
            context.unregisterReceiver(receiver)
        } catch (_: Throwable) {
        }
    }
}
