package com.sentinel.edge.interceptor

import android.os.Handler
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScripturePassWatchdogControllerTest {

    @Test
    fun isTransientOrSystemOverlayPackage_identifiesSystemAndKeyboards() {
        assertTrue(ScripturePassWatchdogController.isTransientOrSystemOverlayPackage("com.android.systemui"))
        assertTrue(ScripturePassWatchdogController.isTransientOrSystemOverlayPackage("android"))
        assertTrue(ScripturePassWatchdogController.isTransientOrSystemOverlayPackage("com.google.android.inputmethod.latin"))
        assertTrue(ScripturePassWatchdogController.isTransientOrSystemOverlayPackage("com.samsung.android.honeyboard"))
        assertTrue(ScripturePassWatchdogController.isTransientOrSystemOverlayPackage("com.capyguard.app"))
        assertTrue(ScripturePassWatchdogController.isTransientOrSystemOverlayPackage(""))

        assertFalse(ScripturePassWatchdogController.isTransientOrSystemOverlayPackage("com.google.android.youtube"))
        assertFalse(ScripturePassWatchdogController.isTransientOrSystemOverlayPackage("com.instagram.android"))
        assertFalse(ScripturePassWatchdogController.isTransientOrSystemOverlayPackage("com.google.android.apps.nexuslauncher"))
    }

    @Test
    fun trackForegroundPackageChange_ignoresTransientSystemUiWithoutBackgrounding() {
        val handler = Handler(Looper.getMainLooper())
        val controller = ScripturePassWatchdogController(
            mainHandler = handler,
            scriptureGateManagerProvider = { null },
            isServiceReady = { true },
            getActiveRootPackage = { "com.google.android.youtube" },
            onAppPassExpired = {},
            onWebsitePassExpired = { _, _ -> }
        )

        // User opens YouTube
        controller.trackForegroundPackageChange("com.google.android.youtube", 1_000L)
        assertEquals("com.google.android.youtube", controller.getLastTrackedForegroundPackage())

        // SystemUI appears (volume slider / notification)
        controller.trackForegroundPackageChange("com.android.systemui", 2_000L)
        // YouTube MUST NOT be backgrounded / overwritten by SystemUI
        assertEquals("com.google.android.youtube", controller.getLastTrackedForegroundPackage())

        // User goes home (launcher)
        controller.trackForegroundPackageChange("com.google.android.apps.nexuslauncher", 3_000L)
        assertEquals("com.google.android.apps.nexuslauncher", controller.getLastTrackedForegroundPackage())

        // Screen turns off
        controller.onScreenOff(4_000L)
        assertNull(controller.getLastTrackedForegroundPackage())
    }
}
