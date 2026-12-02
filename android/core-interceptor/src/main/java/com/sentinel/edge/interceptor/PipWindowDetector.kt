package com.sentinel.edge.interceptor

import android.os.SystemClock
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Describes how a target package is currently displayed among interactive OS windows.
 */
enum class PackageWindowMode {
    /** At least one non-PiP application window for the package is visible. */
    FULLSCREEN_OR_NORMAL,

    /** The package is only visible as a floating Picture-in-Picture (PiP) window. */
    PIP_ONLY,

    /** The OS reported interactive windows, and none belong to the target package. */
    NOT_VISIBLE,

    /** Window list was unavailable or empty; caller should fall back to normal checks. */
    UNKNOWN
}

/**
 * Lightweight, testable snapshot of an [AccessibilityWindowInfo] entry.
 */
data class WindowSnapshot(
    val packageName: String,
    val windowType: Int,
    val isInPictureInPictureMode: Boolean
)

/**
 * Classifies whether accessibility events from a package originate from a floating
 * Picture-in-Picture (PiP) window rather than a fullscreen/normal app window.
 */
object PipWindowDetector {

    fun classifyPackageWindows(
        sourcePackage: String,
        windows: List<WindowSnapshot>
    ): PackageWindowMode {
        if (sourcePackage.isBlank() || windows.isEmpty()) {
            return PackageWindowMode.UNKNOWN
        }
        val appWindows = windows.filter {
            it.windowType == AccessibilityWindowInfo.TYPE_APPLICATION &&
                it.packageName == sourcePackage
        }
        if (appWindows.isEmpty()) {
            return PackageWindowMode.NOT_VISIBLE
        }
        return if (appWindows.any { !it.isInPictureInPictureMode }) {
            PackageWindowMode.FULLSCREEN_OR_NORMAL
        } else {
            PackageWindowMode.PIP_ONLY
        }
    }

    fun classifyFromServiceWindows(
        sourcePackage: String,
        windows: List<AccessibilityWindowInfo>?
    ): PackageWindowMode {
        if (sourcePackage.isBlank() || windows.isNullOrEmpty()) {
            return PackageWindowMode.UNKNOWN
        }
        val snapshots = windows.mapNotNull { win ->
            try {
                val pkg = win.root?.packageName?.toString().orEmpty()
                WindowSnapshot(
                    packageName = pkg,
                    windowType = win.type,
                    isInPictureInPictureMode = win.isInPictureInPictureMode
                )
            } catch (_: Throwable) {
                null
            }
        }
        return classifyPackageWindows(sourcePackage, snapshots)
    }
}

/**
 * Tracks recently observed PiP packages so dismissing a floating PiP window on the Home
 * screen does not falsely re-trigger a fullscreen blocker on trailing window-close events.
 */
internal class PipDismissTracker(
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() }
) {

    companion object {
        const val PIP_DISMISS_GRACE_MS = 2000L
    }

    private var lastPipPackage: String? = null
    private var lastPipSeenMs: Long = 0L

    fun recordPipSeen(packageName: String, now: Long = clockMs()) {
        if (packageName.isBlank()) return
        lastPipPackage = packageName
        lastPipSeenMs = now
    }

    fun clearPackage(packageName: String) {
        if (lastPipPackage == packageName) {
            lastPipPackage = null
            lastPipSeenMs = 0L
        }
    }

    fun isRecentPipDismissal(
        sourcePackage: String,
        activeRootPackage: String?,
        now: Long = clockMs()
    ): Boolean {
        if (sourcePackage.isBlank() || sourcePackage != lastPipPackage || lastPipSeenMs <= 0L) {
            return false
        }
        if (activeRootPackage == sourcePackage) {
            return false
        }
        val elapsed = now - lastPipSeenMs
        return elapsed in 0L..PIP_DISMISS_GRACE_MS
    }
}
