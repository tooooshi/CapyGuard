package com.sentinel.edge.interceptor

import android.os.Handler
import android.util.Log
import com.sentinel.edge.decision.ScriptureGateManager

/**
 * Coordinates background/foreground package tracking and active usage timer watchdogs
 * for Scripture Gate passes.
 */
class ScripturePassWatchdogController(
    private val mainHandler: Handler,
    private val scriptureGateManagerProvider: () -> ScriptureGateManager?,
    private val isServiceReady: () -> Boolean,
    private val getActiveRootPackage: () -> String?,
    private val onAppPassExpired: (packageName: String) -> Unit,
    private val onWebsitePassExpired: (website: String, browserPackage: String) -> Unit
) {

    companion object {
        private const val TAG = "CapyGuardWatchdog"

        /**
         * Transient or system overlay packages that should never cause an active foreground application
         * to be marked as backgrounded (e.g. status bar, volume slider, heads-up notifications, on-screen keyboards).
         */
        fun isTransientOrSystemOverlayPackage(pkg: String): Boolean {
            if (pkg.isBlank()) return true
            val lower = pkg.trim().lowercase()
            if (lower == "com.capyguard.app" || lower == "com.sentinel.edge") return true
            if (lower == "com.android.systemui" || lower == "android") return true
            return lower.contains("inputmethod") ||
                lower.contains("keyboard") ||
                lower.contains("honeyboard")
        }
    }

    private var lastTrackedForegroundPackage: String? = null
    private var activePassExpiryPkg: String? = null
    private var activePassExpiryWebsite: String? = null
    private var activePassExpiryWebsiteBrowserPkg: String? = null

    private val passExpiryRunnable = Runnable { checkAndEnforcePassExpiry() }
    private val websitePassExpiryRunnable = Runnable { checkAndEnforceWebsitePassExpiry() }

    fun getLastTrackedForegroundPackage(): String? = lastTrackedForegroundPackage

    fun trackForegroundPackageChange(
        sourcePackage: String,
        nowWallClockMs: Long = System.currentTimeMillis()
    ) {
        if (isTransientOrSystemOverlayPackage(sourcePackage)) return
        val manager = scriptureGateManagerProvider()

        val prevPkg = lastTrackedForegroundPackage
        if (prevPkg != sourcePackage) {
            if (prevPkg != null && manager != null) {
                manager.onPackageBackgrounded(prevPkg, nowWallClockMs)
                if (activePassExpiryPkg == prevPkg) {
                    cancelScripturePassExpiryWatchdog()
                }
            }
            lastTrackedForegroundPackage = sourcePackage
            if (manager != null) {
                manager.onPackageForegrounded(sourcePackage, nowWallClockMs)
                updateScriptureWatchdogForPackage(sourcePackage, nowWallClockMs)
            }
        } else if (manager != null &&
            manager.isPackageGated(sourcePackage) &&
            manager.getActiveForegroundPackage() != sourcePackage
        ) {
            manager.onPackageForegrounded(sourcePackage, nowWallClockMs)
            updateScriptureWatchdogForPackage(sourcePackage, nowWallClockMs)
        }
    }

    fun updateScriptureWatchdogForPackage(packageName: String, nowMs: Long = System.currentTimeMillis()) {
        val manager = scriptureGateManagerProvider()
        if (manager == null || !manager.isScriptureGateEnabled() || !manager.isPackageGated(packageName)) {
            cancelScripturePassExpiryWatchdog()
            return
        }
        val remainingMs = manager.getRemainingUnlockMs(packageName, nowMs)
        if (remainingMs > 0L) {
            scheduleScripturePassExpiryWatchdog(packageName, remainingMs)
        } else {
            cancelScripturePassExpiryWatchdog()
        }
    }

    fun scheduleScripturePassExpiryWatchdog(packageName: String, delayMs: Long) {
        mainHandler.removeCallbacks(passExpiryRunnable)
        activePassExpiryPkg = packageName
        mainHandler.postDelayed(passExpiryRunnable, delayMs.coerceAtLeast(100L))
    }

    fun cancelScripturePassExpiryWatchdog() {
        mainHandler.removeCallbacks(passExpiryRunnable)
        activePassExpiryPkg = null
    }

    fun scheduleWebsitePassExpiryWatchdog(website: String, browserPkg: String, delayMs: Long) {
        mainHandler.removeCallbacks(websitePassExpiryRunnable)
        activePassExpiryWebsite = website
        activePassExpiryWebsiteBrowserPkg = browserPkg
        mainHandler.postDelayed(websitePassExpiryRunnable, delayMs.coerceAtLeast(100L))
    }

    fun cancelWebsitePassExpiryWatchdog() {
        mainHandler.removeCallbacks(websitePassExpiryRunnable)
        activePassExpiryWebsite = null
        activePassExpiryWebsiteBrowserPkg = null
    }

    fun handleBrowserNavigation(currentUrlBarText: String) {
        val activeWebsite = activePassExpiryWebsite ?: return
        val manager = scriptureGateManagerProvider() ?: return
        val matched = manager.findMatchingGatedWebsite(currentUrlBarText)
        if (matched != activeWebsite) {
            cancelWebsitePassExpiryWatchdog()
        }
    }

    fun onScreenOff(nowMs: Long = System.currentTimeMillis()) {
        cancelScripturePassExpiryWatchdog()
        cancelWebsitePassExpiryWatchdog()
        val curPkg = lastTrackedForegroundPackage
        if (curPkg != null) {
            scriptureGateManagerProvider()?.onPackageBackgrounded(curPkg, nowMs)
            lastTrackedForegroundPackage = null
        }
    }

    fun onDestroy() {
        cancelScripturePassExpiryWatchdog()
        cancelWebsitePassExpiryWatchdog()
        lastTrackedForegroundPackage = null
    }

    private fun checkAndEnforcePassExpiry() {
        val pkg = activePassExpiryPkg ?: return
        val manager = scriptureGateManagerProvider() ?: return
        if (!isServiceReady() || !manager.isScriptureGateEnabled()) return

        val activeRoot = getActiveRootPackage()
        val isForeground = activeRoot == pkg || lastTrackedForegroundPackage == pkg
        if (isForeground) {
            val now = System.currentTimeMillis()
            if (manager.shouldGatePackage(pkg, now)) {
                Log.i(TAG, "Scripture Gate pass expired for foreground app $pkg; enforcing lock overlay.")
                cancelScripturePassExpiryWatchdog()
                onAppPassExpired(pkg)
            }
        }
    }

    private fun checkAndEnforceWebsitePassExpiry() {
        val website = activePassExpiryWebsite ?: return
        val browserPkg = activePassExpiryWebsiteBrowserPkg ?: return
        val manager = scriptureGateManagerProvider() ?: return
        if (!isServiceReady() || !manager.isScriptureGateEnabled()) return

        val activeRoot = getActiveRootPackage()
        val isForeground = activeRoot == browserPkg || lastTrackedForegroundPackage == browserPkg
        if (isForeground) {
            val now = System.currentTimeMillis()
            if (manager.shouldGateWebsite(website, now)) {
                Log.i(TAG, "Scripture Gate pass expired for website $website; enforcing lock overlay.")
                cancelWebsitePassExpiryWatchdog()
                onWebsitePassExpired(website, browserPkg)
            }
        }
    }
}
