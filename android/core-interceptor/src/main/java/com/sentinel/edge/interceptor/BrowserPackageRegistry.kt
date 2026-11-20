package com.sentinel.edge.interceptor

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Browser
import java.util.concurrent.ConcurrentHashMap

/**
 * Registry of known, always-private, and dynamically discovered Android browser packages,
 * plus safe-page tab redirection used by [BlockOverlayManager].
 */
object BrowserPackageRegistry {

    const val SAFE_REDIRECT_URL = "https://www.google.com"

    val BROWSER_PACKAGES = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "org.mozilla.fenix",
        "org.mozilla.fennec_fdroid",
        "org.mozilla.focus",
        "org.mozilla.klar",
        "us.spotco.fennec_dos", // Mull Browser
        "com.sec.android.app.sbrowser",
        "com.microsoft.emmx",
        "com.brave.browser",
        "com.brave.browser_beta",
        "com.duckduckgo.mobile.android",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.opera.gx",
        "com.vivaldi.browser",
        "com.kiwibrowser.browser",
        "mark.via.gp", // Via Browser
        "mark.via",
        "org.cromite.cromite", // Cromite
        "org.bromite.bromite", // Bromite
        "org.torproject.torbrowser",
        "com.UCMobile.intl", // UC Browser
        "com.transsion.phoenix", // Phoenix Browser
        "com.alohamobile.browser",
        "com.yandex.browser",
        "com.mi.globalbrowser",
        "com.naver.whale",
        "com.cloudmosa.puffinFree",
        "mobi.mgeek.TunnyBrowser" // Dolphin Browser
    )

    val ALWAYS_PRIVATE_BROWSERS = setOf(
        "org.mozilla.focus",
        "org.mozilla.klar",
        "com.duckduckgo.mobile.android",
        "org.torproject.torbrowser"
    )

    private val dynamicBrowserPackages: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun isAlwaysPrivateBrowser(pkg: String): Boolean = pkg in ALWAYS_PRIVATE_BROWSERS

    fun isBrowserPackage(pkg: String): Boolean {
        if (pkg.isEmpty()) return false
        if (pkg in BROWSER_PACKAGES || pkg in dynamicBrowserPackages) return true
        val lower = pkg.lowercase()
        return lower.contains("browser") ||
            lower.contains("sbrowser") ||
            lower.contains("chrom") ||
            lower.contains("firefox")
    }

    /**
     * Queries Android PackageManager for all installed apps that handle generic HTTPS browsing
     * or declare CATEGORY_APP_BROWSER so any newly installed alternative browser is automatically detected.
     */
    fun refreshInstalledBrowsers(context: Context): Set<String> {
        try {
            val pm = context.packageManager
            val discovered = HashSet<String>(BROWSER_PACKAGES)

            val categoryIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)
            val categoryResolved = pm.queryIntentActivities(categoryIntent, PackageManager.MATCH_ALL)
            for (info in categoryResolved) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg != "android" && !pkg.contains("intentresolver")) {
                    discovered.add(pkg)
                }
            }

            val browseIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE)
            val browseResolved = pm.queryIntentActivities(browseIntent, PackageManager.MATCH_ALL)
            for (info in browseResolved) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg != "android" && !pkg.contains("intentresolver") && pkg != context.packageName) {
                    discovered.add(pkg)
                }
            }

            dynamicBrowserPackages.clear()
            dynamicBrowserPackages.addAll(discovered)
        } catch (_: Throwable) {
        }
        return dynamicBrowserPackages
    }

    /**
     * Redirects the browser's active blocked tab to a clean safe page so the user can reopen Chrome
     * immediately without getting stuck in an infinite block loop.
     */
    fun redirectBrowserTabToSafePage(service: AccessibilityService, sourcePackage: String) {
        if (isAlwaysPrivateBrowser(sourcePackage)) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            return
        }
        try {
            val safeUri = Uri.parse(SAFE_REDIRECT_URL)
            val intent = Intent(Intent.ACTION_VIEW, safeUri).apply {
                if (isBrowserPackage(sourcePackage)) {
                    setPackage(sourcePackage)
                    putExtra(Browser.EXTRA_APPLICATION_ID, sourcePackage)
                }
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            service.startActivity(intent)
        } catch (_: Exception) {
            try {
                val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(SAFE_REDIRECT_URL)).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                service.startActivity(fallback)
            } catch (_: Exception) {
            }
        }
    }
}
