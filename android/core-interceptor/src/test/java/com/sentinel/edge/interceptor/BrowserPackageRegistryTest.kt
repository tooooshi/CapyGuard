package com.sentinel.edge.interceptor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserPackageRegistryTest {

    @Test
    fun isBrowserPackage_recognizesKnownAndHeuristicBrowsers() {
        val expectedBrowsers = listOf(
            "com.android.chrome",
            "org.mozilla.firefox",
            "com.brave.browser",
            "com.sec.android.app.sbrowser",
            "com.microsoft.emmx",
            "mark.via.gp",
            "org.cromite.cromite",
            "com.example.custombrowser",
            "org.custom.chromium.fork"
        )
        for (pkg in expectedBrowsers) {
            assertTrue("Expected $pkg to be detected as browser", BrowserPackageRegistry.isBrowserPackage(pkg))
            assertTrue("Expected forwarding shim to detect $pkg", BlockOverlayManager.isBrowserPackage(pkg))
        }
    }

    @Test
    fun isBrowserPackage_rejectsEmptyAndNonBrowserApps() {
        val nonBrowsers = listOf(
            "",
            "com.instagram.android",
            "com.google.android.youtube",
            "com.android.settings",
            "com.whatsapp"
        )
        for (pkg in nonBrowsers) {
            assertFalse("Expected $pkg NOT to be detected as browser", BrowserPackageRegistry.isBrowserPackage(pkg))
            assertFalse("Expected forwarding shim NOT to detect $pkg", BlockOverlayManager.isBrowserPackage(pkg))
        }
    }

    @Test
    fun isAlwaysPrivateBrowser_matchesDedicatedPrivateBrowsersOnly() {
        val alwaysPrivate = listOf(
            "org.mozilla.focus",
            "org.mozilla.klar",
            "com.duckduckgo.mobile.android",
            "org.torproject.torbrowser"
        )
        for (pkg in alwaysPrivate) {
            assertTrue("Expected $pkg to be always-private", BrowserPackageRegistry.isAlwaysPrivateBrowser(pkg))
            assertTrue("Expected forwarding shim to match $pkg", BlockOverlayManager.isAlwaysPrivateBrowser(pkg))
            assertTrue("Always-private browser $pkg must also be a browser", BrowserPackageRegistry.isBrowserPackage(pkg))
        }

        assertFalse(BrowserPackageRegistry.isAlwaysPrivateBrowser("com.android.chrome"))
        assertFalse(BrowserPackageRegistry.isAlwaysPrivateBrowser("org.mozilla.firefox"))
        assertFalse(BlockOverlayManager.isAlwaysPrivateBrowser("com.brave.browser"))
    }

    @Test
    fun companionForwardingConstants_matchRegistryAndLayout() {
        assertEquals(BrowserPackageRegistry.SAFE_REDIRECT_URL, BlockOverlayManager.SAFE_REDIRECT_URL)
        assertEquals(BrowserPackageRegistry.BROWSER_PACKAGES, BlockOverlayManager.BROWSER_PACKAGES)
        assertEquals(BrowserPackageRegistry.ALWAYS_PRIVATE_BROWSERS, BlockOverlayManager.ALWAYS_PRIVATE_BROWSERS)
        assertEquals(ElementCoverLayout.MIN_ELEMENT_COVER_DP, BlockOverlayManager.MIN_ELEMENT_COVER_DP)
    }
}
