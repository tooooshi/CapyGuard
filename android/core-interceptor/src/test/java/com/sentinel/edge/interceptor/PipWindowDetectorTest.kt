package com.sentinel.edge.interceptor

import android.view.accessibility.AccessibilityWindowInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PipWindowDetectorTest {

    private companion object {
        const val YOUTUBE = "com.google.android.youtube"
        const val LAUNCHER = "com.google.android.apps.nexuslauncher"
        const val CHROME = "com.android.chrome"
    }

    @Test
    fun classifyPackageWindows_returnsUnknownWhenEmptyOrBlank() {
        assertEquals(
            PackageWindowMode.UNKNOWN,
            PipWindowDetector.classifyPackageWindows(YOUTUBE, emptyList())
        )
        assertEquals(
            PackageWindowMode.UNKNOWN,
            PipWindowDetector.classifyPackageWindows(
                "",
                listOf(WindowSnapshot(YOUTUBE, AccessibilityWindowInfo.TYPE_APPLICATION, true))
            )
        )
    }

    @Test
    fun classifyPackageWindows_detectsPipOnlyOnHomeScreen() {
        val windows = listOf(
            WindowSnapshot(LAUNCHER, AccessibilityWindowInfo.TYPE_APPLICATION, false),
            WindowSnapshot(YOUTUBE, AccessibilityWindowInfo.TYPE_APPLICATION, true)
        )
        assertEquals(
            PackageWindowMode.PIP_ONLY,
            PipWindowDetector.classifyPackageWindows(YOUTUBE, windows)
        )
        assertEquals(
            PackageWindowMode.FULLSCREEN_OR_NORMAL,
            PipWindowDetector.classifyPackageWindows(LAUNCHER, windows)
        )
    }

    @Test
    fun classifyPackageWindows_prefersFullscreenIfBothNormalAndPipExist() {
        val windows = listOf(
            WindowSnapshot(YOUTUBE, AccessibilityWindowInfo.TYPE_APPLICATION, true),
            WindowSnapshot(YOUTUBE, AccessibilityWindowInfo.TYPE_APPLICATION, false)
        )
        assertEquals(
            PackageWindowMode.FULLSCREEN_OR_NORMAL,
            PipWindowDetector.classifyPackageWindows(YOUTUBE, windows)
        )
    }

    @Test
    fun classifyPackageWindows_ignoresNonApplicationWindowsAndReturnsNotVisible() {
        val windows = listOf(
            WindowSnapshot(LAUNCHER, AccessibilityWindowInfo.TYPE_APPLICATION, false),
            WindowSnapshot(YOUTUBE, AccessibilityWindowInfo.TYPE_SYSTEM, false)
        )
        assertEquals(
            PackageWindowMode.NOT_VISIBLE,
            PipWindowDetector.classifyPackageWindows(YOUTUBE, windows)
        )
    }

    @Test
    fun pipDismissTracker_suppressesTrailingDismissalEventsWithinGraceWindow() {
        var nowMs = 1_000L
        val tracker = PipDismissTracker(clockMs = { nowMs })

        // Cold launch without prior PiP -> not suppressed
        assertFalse(tracker.isRecentPipDismissal(YOUTUBE, LAUNCHER))

        tracker.recordPipSeen(YOUTUBE)
        assertTrue(tracker.isRecentPipDismissal(YOUTUBE, LAUNCHER))
        assertFalse(tracker.isRecentPipDismissal(CHROME, LAUNCHER))

        // If user maximized PiP back to active root -> not suppressed
        assertFalse(tracker.isRecentPipDismissal(YOUTUBE, YOUTUBE))

        // Still within 2000ms grace
        nowMs += PipDismissTracker.PIP_DISMISS_GRACE_MS
        assertTrue(tracker.isRecentPipDismissal(YOUTUBE, LAUNCHER))

        // Expired after 2000ms
        nowMs += 1L
        assertFalse(tracker.isRecentPipDismissal(YOUTUBE, LAUNCHER))
    }

    @Test
    fun pipDismissTracker_clearPackageResetsSuppression() {
        var nowMs = 2_000L
        val tracker = PipDismissTracker(clockMs = { nowMs })

        tracker.recordPipSeen(YOUTUBE)
        assertTrue(tracker.isRecentPipDismissal(YOUTUBE, LAUNCHER))

        tracker.clearPackage(YOUTUBE)
        assertFalse(tracker.isRecentPipDismissal(YOUTUBE, LAUNCHER))
    }
}
