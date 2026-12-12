package com.sentinel.edge.interceptor

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SentinelAccessibilityServiceLifecycleTest {

    @Before
    fun setUp() {
        SentinelAccessibilityService.setRunningForTesting(false)
        SentinelAccessibilityService.setInstanceForTesting(null)
    }

    @After
    fun tearDown() {
        SentinelAccessibilityService.setRunningForTesting(false)
        SentinelAccessibilityService.setInstanceForTesting(null)
    }

    @Test
    fun initialState_isRunningIsFalse() {
        assertFalse(SentinelAccessibilityService.isRunning)
        assertNull(SentinelAccessibilityService.getInstance())
    }

    @Test
    fun runningStateTracking_setRunningForTestingUpdatesRunningStatus() {
        SentinelAccessibilityService.setRunningForTesting(true)
        assertTrue(SentinelAccessibilityService.isRunning)

        SentinelAccessibilityService.setRunningForTesting(false)
        assertFalse(SentinelAccessibilityService.isRunning)
    }

    @Test
    fun visualPackageFilter_identifiesBrowsersSocialAndMediaApps() {
        // Dedicated browsers
        assertTrue(SentinelAccessibilityService.isMonitoredVisualPackage("com.android.chrome"))
        assertTrue(SentinelAccessibilityService.isMonitoredVisualPackage("org.mozilla.firefox"))

        // Social apps (DecisionEngine.SOCIAL_APP_PACKAGES)
        assertTrue(SentinelAccessibilityService.isMonitoredVisualPackage("com.facebook.katana"))
        assertTrue(SentinelAccessibilityService.isMonitoredVisualPackage("com.instagram.android"))
        assertTrue(SentinelAccessibilityService.isMonitoredVisualPackage("com.zhiliaoapp.musically"))

        // Media & community apps
        assertTrue(SentinelAccessibilityService.isMonitoredVisualPackage("com.google.android.youtube"))
        assertTrue(SentinelAccessibilityService.isMonitoredVisualPackage("org.telegram.messenger"))
        assertTrue(SentinelAccessibilityService.isMonitoredVisualPackage("com.discord"))

        // Unmonitored utility apps
        assertFalse(SentinelAccessibilityService.isMonitoredVisualPackage("com.android.calculator2"))
        assertFalse(SentinelAccessibilityService.isMonitoredVisualPackage("com.android.settings"))
    }

    @Test
    fun transientPackageFilter_identifiesSystemOverlays() {
        assertTrue(SentinelAccessibilityService.isTransientOrSystemOverlayPackage("com.android.systemui"))
        assertTrue(SentinelAccessibilityService.isTransientOrSystemOverlayPackage("android"))
        assertFalse(SentinelAccessibilityService.isTransientOrSystemOverlayPackage("com.android.chrome"))
    }
}
