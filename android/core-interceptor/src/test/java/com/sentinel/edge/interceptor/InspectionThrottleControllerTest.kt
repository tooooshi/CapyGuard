package com.sentinel.edge.interceptor

import android.view.accessibility.AccessibilityEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InspectionThrottleControllerTest {

    @Test
    fun allowGrace_andPartnerSettingsGrace_respectExactExpiry() {
        var nowMs = 10_000L
        val controller = InspectionThrottleController(clockMs = { nowMs })

        assertFalse(controller.isInAllowGrace())
        assertFalse(controller.isInPartnerSettingsGrace())

        controller.grantAllowGrace()
        assertTrue(controller.isInAllowGrace())
        nowMs += InspectionThrottleController.ALLOW_GRACE_PERIOD_MS - 1L
        assertTrue(controller.isInAllowGrace())
        nowMs += 1L
        assertFalse(controller.isInAllowGrace())

        controller.grantPartnerSettingsGrace()
        assertTrue(controller.isInPartnerSettingsGrace())
        nowMs += InspectionThrottleController.PARTNER_SETTINGS_UNLOCK_GRACE_MS - 1L
        assertTrue(controller.isInPartnerSettingsGrace())
        nowMs += 1L
        assertFalse(controller.isInPartnerSettingsGrace())
    }

    @Test
    fun interceptionCooldown_blocksRapidRetriggersUntilWindowElapses() {
        var nowMs = 5_000L
        val controller = InspectionThrottleController(clockMs = { nowMs })

        assertFalse(controller.isInInterceptionCooldown())
        controller.markInterception()
        assertTrue(controller.isInInterceptionCooldown())

        nowMs += InspectionThrottleController.INTERCEPTION_COOLDOWN_MS - 1L
        assertTrue(controller.isInInterceptionCooldown())

        nowMs += 1L
        assertFalse(controller.isInInterceptionCooldown())
    }

    @Test
    fun treeInspectionDebounce_usesShortWindowAfterBrowserTransition() {
        var nowMs = 20_000L
        val controller = InspectionThrottleController(clockMs = { nowMs })

        // Simulate browser window state change
        controller.recordScrollOrNav(
            eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            sourcePackage = "com.android.chrome",
            isBrowserPkg = true
        )
        // First tree inspection passes
        assertFalse(
            controller.shouldDebounceTreeInspection(
                eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                isBrowserPkg = true,
                sourcePackage = "com.android.chrome"
            )
        )

        // 50ms later (< 80ms browser transition debounce) -> debounced
        nowMs += 50L
        assertTrue(
            controller.shouldDebounceTreeInspection(
                eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                isBrowserPkg = true,
                sourcePackage = "com.android.chrome"
            )
        )

        // 80ms after first inspect -> allowed
        nowMs += 30L
        assertFalse(
            controller.shouldDebounceTreeInspection(
                eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                isBrowserPkg = true,
                sourcePackage = "com.android.chrome"
            )
        )

        // After browser transition window (> 1500ms) -> falls back to 350ms standard debounce
        nowMs += 2_000L
        assertFalse(
            controller.shouldDebounceTreeInspection(
                eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                isBrowserPkg = true,
                sourcePackage = "com.android.chrome"
            )
        )
        nowMs += 200L
        assertTrue(
            controller.shouldDebounceTreeInspection(
                eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                isBrowserPkg = true,
                sourcePackage = "com.android.chrome"
            )
        )
        nowMs += 150L
        assertFalse(
            controller.shouldDebounceTreeInspection(
                eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                isBrowserPkg = true,
                sourcePackage = "com.android.chrome"
            )
        )
    }

    @Test
    fun safeFrameBackoff_pausesStaticCaptureAndResetsOnScroll() {
        var nowMs = 30_000L
        val controller = InspectionThrottleController(clockMs = { nowMs })

        controller.recordScrollOrNav(
            eventType = AccessibilityEvent.TYPE_VIEW_SCROLLED,
            sourcePackage = "com.instagram.android",
            isBrowserPkg = false
        )
        assertTrue(controller.isActivelyScrolling())
        assertTrue(controller.canCaptureFrame(isPrimaryVisualPkg = true))

        // Record capture and verify active interval (900ms)
        controller.markFrameCaptured()
        nowMs += 899L
        assertFalse(controller.canCaptureFrame(isPrimaryVisualPkg = true))
        nowMs += 1L
        assertTrue(controller.canCaptureFrame(isPrimaryVisualPkg = true))

        // Advance past active scroll window (3000ms)
        nowMs += InspectionThrottleController.ACTIVE_SCROLL_WINDOW_MS + 100L
        assertFalse(controller.isActivelyScrolling())

        // Primary visual app backs off after 2 consecutive safe frames; non-primary after 1
        controller.recordSafeFrame()
        assertEquals(1, controller.getConsecutiveSafeFrames())
        assertTrue(controller.isSafeFrameBackedOff(isPrimaryVisualPkg = false))
        assertFalse(controller.isSafeFrameBackedOff(isPrimaryVisualPkg = true))

        controller.recordSafeFrame()
        assertEquals(2, controller.getConsecutiveSafeFrames())
        assertTrue(controller.isSafeFrameBackedOff(isPrimaryVisualPkg = true))
        assertFalse(controller.canCaptureFrame(isPrimaryVisualPkg = true))

        // Scrolling resets safe frame counter and resumes capture
        controller.recordScrollOrNav(
            eventType = AccessibilityEvent.TYPE_VIEW_SCROLLED,
            sourcePackage = "com.instagram.android",
            isBrowserPkg = false
        )
        assertEquals(0, controller.getConsecutiveSafeFrames())
        assertFalse(controller.isSafeFrameBackedOff(isPrimaryVisualPkg = true))
        assertTrue(controller.canCaptureFrame(isPrimaryVisualPkg = true))
    }

    @Test
    fun structuralProbe_andSecureProbe_respectThrottleIntervals() {
        var nowMs = 40_000L
        val controller = InspectionThrottleController(clockMs = { nowMs })

        // Content-changed is always skipped for non-primary apps
        assertTrue(controller.shouldSkipStructuralProbe(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED))
        assertFalse(controller.shouldSkipStructuralProbe(AccessibilityEvent.TYPE_VIEW_SCROLLED))

        controller.markTreeInspected()
        nowMs += 500L
        assertTrue(controller.shouldSkipStructuralProbe(AccessibilityEvent.TYPE_VIEW_SCROLLED))
        nowMs += 700L
        assertFalse(controller.shouldSkipStructuralProbe(AccessibilityEvent.TYPE_VIEW_SCROLLED))

        // Secure probe throttle (500ms)
        assertTrue(controller.canRunSecureProbe())
        controller.markSecureProbe()
        nowMs += 499L
        assertFalse(controller.canRunSecureProbe())
        nowMs += 1L
        assertTrue(controller.canRunSecureProbe())
    }

    @Test
    fun browserUrlCache_persistsAcrossToolbarAutoHideAndClearsOnNavigation() {
        var nowMs = 50_000L
        val controller = InspectionThrottleController(clockMs = { nowMs })

        // Non-blank URL populates cache
        val initial = controller.resolveBrowserUrl(
            sourcePackage = "com.android.chrome",
            extractedUrl = "https://www.instagram.com/candaceswanepoel/",
            isBrowserPkg = true
        )
        assertEquals("https://www.instagram.com/candaceswanepoel/", initial)

        // Scrolling hides Chrome omnibox (extractedUrl = "") -> cached URL is preserved
        nowMs += 5_000L
        val hiddenToolbar = controller.resolveBrowserUrl(
            sourcePackage = "com.android.chrome",
            extractedUrl = "",
            isBrowserPkg = true
        )
        assertEquals("https://www.instagram.com/candaceswanepoel/", hiddenToolbar)

        // Window state change (e.g. tab switch) clears cached URL
        controller.recordScrollOrNav(
            eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            sourcePackage = "com.android.chrome",
            isBrowserPkg = true
        )
        assertEquals(
            "",
            controller.resolveBrowserUrl(
                sourcePackage = "com.android.chrome",
                extractedUrl = "",
                isBrowserPkg = true
            )
        )

        // Re-populate and verify TTL expiration
        controller.resolveBrowserUrl(
            sourcePackage = "com.android.chrome",
            extractedUrl = "https://www.instagram.com/p/demo/",
            isBrowserPkg = true
        )
        nowMs += InspectionThrottleController.BROWSER_URL_CACHE_TTL_MS + 1L
        assertEquals(
            "",
            controller.resolveBrowserUrl(
                sourcePackage = "com.android.chrome",
                extractedUrl = "",
                isBrowserPkg = true
            )
        )
    }

    @Test
    fun passiveContentChange_allowsPeriodicReprobeAfterBackoffInBrowserOrSocial() {
        var nowMs = 60_000L
        val controller = InspectionThrottleController(clockMs = { nowMs })

        controller.markFrameCaptured()
        controller.recordSafeFrame()
        controller.recordSafeFrame()
        nowMs += InspectionThrottleController.ACTIVE_SCROLL_WINDOW_MS + 100L
        assertTrue(controller.isSafeFrameBackedOff(isPrimaryVisualPkg = true))

        // Content change resets consecutiveSafeFrames from 2 to 1 once MIN_PASSIVE_FRAME_INTERVAL_MS elapses
        assertTrue(
            controller.recordPassiveContentChange(
                eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                isBrowserOrSocial = true
            )
        )
        assertEquals(1, controller.getConsecutiveSafeFrames())
        assertFalse(controller.isSafeFrameBackedOff(isPrimaryVisualPkg = true))
        assertTrue(controller.canCaptureFrame(isPrimaryVisualPkg = true))
    }

    @Test
    fun viewTextChanged_debouncesRapidKeystrokesAndSchedulesTrailingInspectionInBrowser() {
        var nowMs = 10_000L
        var trailingInspectedPkg: String? = null
        val controller = InspectionThrottleController(
            onTrailingBrowserInspect = { pkg -> trailingInspectedPkg = pkg },
            clockMs = { nowMs }
        )

        // Initial keystroke passes immediately
        assertFalse(
            controller.shouldDebounceTreeInspection(
                eventType = AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
                isBrowserPkg = true,
                sourcePackage = "com.android.chrome"
            )
        )
        assertFalse(controller.hasPendingTrailingBrowserInspection())

        // Keystroke 50ms later is debounced and schedules trailing inspection
        nowMs += 50L
        assertTrue(
            controller.shouldDebounceTreeInspection(
                eventType = AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
                isBrowserPkg = true,
                sourcePackage = "com.android.chrome"
            )
        )
        assertTrue(controller.hasPendingTrailingBrowserInspection())
        assertEquals("com.android.chrome", controller.getPendingTrailingBrowserPackage())

        // Execute trailing inspection runnable
        controller.triggerTrailingBrowserInspectionForTest()
        assertEquals("com.android.chrome", trailingInspectedPkg)
        assertFalse(controller.hasPendingTrailingBrowserInspection())

        // Keystroke after debounce interval passes immediately
        nowMs += InspectionThrottleController.MIN_TREE_INSPECT_INTERVAL_MS
        assertFalse(
            controller.shouldDebounceTreeInspection(
                eventType = AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
                isBrowserPkg = true,
                sourcePackage = "com.android.chrome"
            )
        )
    }

    @Test
    fun viewTextChanged_inNonBrowser_debouncesWithoutSchedulingTrailingInspection() {
        var nowMs = 15_000L
        val controller = InspectionThrottleController(clockMs = { nowMs })

        // First inspect
        assertFalse(
            controller.shouldDebounceTreeInspection(
                eventType = AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
                isBrowserPkg = false,
                sourcePackage = "com.whatsapp"
            )
        )

        // Second inspect within interval is debounced, but does NOT schedule trailing browser inspection
        nowMs += 50L
        assertTrue(
            controller.shouldDebounceTreeInspection(
                eventType = AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
                isBrowserPkg = false,
                sourcePackage = "com.whatsapp"
            )
        )
        assertFalse(controller.hasPendingTrailingBrowserInspection())
    }

    @Test
    fun dynamicVisualBlockConfirmation_blocksStaticImmediatelyAndRequiresTwoFramesForVideoOrAds() {
        var nowMs = 70_000L
        var pulsedPkg: String? = null
        val controller = InspectionThrottleController(
            onDynamicConfirmationPulse = { pkg -> pulsedPkg = pkg },
            clockMs = { nowMs }
        )

        // 1. Static / browser / photo feed surfaces confirm immediately on frame #1
        assertTrue(
            controller.evaluateDynamicVisualBlockConfirmation(
                sourcePackage = "com.android.chrome",
                isDynamicSurface = false
            )
        )
        assertFalse(controller.hasPendingDynamicConfirmation)

        // 2. Dynamic surface (e.g. YouTube Shorts / playable ad) suppresses frame #1 and arms confirmation
        assertFalse(
            controller.evaluateDynamicVisualBlockConfirmation(
                sourcePackage = "com.google.android.youtube",
                isDynamicSurface = true
            )
        )
        assertTrue(controller.hasPendingDynamicConfirmation)

        // Scheduled confirmation pulse fires
        controller.dynamicConfirmPulseRunnable.run()
        assertEquals("com.google.android.youtube", pulsedPkg)

        // Frame #2 within DYNAMIC_CONFIRMATION_WINDOW_MS confirms block and clears pending state
        nowMs += InspectionThrottleController.DYNAMIC_CONFIRMATION_PULSE_DELAY_MS
        assertTrue(
            controller.evaluateDynamicVisualBlockConfirmation(
                sourcePackage = "com.google.android.youtube",
                isDynamicSurface = true
            )
        )
        assertFalse(controller.hasPendingDynamicConfirmation)

        // 3. Scroll or safe frame clears pending frame #1
        assertFalse(
            controller.evaluateDynamicVisualBlockConfirmation(
                sourcePackage = "com.google.android.youtube",
                isDynamicSurface = true
            )
        )
        assertTrue(controller.hasPendingDynamicConfirmation)
        controller.recordScrollOrNav(
            eventType = AccessibilityEvent.TYPE_VIEW_SCROLLED,
            sourcePackage = "com.google.android.youtube",
            isBrowserPkg = false
        )
        assertFalse(controller.hasPendingDynamicConfirmation)

        // Safe frame also clears pending frame #1
        assertFalse(
            controller.evaluateDynamicVisualBlockConfirmation(
                sourcePackage = "com.google.android.youtube",
                isDynamicSurface = true
            )
        )
        controller.recordSafeFrame()
        assertFalse(controller.hasPendingDynamicConfirmation)

        // 4. Frame #2 after DYNAMIC_CONFIRMATION_WINDOW_MS expires re-arms as frame #1
        assertFalse(
            controller.evaluateDynamicVisualBlockConfirmation(
                sourcePackage = "com.example.mobilegame",
                isDynamicSurface = true
            )
        )
        nowMs += InspectionThrottleController.DYNAMIC_CONFIRMATION_WINDOW_MS + 1L
        assertFalse(
            controller.evaluateDynamicVisualBlockConfirmation(
                sourcePackage = "com.example.mobilegame",
                isDynamicSurface = true
            )
        )
    }
}
