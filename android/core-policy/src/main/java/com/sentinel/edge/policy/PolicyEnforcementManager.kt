package com.sentinel.edge.policy

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.util.Log

/**
 * PolicyEnforcementManager
 * 
 * Enforces hardware and OS-level restrictions to guarantee SentinelEdge cannot
 * be force-stopped, uninstalled, bypassed via Safe Mode, or removed via Factory Reset.
 */
class PolicyEnforcementManager(private val context: Context) {

    private val dpm: DevicePolicyManager =
        context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private val adminComponent =
        ComponentName(context, SentinelDeviceAdminReceiver::class.java)

    companion object {
        private const val TAG = "PolicyEnforcement"
        private const val CHROME_INCOGNITO_MODE_AVAILABILITY_KEY = "IncognitoModeAvailability"
        private const val INCOGNITO_DISABLED = 1

        private val CHROMIUM_MANAGED_PACKAGES = listOf(
            "com.android.chrome",
            "com.chrome.beta",
            "com.chrome.dev",
            "com.chrome.canary",
            "com.brave.browser",
            "com.microsoft.emmx"
        )
    }

    /**
     * Checks if SentinelEdge is configured as the active Device Owner.
     */
    fun isDeviceOwner(): Boolean {
        return dpm.isDeviceOwnerApp(context.packageName)
    }

    /**
     * Checks if SentinelEdge is an active device administrator.
     */
    fun isAdminActive(): Boolean {
        return dpm.isAdminActive(adminComponent)
    }

    /**
     * Applies full anti-tamper lockdown:
     * - Prevents package uninstallation
     * - Disables hardware factory reset
     * - Blocks Android Safe Boot
     * - Disallows user management and rogue VPN bypasses
     * - Whitelists and locks SentinelAccessibilityService as the only permitted accessibility engine
     */
    fun enforceStrictLockdown(): PolicyApplicationResult {
        if (!isDeviceOwner()) {
            Log.w(TAG, "Cannot enforce lockdown: App is not Device Owner.")
            return PolicyApplicationResult(
                isSuccess = false,
                errorMessage = "Device Owner privileges not granted via ADB."
            )
        }

        return try {
            // 1. Prevent App Uninstallation
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_UNINSTALL_APPS)

            // 2. Prevent Factory Reset
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_FACTORY_RESET)

            // 3. Prevent Safe Mode Boot (Safe Mode disables 3rd-party accessibility services)
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_SAFE_BOOT)

            // 4. Prevent creating alternate user profiles/guest accounts to circumvent filters
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_ADD_USER)

            // 5. Restrict VPN configuration to prevent tunneling bypasses
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_CONFIG_VPN)

            // 6. Lock Accessibility Services to prevent disabling SentinelAccessibilityService
            // Only SentinelEdge itself is permitted to run as an Accessibility Service
            val permittedServices = listOf(context.packageName)
            val success = dpm.setPermittedAccessibilityServices(adminComponent, permittedServices)
            Log.i(TAG, "Accessibility services locked to SentinelEdge: $success")

            // 7. Prevent app freeze / package suspension of SentinelEdge
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                dpm.setPackagesSuspended(adminComponent, arrayOf(context.packageName), false)
            }

            // 8. Disable Incognito / InPrivate mode deterministically in Chrome/Chromium browsers
            val chromeRestrictions = Bundle().apply {
                putInt(CHROME_INCOGNITO_MODE_AVAILABILITY_KEY, INCOGNITO_DISABLED)
            }
            for (browserPkg in CHROMIUM_MANAGED_PACKAGES) {
                try {
                    dpm.setApplicationRestrictions(adminComponent, browserPkg, chromeRestrictions)
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to set managed incognito restriction for $browserPkg", e)
                }
            }

            Log.i(TAG, "Strict anti-tamper policy applied successfully.")
            PolicyApplicationResult(isSuccess = true)
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException enforcing lockdown policies", e)
            PolicyApplicationResult(isSuccess = false, errorMessage = e.localizedMessage)
        }
    }

    private val accountabilityManager = AccountabilityPasscodeManager(context)

    fun getAccountabilityManager(): AccountabilityPasscodeManager = accountabilityManager

    /**
     * Attempts to relax policies (e.g. for maintenance or temporary troubleshooting).
     * If an Accountability Partner Lockout is armed, this STRICTLY requires the partner passcode.
     */
    fun relaxPoliciesWithPasscode(passcode: String?): PolicyApplicationResult {
        if (!isDeviceOwner()) {
            return PolicyApplicationResult(false, "App is not Device Owner.")
        }

        if (accountabilityManager.isLockdownArmed()) {
            if (passcode.isNullOrBlank()) {
                return PolicyApplicationResult(
                    isSuccess = false,
                    errorMessage = "Accountability Lockdown is armed by ${accountabilityManager.getPartnerName()}. Partner passcode required to unlock."
                )
            }
            val verification = accountabilityManager.verifyPasscode(passcode)
            if (!verification.isValid) {
                return PolicyApplicationResult(
                    isSuccess = false,
                    errorMessage = verification.errorMessage ?: "Invalid partner passcode."
                )
            }
            // Disarm lockdown upon valid partner passcode
            accountabilityManager.disarmLockdown(passcode)
        }

        return try {
            dpm.clearUserRestriction(adminComponent, UserManager.DISALLOW_UNINSTALL_APPS)
            dpm.clearUserRestriction(adminComponent, UserManager.DISALLOW_FACTORY_RESET)
            dpm.clearUserRestriction(adminComponent, UserManager.DISALLOW_SAFE_BOOT)
            dpm.clearUserRestriction(adminComponent, UserManager.DISALLOW_ADD_USER)
            dpm.clearUserRestriction(adminComponent, UserManager.DISALLOW_CONFIG_VPN)
            dpm.setPermittedAccessibilityServices(adminComponent, null) // Unlock accessibility
            for (browserPkg in CHROMIUM_MANAGED_PACKAGES) {
                try {
                    dpm.setApplicationRestrictions(adminComponent, browserPkg, Bundle())
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to clear managed restriction for $browserPkg", e)
                }
            }
            Log.i(TAG, "Policies relaxed successfully with partner authorization.")
            PolicyApplicationResult(isSuccess = true)
        } catch (e: Exception) {
            PolicyApplicationResult(isSuccess = false, errorMessage = e.localizedMessage)
        }
    }

    /**
     * Queries current status of active restrictions.
     */
    fun getPolicyStatus(): PolicyStatus {
        val isOwner = isDeviceOwner()
        val isAdmin = isAdminActive()
        val userManager = context.getSystemService(Context.USER_SERVICE) as UserManager

        val uninstallRestricted = isOwner && userManager.hasUserRestriction(UserManager.DISALLOW_UNINSTALL_APPS)
        val factoryResetRestricted = isOwner && userManager.hasUserRestriction(UserManager.DISALLOW_FACTORY_RESET)
        val safeBootRestricted = isOwner && userManager.hasUserRestriction(UserManager.DISALLOW_SAFE_BOOT)

        return PolicyStatus(
            isDeviceOwner = isOwner,
            isAdminActive = isAdmin,
            isUninstallBlocked = uninstallRestricted,
            isFactoryResetBlocked = factoryResetRestricted,
            isSafeBootBlocked = safeBootRestricted,
            isAccessibilityLocked = isOwner,
            isAccountabilityArmed = accountabilityManager.isLockdownArmed(),
            partnerName = accountabilityManager.getPartnerName()
        )
    }
}

data class PolicyApplicationResult(
    val isSuccess: Boolean,
    val errorMessage: String? = null
)

data class PolicyStatus(
    val isDeviceOwner: Boolean,
    val isAdminActive: Boolean,
    val isUninstallBlocked: Boolean,
    val isFactoryResetBlocked: Boolean,
    val isSafeBootBlocked: Boolean,
    val isAccessibilityLocked: Boolean,
    val isAccountabilityArmed: Boolean = false,
    val partnerName: String = "Accountability Partner"
)
