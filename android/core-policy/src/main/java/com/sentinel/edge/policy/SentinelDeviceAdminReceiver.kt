package com.sentinel.edge.policy

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast

/**
 * SentinelDeviceAdminReceiver
 * 
 * OS-level Device Administrator receiver that anchors CapyGuard as the
 * authoritative Device Owner on Android 12+ (API 31+).
 *
 * Registered in AndroidManifest.xml and provisioned via ADB:
 *   adb shell dpm set-device-owner com.capyguard.app/com.sentinel.edge.policy.SentinelDeviceAdminReceiver
 */
class SentinelDeviceAdminReceiver : DeviceAdminReceiver() {

    companion object {
        private const val TAG = "SentinelAdminReceiver"
    }

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Log.i(TAG, "SentinelEdge Device Administrator privileges granted.")
        Toast.makeText(context, "SentinelEdge Anti-Tamper Protection Activated", Toast.LENGTH_SHORT).show()

        // Automatically enforce baseline policies on activation
        val policyManager = PolicyEnforcementManager(context)
        if (policyManager.isDeviceOwner()) {
            policyManager.enforceStrictLockdown()
        }
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        Log.w(TAG, "Device Admin deactivation attempted.")
        return "CRITICAL WARNING: Disabling SentinelEdge will compromise system-wide adult content shielding and anti-tamper controls."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        Log.w(TAG, "SentinelEdge Device Administrator privileges revoked.")
    }

    override fun onLockTaskModeEntering(context: Context, intent: Intent, pkg: String) {
        super.onLockTaskModeEntering(context, intent, pkg)
        Log.i(TAG, "Entering Lock Task Mode for package: $pkg")
    }

    override fun onLockTaskModeExiting(context: Context, intent: Intent) {
        super.onLockTaskModeExiting(context, intent)
        Log.i(TAG, "Exiting Lock Task Mode")
    }
}
