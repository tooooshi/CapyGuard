package com.sentinel.edge.interceptor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonitoredVisualPackageTest {

    @Test
    fun isMonitoredVisualPackage_includesYouTubeSocialBrowsersAndMediaApps() {
        val monitored = listOf(
            "com.google.android.youtube",
            "com.android.chrome",
            "com.instagram.android",
            "com.zhiliaoapp.musically",
            "com.reddit.frontpage",
            "org.telegram.messenger",
            "com.discord"
        )
        for (pkg in monitored) {
            assertTrue("Expected $pkg to be monitored visual package", SentinelAccessibilityService.isMonitoredVisualPackage(pkg))
        }
    }

    @Test
    fun isMonitoredVisualPackage_ignoresSettingsAndUtilityPackages() {
        assertFalse(SentinelAccessibilityService.isMonitoredVisualPackage("com.android.settings"))
        assertFalse(SentinelAccessibilityService.isMonitoredVisualPackage("com.android.calculator2"))
        assertFalse(SentinelAccessibilityService.isMonitoredVisualPackage(""))
    }

    @Test
    fun isBrowserPackage_detectsMajorAndAlwaysPrivateBrowsers() {
        assertTrue(BlockOverlayManager.isBrowserPackage("com.android.chrome"))
        assertTrue(BlockOverlayManager.isBrowserPackage("org.mozilla.firefox"))
        assertTrue(BlockOverlayManager.isBrowserPackage("com.duckduckgo.mobile.android"))
        assertTrue(BlockOverlayManager.isAlwaysPrivateBrowser("org.mozilla.focus"))
        assertFalse(BlockOverlayManager.isBrowserPackage("com.google.android.youtube"))
    }
}
