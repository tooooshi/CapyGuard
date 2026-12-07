package com.sentinel.edge.interceptor

import android.os.Handler
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

/**
 * Owns all debounce, backoff, cooldown, grace-period timestamps, safe-frame counters,
 * and Handler-scheduled trailing browser / social media pulse runnables for
 * [SentinelAccessibilityService].
 *
 * Accepts an injectable [clockMs] provider so every timing rule is deterministically unit-testable.
 */
internal class InspectionThrottleController(
    private val mainHandler: Handler? = null,
    private val onTrailingBrowserInspect: (String) -> Unit = {},
    private val onMediaPulse: (String) -> Unit = {},
    private val onDynamicConfirmationPulse: (String) -> Unit = {},
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() }
) {

    companion object {
        // Base visual frame interval during active scrolling (900ms = ~1.1 FPS)
        const val MIN_ACTIVE_FRAME_INTERVAL_MS = 900L

        // Slower interval when content changes without active user scroll (1800ms)
        const val MIN_PASSIVE_FRAME_INTERVAL_MS = 1800L

        // Minimum interval for lightweight FLAG_SECURE incognito probing when NSFW visual capture is throttled
        const val MIN_SECURE_PROBE_INTERVAL_MS = 500L

        // Minimum interval between AccessibilityNodeInfo tree traversals on noisy content-changed events
        const val MIN_TREE_INSPECT_INTERVAL_MS = 350L

        // Short debounce right after a browser window/tab transition
        const val BROWSER_TRANSITION_TREE_DEBOUNCE_MS = 80L
        const val BROWSER_TRANSITION_WINDOW_MS = 1500L
        const val MIN_TRAILING_DELAY_MS = 70L

        // Minimum interval for structural WebView/Ad checks in non-browser/non-social apps (e.g. email/games)
        const val MIN_STRUCTURAL_PROBE_INTERVAL_MS = 1200L

        // How long after a scroll/window change we consider the user actively navigating
        const val ACTIVE_SCROLL_WINDOW_MS = 3000L

        // Staggered social media linger pulse delays to catch video reels / thirst traps after playback starts
        const val MEDIA_PULSE_DELAY_1_MS = 1200L
        const val MEDIA_PULSE_DELAY_2_MS = 2800L

        // 2-frame confirmation window and quick re-probe delay for dynamic video / playable-ad surfaces
        const val DYNAMIC_CONFIRMATION_WINDOW_MS = 4_500L
        const val DYNAMIC_CONFIRMATION_PULSE_DELAY_MS = 650L

        // Grace period after user explicitly clicks "Not NSFW (Allow)"
        const val ALLOW_GRACE_PERIOD_MS = 15_000L

        // Grace period after Partner unlocks Settings Self-Defense
        const val PARTNER_SETTINGS_UNLOCK_GRACE_MS = 60_000L

        // Rapid double-trigger guard window after an interception
        const val INTERCEPTION_COOLDOWN_MS = 1500L

        // TTL for cached browser URL across toolbar auto-hide during scroll
        const val BROWSER_URL_CACHE_TTL_MS = 120_000L
    }

    private var lastTreeInspectTimeMs = 0L
    private var lastCaptureTimeMs = 0L
    private var lastSecureProbeTimeMs = 0L
    private var lastScrollOrNavTimeMs = 0L
    private var lastWindowStateChangeMs = 0L
    private var lastMonitoredPackage = ""
    private var cachedBrowserPackage = ""
    private var cachedBrowserUrl = ""
    private var cachedBrowserUrlTimeMs = 0L

    @Volatile
    private var consecutiveSafeFrames = 0

    @Volatile
    private var pendingDynamicConfirmPkg: String? = null

    @Volatile
    private var pendingDynamicConfirmTimeMs = 0L

    private var allowGraceUntilMs = 0L
    private var partnerSettingsGraceUntilMs = 0L

    @Volatile
    private var lastInterceptionTimeMs = 0L

    private var pendingTrailingBrowserPkg: String? = null
    private var pendingMediaPulsePkg: String? = null

    private val trailingBrowserInspectRunnable = Runnable {
        val pkg = pendingTrailingBrowserPkg ?: return@Runnable
        pendingTrailingBrowserPkg = null
        onTrailingBrowserInspect(pkg)
    }

    private val mediaPulseRunnable1 = Runnable {
        val pkg = pendingMediaPulsePkg ?: return@Runnable
        onMediaPulse(pkg)
    }

    private val mediaPulseRunnable2 = Runnable {
        val pkg = pendingMediaPulsePkg ?: return@Runnable
        pendingMediaPulsePkg = null
        onMediaPulse(pkg)
    }

    internal val dynamicConfirmPulseRunnable = Runnable {
        val pkg = pendingDynamicConfirmPkg ?: return@Runnable
        onDynamicConfirmationPulse(pkg)
    }

    val hasPendingDynamicConfirmation: Boolean
        get() = pendingDynamicConfirmPkg != null

    fun now(): Long = clockMs()

    fun currentMonitoredPackage(): String = lastMonitoredPackage

    fun isInAllowGrace(now: Long = now()): Boolean = now < allowGraceUntilMs

    fun isInPartnerSettingsGrace(now: Long = now()): Boolean = now < partnerSettingsGraceUntilMs

    fun isInInterceptionCooldown(now: Long = now()): Boolean =
        lastInterceptionTimeMs > 0L && now - lastInterceptionTimeMs < INTERCEPTION_COOLDOWN_MS

    fun grantAllowGrace(durationMs: Long = ALLOW_GRACE_PERIOD_MS) {
        allowGraceUntilMs = now() + durationMs
    }

    fun grantPartnerSettingsGrace(durationMs: Long = PARTNER_SETTINGS_UNLOCK_GRACE_MS) {
        partnerSettingsGraceUntilMs = now() + durationMs
    }

    fun markInterception(now: Long = now()) {
        lastInterceptionTimeMs = now
        clearDynamicVisualConfirmation()
    }

    fun markTreeInspected(now: Long = now()) {
        lastTreeInspectTimeMs = now
    }

    fun markFrameCaptured(now: Long = now()) {
        lastCaptureTimeMs = now
    }

    fun markSecureProbe(now: Long = now()) {
        lastSecureProbeTimeMs = now
    }

    /**
     * Static/browser/photo surfaces confirm on frame #1 immediately.
     * Dynamic video-streaming and non-primary playable-ad surfaces require 2 unsafe visual frames
     * within [DYNAMIC_CONFIRMATION_WINDOW_MS], scheduling a quick confirmation re-probe on frame #1.
     */
    @Synchronized
    fun evaluateDynamicVisualBlockConfirmation(
        sourcePackage: String,
        isDynamicSurface: Boolean,
        now: Long = now()
    ): Boolean {
        if (!isDynamicSurface) {
            clearDynamicVisualConfirmation()
            return true
        }
        val prevPkg = pendingDynamicConfirmPkg
        val prevTime = pendingDynamicConfirmTimeMs
        if (prevPkg == sourcePackage &&
            prevTime > 0L &&
            (now - prevTime) <= DYNAMIC_CONFIRMATION_WINDOW_MS
        ) {
            clearDynamicVisualConfirmation()
            return true
        }
        pendingDynamicConfirmPkg = sourcePackage
        pendingDynamicConfirmTimeMs = now
        mainHandler?.removeCallbacks(dynamicConfirmPulseRunnable)
        mainHandler?.postDelayed(dynamicConfirmPulseRunnable, DYNAMIC_CONFIRMATION_PULSE_DELAY_MS)
        return false
    }

    @Synchronized
    private fun clearDynamicVisualConfirmation() {
        pendingDynamicConfirmPkg = null
        pendingDynamicConfirmTimeMs = 0L
        mainHandler?.removeCallbacks(dynamicConfirmPulseRunnable)
    }

    fun shouldSkipStructuralProbe(eventType: Int, now: Long = now()): Boolean {
        if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            return true
        }
        return eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED &&
            lastTreeInspectTimeMs > 0L &&
            now - lastTreeInspectTimeMs < MIN_STRUCTURAL_PROBE_INTERVAL_MS
    }

    fun recordScrollOrNav(
        eventType: Int,
        sourcePackage: String,
        isBrowserPkg: Boolean,
        now: Long = now()
    ): Boolean {
        val isScrollOrNavEvent = eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED ||
            eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
            eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            sourcePackage != lastMonitoredPackage

        if (isScrollOrNavEvent) {
            lastScrollOrNavTimeMs = now
            if (sourcePackage != lastMonitoredPackage ||
                eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            ) {
                clearBrowserUrlCache()
            }
            if (sourcePackage != lastMonitoredPackage ||
                eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED
            ) {
                clearDynamicVisualConfirmation()
            }
            if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
                eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
            ) {
                lastWindowStateChangeMs = now
                if (isBrowserPkg) {
                    scheduleTrailingBrowserInspection(sourcePackage, 220L)
                }
            }
            if (sourcePackage != lastMonitoredPackage ||
                eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
                eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
                eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED
            ) {
                lastMonitoredPackage = sourcePackage
                consecutiveSafeFrames = 0
            }
        }
        return isScrollOrNavEvent
    }

    /**
     * Prevents [isSafeFrameBackedOff] from permanently locking out visual capture on WebView taps
     * or horizontal carousels that only emit [AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED].
     * Allows at most one re-probe per [MIN_PASSIVE_FRAME_INTERVAL_MS].
     */
    fun recordPassiveContentChange(
        eventType: Int,
        isBrowserOrSocial: Boolean,
        now: Long = now()
    ): Boolean {
        if (eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || !isBrowserOrSocial) {
            return false
        }
        if (consecutiveSafeFrames >= 2 &&
            lastCaptureTimeMs > 0L &&
            now - lastCaptureTimeMs >= MIN_PASSIVE_FRAME_INTERVAL_MS
        ) {
            consecutiveSafeFrames = 1
            return true
        }
        return false
    }

    /**
     * Caches the last known non-blank browser URL per package so scrolling down a page
     * (when Chrome auto-hides its omnibox) does not drop social-media context.
     */
    fun resolveBrowserUrl(
        sourcePackage: String,
        extractedUrl: String,
        isBrowserPkg: Boolean,
        now: Long = now()
    ): String {
        if (!isBrowserPkg) return extractedUrl
        if (extractedUrl.isNotBlank()) {
            cachedBrowserPackage = sourcePackage
            cachedBrowserUrl = extractedUrl
            cachedBrowserUrlTimeMs = now
            return extractedUrl
        }
        if (cachedBrowserPackage == sourcePackage &&
            cachedBrowserUrl.isNotBlank() &&
            now - cachedBrowserUrlTimeMs <= BROWSER_URL_CACHE_TTL_MS
        ) {
            return cachedBrowserUrl
        }
        return ""
    }

    fun clearBrowserUrlCache() {
        cachedBrowserPackage = ""
        cachedBrowserUrl = ""
        cachedBrowserUrlTimeMs = 0L
    }

    fun shouldDebounceTreeInspection(
        eventType: Int,
        isBrowserPkg: Boolean,
        sourcePackage: String,
        now: Long = now()
    ): Boolean {
        val treeDebounceMs = if (lastWindowStateChangeMs > 0L &&
            now - lastWindowStateChangeMs < BROWSER_TRANSITION_WINDOW_MS &&
            isBrowserPkg
        ) {
            BROWSER_TRANSITION_TREE_DEBOUNCE_MS
        } else {
            MIN_TREE_INSPECT_INTERVAL_MS
        }
        val isDebounceableEvent = eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
            eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED

        if (isDebounceableEvent &&
            lastTreeInspectTimeMs > 0L &&
            now - lastTreeInspectTimeMs < treeDebounceMs
        ) {
            if (isBrowserPkg) {
                val remainingMs = (treeDebounceMs - (now - lastTreeInspectTimeMs))
                    .coerceAtLeast(MIN_TRAILING_DELAY_MS)
                scheduleTrailingBrowserInspection(sourcePackage, remainingMs)
            }
            return true
        }
        lastTreeInspectTimeMs = now
        return false
    }

    fun isActivelyScrolling(now: Long = now()): Boolean =
        lastScrollOrNavTimeMs > 0L && (now - lastScrollOrNavTimeMs) <= ACTIVE_SCROLL_WINDOW_MS

    fun isSafeFrameBackedOff(isPrimaryVisualPkg: Boolean, now: Long = now()): Boolean {
        val safeFrameCeiling = if (isPrimaryVisualPkg) 2 else 1
        return !isActivelyScrolling(now) && consecutiveSafeFrames >= safeFrameCeiling
    }

    fun canCaptureFrame(isPrimaryVisualPkg: Boolean, now: Long = now()): Boolean {
        if (isSafeFrameBackedOff(isPrimaryVisualPkg, now)) return false
        val requiredIntervalMs = if (isActivelyScrolling(now)) {
            MIN_ACTIVE_FRAME_INTERVAL_MS
        } else {
            MIN_PASSIVE_FRAME_INTERVAL_MS
        }
        return lastCaptureTimeMs == 0L || now - lastCaptureTimeMs >= requiredIntervalMs
    }

    fun canRunSettledFullCapture(now: Long = now()): Boolean =
        consecutiveSafeFrames < 2 &&
            (lastCaptureTimeMs == 0L || now - lastCaptureTimeMs >= MIN_ACTIVE_FRAME_INTERVAL_MS)

    fun canRunSecureProbe(now: Long = now()): Boolean =
        lastSecureProbeTimeMs == 0L || now - lastSecureProbeTimeMs >= MIN_SECURE_PROBE_INTERVAL_MS

    fun recordSafeFrame() {
        clearDynamicVisualConfirmation()
        consecutiveSafeFrames++
    }

    fun resetSafeFrames() {
        consecutiveSafeFrames = 0
    }

    fun getConsecutiveSafeFrames(): Int = consecutiveSafeFrames

    fun scheduleTrailingBrowserInspection(sourcePackage: String, delayMs: Long) {
        pendingTrailingBrowserPkg = sourcePackage
        mainHandler?.removeCallbacks(trailingBrowserInspectRunnable)
        mainHandler?.postDelayed(trailingBrowserInspectRunnable, delayMs)
    }

    fun cancelTrailingBrowserInspection() {
        pendingTrailingBrowserPkg = null
        mainHandler?.removeCallbacks(trailingBrowserInspectRunnable)
    }

    fun scheduleMediaPulses(sourcePackage: String) {
        pendingMediaPulsePkg = sourcePackage
        mainHandler?.removeCallbacks(mediaPulseRunnable1)
        mainHandler?.removeCallbacks(mediaPulseRunnable2)
        mainHandler?.postDelayed(mediaPulseRunnable1, MEDIA_PULSE_DELAY_1_MS)
        mainHandler?.postDelayed(mediaPulseRunnable2, MEDIA_PULSE_DELAY_2_MS)
    }

    fun cancelMediaPulses() {
        pendingMediaPulsePkg = null
        mainHandler?.removeCallbacks(mediaPulseRunnable1)
        mainHandler?.removeCallbacks(mediaPulseRunnable2)
    }

    fun cancelAll() {
        cancelTrailingBrowserInspection()
        cancelMediaPulses()
        clearDynamicVisualConfirmation()
    }

    fun hasPendingTrailingBrowserInspection(): Boolean = pendingTrailingBrowserPkg != null

    fun getPendingTrailingBrowserPackage(): String? = pendingTrailingBrowserPkg

    fun triggerTrailingBrowserInspectionForTest() {
        trailingBrowserInspectRunnable.run()
    }
}
