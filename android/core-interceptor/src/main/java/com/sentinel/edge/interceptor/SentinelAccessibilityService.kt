package com.sentinel.edge.interceptor

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.sentinel.edge.decision.CustomFilterManager
import com.sentinel.edge.decision.DecisionEngine
import com.sentinel.edge.decision.DecisionResult
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.ml.TFLiteEmbeddingEngine
import com.sentinel.edge.policy.AccountabilityPasscodeManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * SentinelAccessibilityService (CapyGuard Zen Shield)
 *
 * Core OS interceptor service running with Accessibility privileges:
 * - Dynamic Alternative Browser Discovery via PackageManager (catches Via, Cromite, Tor, Fennec, UC, etc.).
 * - Structural WebView & Ad-SDK Sentinel: stays at 0% CPU in normal apps, but automatically wakes up on
 *   window/scroll events if an app mounts an embedded WebView (opened email body, in-app browser) or Ad container.
 * - Inspects AccessibilityNodeInfo trees across 3 semantic channels (URL bar, media alt-text, body text).
 * - Incognito & Private Tab Guard (immune to 3-dot overflow menu false positives).
 * - No-ADB Settings Self-Defense with Partner PIN when Accountability Lock is armed.
 */
class SentinelAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "CapyGuardA11y"

        // Base visual frame interval during active scrolling (900ms = ~1.1 FPS)
        private const val MIN_ACTIVE_FRAME_INTERVAL_MS = 900L

        // Slower interval when content changes without active user scroll (1800ms)
        private const val MIN_PASSIVE_FRAME_INTERVAL_MS = 1800L

        // Minimum interval for lightweight FLAG_SECURE incognito probing when NSFW visual capture is throttled
        private const val MIN_SECURE_PROBE_INTERVAL_MS = 500L

        // Minimum interval between AccessibilityNodeInfo tree traversals on noisy content-changed events
        private const val MIN_TREE_INSPECT_INTERVAL_MS = 350L

        // Minimum interval for structural WebView/Ad checks in non-browser/non-social apps (e.g. email/games)
        private const val MIN_STRUCTURAL_PROBE_INTERVAL_MS = 1200L

        // How long after a scroll/window change we consider the user actively navigating
        private const val ACTIVE_SCROLL_WINDOW_MS = 3000L

        // Staggered social media linger pulse delays to catch video reels / thirst traps after playback starts
        private const val MEDIA_PULSE_DELAY_1_MS = 1200L
        private const val MEDIA_PULSE_DELAY_2_MS = 2800L

        // Grace period after user explicitly clicks "Not NSFW (Allow)"
        private const val ALLOW_GRACE_PERIOD_MS = 15_000L

        // Grace period after Partner unlocks Settings Self-Defense
        private const val PARTNER_SETTINGS_UNLOCK_GRACE_MS = 60_000L

        // Dedicated media/community apps where visual media feeds exist
        private val MONITORED_MEDIA_PACKAGES = setOf(
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "com.discord",
            "com.tumblr",
            "com.imgur.mobile",
            "tv.twitch.android.app",
            "com.vkontakte.android",
            "com.baidu.tieba",
            "com.zhihu.android",
            "com.lemon8.app",
            "com.google.android.youtube"
        )

        /**
         * Gate 1 (Primary Visual App Filter): Returns true for dedicated Browsers (including dynamically
         * discovered alternative browsers via PackageManager), Social Feeds, and Media/Community apps.
         */
        fun isMonitoredVisualPackage(pkg: String): Boolean {
            if (BlockOverlayManager.isBrowserPackage(pkg)) return true
            if (pkg in DecisionEngine.SOCIAL_APP_PACKAGES) return true
            if (pkg in MONITORED_MEDIA_PACKAGES) return true
            val lower = pkg.lowercase()
            return lower.contains("webview") ||
                    lower.contains("reddit") ||
                    lower.contains("instagram") ||
                    lower.contains("tiktok") ||
                    lower.contains("twitter") ||
                    lower.contains("telegram") ||
                    lower.contains("discord") ||
                    lower.contains("youtube")
        }

        private fun isWebViewContainerNode(className: String, viewId: String): Boolean {
            val lowerClass = className.lowercase()
            val lowerId = viewId.lowercase()
            return lowerClass.contains("webview") ||
                    lowerClass.contains("geckoview") ||
                    lowerClass.startsWith("org.chromium.content") ||
                    lowerId.contains("webview") ||
                    lowerId.contains("web_contents")
        }

        private fun isNodeInsideWebView(node: AccessibilityNodeInfo?): Boolean {
            var current: AccessibilityNodeInfo? = node
            var depth = 0
            while (current != null && depth < 64) {
                val cls = current.className?.toString() ?: ""
                val id = current.viewIdResourceName ?: ""
                if (isWebViewContainerNode(cls, id)) {
                    return true
                }
                current = try {
                    current.parent
                } catch (_: Throwable) {
                    null
                }
                depth++
            }
            return false
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val screenshotExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private lateinit var tfliteEngine: TFLiteEmbeddingEngine
    private lateinit var vectorStore: VectorStoreRepository
    private lateinit var customFilterManager: CustomFilterManager
    private lateinit var accountabilityManager: AccountabilityPasscodeManager
    private lateinit var partnerWebhookManager: com.sentinel.edge.policy.PartnerWebhookManager
    private lateinit var decisionEngine: DecisionEngine
    private lateinit var overlayManager: BlockOverlayManager

    private var lastTreeInspectTimeMs = 0L
    private var lastCaptureTimeMs = 0L
    private var lastSecureProbeTimeMs = 0L
    private var lastScrollOrNavTimeMs = 0L
    private var lastWindowStateChangeMs = 0L
    private var lastMonitoredPackage = ""
    @Volatile
    private var consecutiveSafeFrames = 0
    private var allowGraceUntilMs = 0L
    private var partnerSettingsGraceUntilMs = 0L
    @Volatile
    private var lastInterceptionTimeMs = 0L
    private val isEvaluatingFrame = AtomicBoolean(false)
    private var isPackageReceiverRegistered = false
    private var pendingTrailingBrowserPkg: String? = null
    private var pendingMediaPulsePkg: String? = null

    private val trailingBrowserInspectRunnable = Runnable {
        val pkg = pendingTrailingBrowserPkg ?: return@Runnable
        pendingTrailingBrowserPkg = null
        runSettledBrowserInspection(pkg)
    }

    private val mediaPulseRunnable1 = Runnable {
        val pkg = pendingMediaPulsePkg ?: return@Runnable
        runMediaPulse(pkg)
    }

    private val mediaPulseRunnable2 = Runnable {
        val pkg = pendingMediaPulsePkg ?: return@Runnable
        pendingMediaPulsePkg = null
        runMediaPulse(pkg)
    }

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            serviceScope.launch(Dispatchers.IO) {
                val discovered = BlockOverlayManager.refreshInstalledBrowsers(applicationContext)
                Log.i(TAG, "Updated installed browser registry (${discovered.size} browsers).")
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "CapyGuard Zen Shield connected to Android accessibility manager.")

        try {
            tfliteEngine = TFLiteEmbeddingEngine(applicationContext)
            vectorStore = VectorStoreRepository.create(applicationContext)
            customFilterManager = CustomFilterManager(applicationContext)
            accountabilityManager = AccountabilityPasscodeManager(applicationContext)
            partnerWebhookManager = com.sentinel.edge.policy.PartnerWebhookManager(applicationContext)
            decisionEngine = DecisionEngine(tfliteEngine, vectorStore, customFilterManager)
            overlayManager = BlockOverlayManager(this, vectorStore)

            serviceScope.launch(Dispatchers.IO) {
                try {
                    val browsers = BlockOverlayManager.refreshInstalledBrowsers(applicationContext)
                    Log.i(TAG, "Discovered ${browsers.size} browser packages via PackageManager.")
                    vectorStore.warmUpCache()
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to warm up caches", t)
                }
            }

            registerBrowserPackageReceiver()
        } catch (t: Throwable) {
            Log.e(TAG, "Error during onServiceConnected", t)
        }
    }

    private fun registerBrowserPackageReceiver() {
        if (isPackageReceiverRegistered) return
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(packageChangeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(packageChangeReceiver, filter)
            }
            isPackageReceiverRegistered = true
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to register package change receiver", t)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!::decisionEngine.isInitialized || !::overlayManager.isInitialized) return

        try {
            // Do not re-evaluate while the fullscreen CapyGuard Zen Shield overlay is currently displayed
            if (overlayManager.isFullscreenOverlayShowing()) {
                return
            }

            val now = SystemClock.elapsedRealtime()
            val rawPackage = event.packageName?.toString()
                ?: try { event.source?.packageName?.toString() } catch (_: Throwable) { null }
                ?: try { rootInActiveWindow?.packageName?.toString() } catch (_: Throwable) { null }
            val sourcePackage = rawPackage ?: lastMonitoredPackage

            val eventType = event.eventType

            // Ignore events originating from CapyGuard itself, keyboards, notification shade, or system UI
            if (sourcePackage.isEmpty() ||
                sourcePackage == packageName ||
                sourcePackage == "com.android.systemui" ||
                sourcePackage == "android" ||
                sourcePackage.contains("inputmethod") ||
                sourcePackage.contains("keyboard") ||
                sourcePackage.contains("launcher")
            ) {
                if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                    (sourcePackage == "com.android.systemui" ||
                        sourcePackage == "android" ||
                        sourcePackage.contains("launcher"))
                ) {
                    overlayManager.dismissAllElementCovers()
                }
                return
            }

            // If the user currently has the notification drawer, quick settings, or system dialog active, do not evaluate
            val activeRootPkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Throwable) { null }
            if (activeRootPkg == "com.android.systemui" || activeRootPkg == "android") {
                if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                    overlayManager.dismissAllElementCovers()
                }
                return
            }

            if (eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
                eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED &&
                eventType != AccessibilityEvent.TYPE_VIEW_CLICKED &&
                eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED
            ) {
                return
            }

            if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                sourcePackage != lastMonitoredPackage &&
                lastMonitoredPackage.isNotEmpty()
            ) {
                overlayManager.dismissAllElementCovers()
            }

            if (eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
                overlayManager.syncElementCoversOnScroll()
            }

            val isSettingsPkg = SettingsTamperDetector.isSettingsOrInstallerPackage(sourcePackage)
            val isBrowserPkg = !isSettingsPkg && BlockOverlayManager.isBrowserPackage(sourcePackage)
            val isPrimaryVisualPkg = !isSettingsPkg && isMonitoredVisualPackage(sourcePackage)

            // Always-Private Browsers (Focus, Klar, DuckDuckGo, Tor): block at package level when Incognito Guard is on
            if (isBrowserPkg &&
                BlockOverlayManager.isAlwaysPrivateBrowser(sourcePackage) &&
                customFilterManager.isIncognitoGuardEnabled() &&
                now >= allowGraceUntilMs &&
                now - lastInterceptionTimeMs >= 1500L
            ) {
                Log.w(TAG, "Always-private browser blocked at package level: $sourcePackage")
                customFilterManager.recordInterception()
                executeInterception(
                    reason = "🕵️ Incognito / Always-Private Browser Blocked by CapyGuard Zen Shield",
                    sourcePackage = sourcePackage,
                    capturedEmbedding = null,
                    similarityScore = 0f
                )
                return
            }

            // Fast-Action Layer 0: If the user explicitly taps "New incognito tab" / "New private tab" in a browser menu
            if (isBrowserPkg && eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
                val clickedText = event.text?.joinToString(" ") ?: ""
                val clickedDesc = event.contentDescription?.toString() ?: ""
                val clickedSource = try { event.source } catch (_: Throwable) { null }
                val clickedViewId = clickedSource?.viewIdResourceName ?: ""
                val fullClickedText = "$clickedText ${clickedSource?.text ?: ""}".trim()
                val fullClickedDesc = "$clickedDesc ${clickedSource?.contentDescription ?: ""}".trim()
                val clickedInWebView = isNodeInsideWebView(clickedSource)

                if (customFilterManager.isIncognitoGuardEnabled() &&
                    now >= allowGraceUntilMs &&
                    now - lastInterceptionTimeMs >= 1500L &&
                    DecisionEngine.isIncognitoLaunchClick(
                        fullClickedText,
                        fullClickedDesc,
                        clickedViewId,
                        inWebView = clickedInWebView
                    )
                ) {
                    Log.w(TAG, "Incognito launch click intercepted in $sourcePackage ($fullClickedText / $clickedViewId)")
                    customFilterManager.recordInterception()
                    executeInterception(
                        reason = "🕵️ Incognito / Private Tab Blocked by CapyGuard Zen Shield",
                        sourcePackage = sourcePackage,
                        capturedEmbedding = null,
                        similarityScore = 0f,
                        isLaunchClick = true
                    )
                    return
                }
                // Schedule a settled follow-up check after any browser click (e.g., switching tabs in Tab Switcher)
                scheduleTrailingBrowserInspection(sourcePackage, 180L)
            }

            // In Android Settings, only inspect if Settings Self-Defense is actually armed
            if (isSettingsPkg) {
                if (now < partnerSettingsGraceUntilMs ||
                    !customFilterManager.isSettingsSelfDefenseEnabled() ||
                    !accountabilityManager.isLockdownArmed()
                ) {
                    return
                }
            }

            // Gate 1B (Structural Sentinel for Email Clients, In-App Browsers & Mobile Ads):
            // If the app is NOT a primary Browser/Social app (e.g., Gmail, Outlook, games, utility apps):
            // - Ignore noisy TYPE_WINDOW_CONTENT_CHANGED events completely (0% background drain).
            // - Only probe on discrete navigation (TYPE_WINDOW_STATE_CHANGED or TYPE_VIEW_SCROLLED) throttled to 1.2s
            //   to see if an embedded WebView (opened email body / in-app browser) or Ad-SDK container is mounted!
            if (!isSettingsPkg && !isPrimaryVisualPkg) {
                if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
                    return
                }
                if (eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED &&
                    now - lastTreeInspectTimeMs < MIN_STRUCTURAL_PROBE_INTERVAL_MS
                ) {
                    return
                }
            }

            // Track active user scroll, click, or window/tab switch to drive adaptive screenshot backoff
            val isScrollOrNavEvent = eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED ||
                eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
                eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
                sourcePackage != lastMonitoredPackage
            if (isScrollOrNavEvent) {
                lastScrollOrNavTimeMs = now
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

            // Gate 2A: Throttle AccessibilityNodeInfo IPC tree traversal on noisy content-changed events
            // (Use a short 80ms debounce right after a browser transition, AND schedule a trailing check so
            // the final settled Incognito NTP state is NEVER dropped!)
            val treeDebounceMs = if (now - lastWindowStateChangeMs < 1500L && isBrowserPkg) {
                80L
            } else {
                MIN_TREE_INSPECT_INTERVAL_MS
            }
            if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
                now - lastTreeInspectTimeMs < treeDebounceMs
            ) {
                if (isBrowserPkg) {
                    val remainingMs = (treeDebounceMs - (now - lastTreeInspectTimeMs)).coerceAtLeast(70L)
                    scheduleTrailingBrowserInspection(sourcePackage, remainingMs)
                }
                return
            }
            lastTreeInspectTimeMs = now

            val inspection = collectWindowInspection(sourcePackage, isPrimaryVisualPkg, event)

            // 0. No-ADB Settings Self-Defense Guard (Never takes screenshots in Settings!)
            if (isSettingsPkg) {
                cancelMediaPulses()
                if (inspection.settingsTamperReason != null) {
                    Log.w(TAG, "Settings Self-Defense triggered: ${inspection.settingsTamperReason}")
                    lastInterceptionTimeMs = now
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    serviceScope.launch(Dispatchers.IO) {
                        partnerWebhookManager.dispatchEvent(
                            com.sentinel.edge.policy.WebhookAlertEvent.SETTINGS_TAMPER_ATTEMPT
                        )
                    }
                    overlayManager.showSettingsTamperShield(
                        accountabilityManager = accountabilityManager,
                        tamperReason = inspection.settingsTamperReason,
                        onPartnerUnlocked = {
                            partnerSettingsGraceUntilMs = SystemClock.elapsedRealtime() + PARTNER_SETTINGS_UNLOCK_GRACE_MS
                        }
                    )
                }
                return
            }

            // If this is a non-primary app (e.g. Email client, utility app, game) and NO embedded WebView
            // (opened email body / in-app browser) or Ad-SDK view is on screen, exit immediately with 0 screenshots!
            if (!isPrimaryVisualPkg && !inspection.hasEmbeddedWebOrAd) {
                cancelMediaPulses()
                return
            }

            // Respect temporary grace period when user clicked "Not NSFW (Allow)"
            if (now < allowGraceUntilMs) {
                return
            }

            // Prevent rapid double-triggers within 1.5s of an interception while browser redirects
            if (now - lastInterceptionTimeMs < 1500L) {
                return
            }

            // 1. Incognito / Private Browsing Guard (ignores 3-dot overflow menu items like "New incognito tab")
            if (inspection.isIncognitoDetected && customFilterManager.isIncognitoGuardEnabled()) {
                Log.w(TAG, "Incognito / Private browsing detected in $sourcePackage")
                customFilterManager.recordInterception()
                executeInterception(
                    reason = "🕵️ Incognito / Private Tab Blocked by CapyGuard Zen Shield",
                    sourcePackage = sourcePackage,
                    capturedEmbedding = null,
                    similarityScore = 0f
                )
                return
            }

            // 2. Context-Aware Fast-Path Text, URL Bar & Media Alt-Text Inspection
            val fastPathResult = decisionEngine.evaluateFastPath(
                textPayload = inspection.extractedText,
                currentPackage = sourcePackage,
                urlBarText = inspection.urlBarText,
                mediaAltText = inspection.mediaAltText,
                hasEmbeddedWebOrAd = inspection.hasEmbeddedWebOrAd,
                isIncognitoContext = inspection.isIncognitoDetected
            )
            if (fastPathResult.isMatched) {
                Log.w(TAG, "Fast-path violation triggered: ${fastPathResult.reason}")
                customFilterManager.recordInterception()
                val fastPathReason = fastPathResult.reason ?: "Prohibited content detected"
                if (handleSocialFeedFastPathTargetedCover(fastPathReason, sourcePackage, inspection, now)) {
                    return
                }
                executeInterception(
                    reason = fastPathReason,
                    sourcePackage = sourcePackage,
                    capturedEmbedding = null,
                    similarityScore = 0f
                )
                return
            }

            // Schedule staggered video/reel linger pulses when navigating or scrolling in social feeds
            val isSocialContext = DecisionEngine.isSocialMediaContext(
                sourcePackage,
                inspection.urlBarText,
                inspection.hasEmbeddedWebOrAd
            )
            if (isScrollOrNavEvent) {
                if (isSocialContext) {
                    scheduleMediaPulses(sourcePackage)
                } else {
                    cancelMediaPulses()
                }
            }

            // 3. Gate 2B: Adaptive Visual Capture Backoff
            // - In embedded WebViews/Ads inside non-primary apps (emails/games), 1 verified SAFE frame pauses capture until next scroll/open.
            // - In primary Browser/Social apps, 2 verified SAFE frames pause NSFW visual capture when static,
            //   while lightweight FLAG_SECURE incognito probing remains decoupled.
            val safeFrameCeiling = if (isPrimaryVisualPkg) 2 else 1
            val isActivelyScrolling = (now - lastScrollOrNavTimeMs) <= ACTIVE_SCROLL_WINDOW_MS
            if (!isActivelyScrolling && consecutiveSafeFrames >= safeFrameCeiling) {
                if (isBrowserPkg &&
                    customFilterManager.isIncognitoGuardEnabled() &&
                    now - lastSecureProbeTimeMs >= MIN_SECURE_PROBE_INTERVAL_MS &&
                    isEvaluatingFrame.compareAndSet(false, true)
                ) {
                    lastSecureProbeTimeMs = now
                    dispatchScreenshotCapture(sourcePackage, inspection.extractedText, secureProbeOnly = true)
                }
                return
            }

            val requiredIntervalMs = if (isActivelyScrolling) MIN_ACTIVE_FRAME_INTERVAL_MS else MIN_PASSIVE_FRAME_INTERVAL_MS
            if (now - lastCaptureTimeMs < requiredIntervalMs) {
                return
            }

            if (isEvaluatingFrame.compareAndSet(false, true)) {
                lastCaptureTimeMs = now
                dispatchScreenshotCapture(
                    sourcePackage = sourcePackage,
                    extractedText = inspection.extractedText,
                    urlBarText = inspection.urlBarText,
                    hasEmbeddedWebOrAd = inspection.hasEmbeddedWebOrAd,
                    mediaCandidates = inspection.mediaCandidates
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Unhandled error in onAccessibilityEvent", t)
            isEvaluatingFrame.set(false)
        }
    }

    private fun scheduleTrailingBrowserInspection(sourcePackage: String, delayMs: Long) {
        pendingTrailingBrowserPkg = sourcePackage
        mainHandler.removeCallbacks(trailingBrowserInspectRunnable)
        mainHandler.postDelayed(trailingBrowserInspectRunnable, delayMs)
    }

    private fun scheduleMediaPulses(sourcePackage: String) {
        pendingMediaPulsePkg = sourcePackage
        mainHandler.removeCallbacks(mediaPulseRunnable1)
        mainHandler.removeCallbacks(mediaPulseRunnable2)
        mainHandler.postDelayed(mediaPulseRunnable1, MEDIA_PULSE_DELAY_1_MS)
        mainHandler.postDelayed(mediaPulseRunnable2, MEDIA_PULSE_DELAY_2_MS)
    }

    private fun cancelMediaPulses() {
        pendingMediaPulsePkg = null
        mainHandler.removeCallbacks(mediaPulseRunnable1)
        mainHandler.removeCallbacks(mediaPulseRunnable2)
    }

    /**
     * Evaluates a social media feed or video reel after playback settles, bypassing static
     * visual backoff sleep so video intros that transition into revealing frames are caught in < 2.8s.
     */
    private fun runMediaPulse(sourcePackage: String) {
        try {
            if (!::decisionEngine.isInitialized || !::overlayManager.isInitialized) return
            if (overlayManager.isFullscreenOverlayShowing()) return
            val now = SystemClock.elapsedRealtime()
            if (now < allowGraceUntilMs || now - lastInterceptionTimeMs < 1500L) return

            val activeRootPkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Throwable) { null }
            if (activeRootPkg.isNullOrEmpty() ||
                activeRootPkg == "com.android.systemui" ||
                activeRootPkg == "android" ||
                activeRootPkg != sourcePackage
            ) {
                cancelMediaPulses()
                return
            }

            lastTreeInspectTimeMs = now
            val inspection = collectWindowInspection(sourcePackage, isPrimaryVisualPkg = true, event = null)
            val fastPathResult = decisionEngine.evaluateFastPath(
                textPayload = inspection.extractedText,
                currentPackage = sourcePackage,
                urlBarText = inspection.urlBarText,
                mediaAltText = inspection.mediaAltText,
                hasEmbeddedWebOrAd = inspection.hasEmbeddedWebOrAd,
                isIncognitoContext = inspection.isIncognitoDetected
            )
            if (fastPathResult.isMatched) {
                Log.w(TAG, "Media pulse triggered fast-path: ${fastPathResult.reason}")
                customFilterManager.recordInterception()
                val fastPathReason = fastPathResult.reason ?: "Prohibited content detected"
                if (handleSocialFeedFastPathTargetedCover(fastPathReason, sourcePackage, inspection, now)) {
                    return
                }
                executeInterception(
                    reason = fastPathReason,
                    sourcePackage = sourcePackage,
                    capturedEmbedding = null,
                    similarityScore = 0f
                )
                return
            }

            if (isEvaluatingFrame.compareAndSet(false, true)) {
                lastCaptureTimeMs = now
                dispatchScreenshotCapture(
                    sourcePackage = sourcePackage,
                    extractedText = inspection.extractedText,
                    urlBarText = inspection.urlBarText,
                    hasEmbeddedWebOrAd = inspection.hasEmbeddedWebOrAd,
                    mediaCandidates = inspection.mediaCandidates
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Error in runMediaPulse", t)
            isEvaluatingFrame.set(false)
        }
    }

    /**
     * Runs after a short settle delay when browser events were throttled or after a tab/menu transition,
     * ensuring a newly inflated Incognito New Tab Page is inspected even if the browser becomes static.
     */
    private fun runSettledBrowserInspection(sourcePackage: String) {
        try {
            if (!::decisionEngine.isInitialized || !::overlayManager.isInitialized) return
            if (overlayManager.isFullscreenOverlayShowing()) return
            val now = SystemClock.elapsedRealtime()
            if (now < allowGraceUntilMs || now - lastInterceptionTimeMs < 1500L) return

            // Verify foreground window still belongs to sourcePackage (and is not SystemUI/android)
            val activeRootPkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Throwable) { null }
            if (activeRootPkg.isNullOrEmpty() ||
                activeRootPkg == "com.android.systemui" ||
                activeRootPkg == "android" ||
                activeRootPkg != sourcePackage
            ) {
                return
            }

            if (BlockOverlayManager.isAlwaysPrivateBrowser(sourcePackage) &&
                customFilterManager.isIncognitoGuardEnabled()
            ) {
                Log.w(TAG, "Settled inspection blocked always-private browser: $sourcePackage")
                customFilterManager.recordInterception()
                executeInterception(
                    reason = "🕵️ Incognito / Always-Private Browser Blocked by CapyGuard Zen Shield",
                    sourcePackage = sourcePackage,
                    capturedEmbedding = null,
                    similarityScore = 0f
                )
                return
            }

            lastTreeInspectTimeMs = now
            val inspection = collectWindowInspection(sourcePackage, isPrimaryVisualPkg = true, event = null)

            if (inspection.isIncognitoDetected && customFilterManager.isIncognitoGuardEnabled()) {
                Log.w(TAG, "Settled browser inspection detected Incognito in $sourcePackage")
                customFilterManager.recordInterception()
                executeInterception(
                    reason = "🕵️ Incognito / Private Tab Blocked by CapyGuard Zen Shield",
                    sourcePackage = sourcePackage,
                    capturedEmbedding = null,
                    similarityScore = 0f
                )
                return
            }

            val fastPathResult = decisionEngine.evaluateFastPath(
                textPayload = inspection.extractedText,
                currentPackage = sourcePackage,
                urlBarText = inspection.urlBarText,
                mediaAltText = inspection.mediaAltText,
                hasEmbeddedWebOrAd = inspection.hasEmbeddedWebOrAd,
                isIncognitoContext = inspection.isIncognitoDetected
            )
            if (fastPathResult.isMatched) {
                Log.w(TAG, "Settled browser inspection triggered fast-path: ${fastPathResult.reason}")
                customFilterManager.recordInterception()
                executeInterception(
                    reason = fastPathResult.reason ?: "Prohibited content detected",
                    sourcePackage = sourcePackage,
                    capturedEmbedding = null,
                    similarityScore = 0f
                )
                return
            }

            // Decoupled FLAG_SECURE incognito probe even if NSFW visual frames were marked safe
            if (customFilterManager.isIncognitoGuardEnabled() &&
                now - lastSecureProbeTimeMs >= MIN_SECURE_PROBE_INTERVAL_MS &&
                isEvaluatingFrame.compareAndSet(false, true)
            ) {
                lastSecureProbeTimeMs = now
                val canRunFullCapture = consecutiveSafeFrames < 2 &&
                    (now - lastCaptureTimeMs >= MIN_ACTIVE_FRAME_INTERVAL_MS)
                val useSecureProbeOnly = !canRunFullCapture
                if (!useSecureProbeOnly) {
                    lastCaptureTimeMs = now
                }
                dispatchScreenshotCapture(
                    sourcePackage = sourcePackage,
                    extractedText = inspection.extractedText,
                    secureProbeOnly = useSecureProbeOnly,
                    urlBarText = inspection.urlBarText,
                    hasEmbeddedWebOrAd = inspection.hasEmbeddedWebOrAd,
                    mediaCandidates = inspection.mediaCandidates
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Error in runSettledBrowserInspection", t)
            isEvaluatingFrame.set(false)
        }
    }

    private fun collectWindowInspection(
        sourcePackage: String,
        isPrimaryVisualPkg: Boolean,
        event: AccessibilityEvent?
    ): WindowInspectionResult {
        val roots = ArrayList<AccessibilityNodeInfo>(4)
        var activeRootPkg: String? = null
        try {
            val activeRoot = rootInActiveWindow
            if (activeRoot != null) {
                val activePkg = activeRoot.packageName?.toString() ?: ""
                if (activePkg != "com.android.systemui" && activePkg != "android") {
                    roots.add(activeRoot)
                    activeRootPkg = activePkg
                }
            }
        } catch (_: Throwable) {
        }
        try {
            val evtSource = event?.source
            if (evtSource != null && !roots.contains(evtSource)) {
                val evtPkg = evtSource.packageName?.toString() ?: ""
                val alreadyQueuedForSamePackage = activeRootPkg != null && evtPkg == activeRootPkg
                if (!alreadyQueuedForSamePackage &&
                    evtPkg != "com.android.systemui" &&
                    evtPkg != "android"
                ) {
                    roots.add(evtSource)
                }
            }
        } catch (_: Throwable) {
        }
        // In browsers, only check interactive application windows belonging strictly to the browser package
        if (BlockOverlayManager.isBrowserPackage(sourcePackage)) {
            try {
                for (win in windows) {
                    if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) {
                        continue
                    }
                    val winRoot = win.root ?: continue
                    val winPkg = winRoot.packageName?.toString() ?: ""
                    if (winPkg == sourcePackage && !roots.contains(winRoot)) {
                        roots.add(winRoot)
                    }
                }
            } catch (_: Throwable) {
            }
        }

        if (roots.isEmpty()) {
            return WindowInspectionResult("", "", "", false, false, null, emptyList())
        }
        return inspectWindowTree(roots, sourcePackage, isPrimaryVisualPkg, event)
    }

    private data class MediaNodeCandidate(
        val bounds: CoverBounds,
        val nodeRef: AccessibilityNodeInfo,
        val contentDesc: String = "",
        val viewId: String = ""
    )

    private data class WindowInspectionResult(
        val extractedText: String,
        val urlBarText: String,
        val mediaAltText: String,
        val isIncognitoDetected: Boolean,
        val hasEmbeddedWebOrAd: Boolean,
        val settingsTamperReason: String?,
        val mediaCandidates: List<MediaNodeCandidate> = emptyList()
    )

    private fun handleSocialFeedFastPathTargetedCover(
        reason: String,
        sourcePackage: String,
        inspection: WindowInspectionResult,
        now: Long
    ): Boolean {
        val isSocialFeedShieldHit = reason.contains("Social Feed Shield", ignoreCase = true)
        if (!isSocialFeedShieldHit || inspection.mediaCandidates.isEmpty()) {
            return false
        }
        val canUseTargeted = ElementCoverLayout.shouldUseTargetedElementCover(
            isTargetedCoverEnabled = customFilterManager.isTargetedElementCoverEnabled(),
            isFeedOrImageElementHit = true,
            isExplicitDomainOrSearchUrl = false,
            isIncognitoOrTamper = inspection.isIncognitoDetected || inspection.settingsTamperReason != null,
            isAlwaysPrivateBrowser = BlockOverlayManager.isAlwaysPrivateBrowser(sourcePackage)
        )
        if (!canUseTargeted) {
            return false
        }
        val metrics = resources.displayMetrics
        val minMediaPx = (BlockOverlayManager.MIN_ELEMENT_COVER_DP * metrics.density)
            .toInt()
            .coerceAtLeast(BlockOverlayManager.MIN_ELEMENT_COVER_DP)
        val regions = ElementCoverLayout.selectInspectionRegions(
            candidates = inspection.mediaCandidates.map { it to it.bounds },
            screenWidth = metrics.widthPixels,
            screenHeight = metrics.heightPixels,
            isBrowserOrWebView = false,
            minSizePx = minMediaPx
        )
        if (regions.isEmpty()) {
            return false
        }
        val activePkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Throwable) { null }
        if (activePkg != sourcePackage || overlayManager.isFullscreenOverlayShowing()) {
            return false
        }
        lastInterceptionTimeMs = now
        val requests = regions.map { region ->
            val b = region.bounds
            BlockOverlayManager.ElementCoverRequest(
                id = "${sourcePackage}_${region.id}",
                bounds = Rect(b.left, b.top, b.right, b.bottom),
                reason = reason,
                nodeRef = region.payload?.nodeRef
            )
        }
        overlayManager.showElementCovers(requests)
        return true
    }

    /**
     * Traverses the active AccessibilityNodeInfo trees in a single sub-millisecond pass, separating text
     * into semantic channels:
     * 1. [urlBarText]: Browser or Custom-Tab address bar / omnibox / search bar nodes ONLY
     * 2. [mediaAltText]: Image/video accessibility contentDescription (e.g. Instagram/FB AI alt-text)
     * 3. [extractedText]: General visible text
     * 4. [isIncognitoDetected]: Active incognito session state (immune to Chrome's 3-dot "New incognito tab" menu item
     *    and completely isolated from WebView/GeckoView DOM subtrees)
     * 5. [hasEmbeddedWebOrAd]: True if an embedded WebView (opened email body / in-app browser) or Ad-SDK container is present
     * 6. [settingsTamperReason]: Settings Self-Defense tamper attempts
     */
    private fun inspectWindowTree(
        roots: List<AccessibilityNodeInfo>,
        pkg: String,
        isPrimaryVisualPkg: Boolean,
        event: AccessibilityEvent? = null
    ): WindowInspectionResult {
        val bodyBuilder = StringBuilder()
        val urlBarBuilder = StringBuilder()
        val mediaAltBuilder = StringBuilder()

        // Prioritize native browser chrome nodes before WebView/GeckoView subtrees so the node budget is never starved
        val chromeQueue = ArrayDeque<Pair<AccessibilityNodeInfo, Boolean>>()
        val webViewQueue = ArrayDeque<Pair<AccessibilityNodeInfo, Boolean>>()
        for (r in roots) {
            val rootClass = r.className?.toString() ?: ""
            val rootId = r.viewIdResourceName ?: ""
            if (isWebViewContainerNode(rootClass, rootId) || isNodeInsideWebView(r)) {
                webViewQueue.add(r to true)
            } else {
                chromeQueue.add(r to false)
            }
        }

        val isBrowser = BlockOverlayManager.isBrowserPackage(pkg)
        val isSettings = SettingsTamperDetector.isSettingsOrInstallerPackage(pkg)

        var isIncognitoNodeFound = false
        var hasEmbeddedWebOrAd = false
        val settingsTracker = if (isSettings) SettingsTamperDetector.Tracker(pkg) else null
        val mediaCandidates = ArrayList<MediaNodeCandidate>(ElementCoverLayout.MAX_RAW_MEDIA_CANDIDATES)
        val minMediaPx = (BlockOverlayManager.MIN_ELEMENT_COVER_DP * resources.displayMetrics.density)
            .toInt()
            .coerceAtLeast(BlockOverlayManager.MIN_ELEMENT_COVER_DP)

        // Check top-level AccessibilityEvent text/contentDescription as well (e.g. window transition announcements)
        if (event != null && event.eventType != AccessibilityEvent.TYPE_VIEW_CLICKED) {
            val evtText = event.text?.joinToString(" ") ?: ""
            val evtDesc = event.contentDescription?.toString() ?: ""
            if (evtText.isNotBlank()) bodyBuilder.append(evtText).append(" ")
            if (evtDesc.isNotBlank()) bodyBuilder.append(evtDesc).append(" ")
            val evtInWebView = try { isNodeInsideWebView(event.source) } catch (_: Throwable) { false }
            if (isBrowser && DecisionEngine.isActiveIncognitoNode(evtText, evtDesc, "", inWebView = evtInWebView)) {
                isIncognitoNodeFound = true
            }
        }

        var inspectedNodes = 0
        val maxNodesToInspect = when {
            isSettings -> 120
            !isPrimaryVisualPkg -> 45
            isBrowser -> 500
            else -> 85
        }

        while ((chromeQueue.isNotEmpty() || webViewQueue.isNotEmpty()) && inspectedNodes < maxNodesToInspect) {
            val (node, parentInWebView) = if (chromeQueue.isNotEmpty()) {
                chromeQueue.removeFirst()
            } else {
                webViewQueue.removeFirst()
            }
            inspectedNodes++

            val nodeText = node.text?.toString() ?: ""
            val nodeDesc = node.contentDescription?.toString() ?: ""
            val viewId = node.viewIdResourceName ?: ""
            val className = node.className?.toString() ?: ""
            val isNodeSelected = node.isSelected || node.isChecked
            val nodeInWebView = parentInWebView || isWebViewContainerNode(className, viewId)

            if (!isBrowser && !hasEmbeddedWebOrAd && DecisionEngine.isEmbeddedWebViewOrAdNode(className, viewId, nodeDesc)) {
                hasEmbeddedWebOrAd = true
            }

            // Detect URL bars in both standalone browsers AND in-app Custom Tabs / WebView toolbars
            val isUrlOrSearchNode = (isBrowser || hasEmbeddedWebOrAd) && (
                    viewId.contains("url", ignoreCase = true) ||
                            viewId.contains("location_bar", ignoreCase = true) ||
                            viewId.contains("omnibox", ignoreCase = true) ||
                            viewId.contains("address_bar", ignoreCase = true) ||
                            viewId.contains("mozac_browser_toolbar", ignoreCase = true) ||
                            viewId.contains("custom_tab", ignoreCase = true) ||
                            viewId.contains("search_box", ignoreCase = true)
                    )

            val isImageOrMediaNode = className.contains("Image", ignoreCase = true) ||
                    className.contains("VideoView", ignoreCase = true) ||
                    className.contains("PlayerView", ignoreCase = true) ||
                    className.contains("TextureView", ignoreCase = true) ||
                    className.contains("SurfaceView", ignoreCase = true) ||
                    viewId.contains("image", ignoreCase = true) ||
                    viewId.contains("photo", ignoreCase = true) ||
                    viewId.contains("media", ignoreCase = true) ||
                    viewId.contains("thumbnail", ignoreCase = true)

            if (isUrlOrSearchNode && nodeText.isNotBlank()) {
                urlBarBuilder.append(nodeText).append(" ")
            }

            if (isImageOrMediaNode && nodeDesc.isNotBlank()) {
                mediaAltBuilder.append(nodeDesc).append(" ")
            }

            if (isImageOrMediaNode &&
                (isPrimaryVisualPkg || hasEmbeddedWebOrAd) &&
                mediaCandidates.size < ElementCoverLayout.MAX_RAW_MEDIA_CANDIDATES
            ) {
                val visible = try { node.isVisibleToUser } catch (_: Throwable) { true }
                if (visible) {
                    val rect = Rect()
                    try {
                        node.getBoundsInScreen(rect)
                        if (!rect.isEmpty && rect.width() >= minMediaPx && rect.height() >= minMediaPx) {
                            mediaCandidates.add(
                                MediaNodeCandidate(
                                    bounds = CoverBounds(rect.left, rect.top, rect.right, rect.bottom),
                                    nodeRef = node,
                                    contentDesc = nodeDesc,
                                    viewId = viewId
                                )
                            )
                        }
                    } catch (_: Throwable) {
                    }
                }
            }

            if (nodeText.isNotBlank()) bodyBuilder.append(nodeText).append(" ")
            if (nodeDesc.isNotBlank()) bodyBuilder.append(nodeDesc).append(" ")

            // Detect Active Incognito / Private Browsing ONLY in native browser chrome (never inside WebView DOM)
            if (isBrowser && !isIncognitoNodeFound) {
                if (DecisionEngine.isActiveIncognitoNode(
                        nodeText = nodeText,
                        nodeDesc = nodeDesc,
                        viewId = viewId,
                        isSelected = isNodeSelected,
                        inWebView = nodeInWebView
                    )
                ) {
                    isIncognitoNodeFound = true
                }
            }

            // Detect Tamper Attempts on CapyGuard inside Android Settings / Package Installer
            settingsTracker?.inspectNode(nodeText, nodeDesc, viewId)

            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                if (nodeInWebView) {
                    webViewQueue.add(child to true)
                } else {
                    val childClass = child.className?.toString() ?: ""
                    val childId = child.viewIdResourceName ?: ""
                    if (isWebViewContainerNode(childClass, childId)) {
                        webViewQueue.add(child to true)
                    } else {
                        chromeQueue.add(child to false)
                    }
                }
            }
        }

        val fullBodyText = bodyBuilder.toString()

        // Extra safeguard: If the browser's 3-dot overflow menu is currently open (Bookmarks, History, New tab, etc.),
        // never trigger Incognito Guard on the menu list.
        val isIncognito = isIncognitoNodeFound && !DecisionEngine.isBrowserOverflowMenu(fullBodyText)

        val tamperReason = settingsTracker?.buildTamperReason()

        return WindowInspectionResult(
            extractedText = fullBodyText,
            urlBarText = urlBarBuilder.toString(),
            mediaAltText = mediaAltBuilder.toString(),
            isIncognitoDetected = isIncognito,
            hasEmbeddedWebOrAd = hasEmbeddedWebOrAd,
            settingsTamperReason = tamperReason,
            mediaCandidates = mediaCandidates
        )
    }

    /**
     * Asynchronously captures the screen buffer via Android 11+ takeScreenshot API.
     * Downscales the GPU HardwareBuffer directly to 224x224 before copying to CPU memory,
     * eliminating ~18MB per-frame full-resolution RAM copies.
     * When [secureProbeOnly] is true, a successful capture is immediately released without running TFLite,
     * so OS FLAG_SECURE probing stays decoupled from NSFW visual throttling.
     */
    private data class CropEvaluationTarget(
        val region: InspectionRegion<MediaNodeCandidate>,
        val bitmap: Bitmap
    )

    private data class BlockedRegionHit(
        val region: InspectionRegion<MediaNodeCandidate>,
        val decision: DecisionResult
    )

    private fun dispatchScreenshotCapture(
        sourcePackage: String,
        extractedText: String,
        secureProbeOnly: Boolean = false,
        urlBarText: String = "",
        hasEmbeddedWebOrAd: Boolean = false,
        mediaCandidates: List<MediaNodeCandidate> = emptyList()
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                screenshotExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshotResult: ScreenshotResult) {
                        val hardwareBuffer = screenshotResult.hardwareBuffer
                        val colorSpace = screenshotResult.colorSpace
                        var hwBitmap: Bitmap? = null
                        var scaledHw: Bitmap? = null
                        var softwareBitmap: Bitmap? = null

                        try {
                            if (secureProbeOnly) {
                                isEvaluatingFrame.set(false)
                                return
                            }
                            hwBitmap = Bitmap.wrapHardwareBuffer(hardwareBuffer, colorSpace)
                            if (hwBitmap != null) {
                                val isBrowserOrWebView = BlockOverlayManager.isBrowserPackage(sourcePackage) || hasEmbeddedWebOrAd
                                val isSocialContext = DecisionEngine.isSocialMediaContext(sourcePackage, urlBarText, hasEmbeddedWebOrAd)
                                val useMultiRegion = customFilterManager.isTargetedElementCoverEnabled() &&
                                    (isBrowserOrWebView || isSocialContext || mediaCandidates.isNotEmpty())

                                if (useMultiRegion && hwBitmap.width > 0 && hwBitmap.height > 0) {
                                    val minMediaPx = (BlockOverlayManager.MIN_ELEMENT_COVER_DP * resources.displayMetrics.density)
                                        .toInt()
                                        .coerceAtLeast(BlockOverlayManager.MIN_ELEMENT_COVER_DP)
                                    val regions = ElementCoverLayout.selectInspectionRegions(
                                        candidates = mediaCandidates.map { it to it.bounds },
                                        screenWidth = hwBitmap.width,
                                        screenHeight = hwBitmap.height,
                                        isBrowserOrWebView = isBrowserOrWebView,
                                        minSizePx = minMediaPx
                                    )
                                    if (regions.isNotEmpty()) {
                                        val scaledWidth = minOf(hwBitmap.width, 540).coerceAtLeast(1)
                                        val scaleFactor = scaledWidth.toFloat() / hwBitmap.width.toFloat()
                                        val scaledHeight = (hwBitmap.height * scaleFactor).toInt().coerceAtLeast(1)

                                        scaledHw = Bitmap.createScaledBitmap(hwBitmap, scaledWidth, scaledHeight, true)
                                        softwareBitmap = scaledHw.copy(Bitmap.Config.ARGB_8888, false)
                                        if (softwareBitmap != null) {
                                            val targets = ArrayList<CropEvaluationTarget>(regions.size)
                                            var handedOffToProcessor = false
                                            try {
                                                for (region in regions) {
                                                    val b = region.bounds
                                                    val cropX = (b.left * scaleFactor).toInt().coerceIn(0, (softwareBitmap.width - 1).coerceAtLeast(0))
                                                    val cropY = (b.top * scaleFactor).toInt().coerceIn(0, (softwareBitmap.height - 1).coerceAtLeast(0))
                                                    val maxW = (softwareBitmap.width - cropX).coerceAtLeast(0)
                                                    val maxH = (softwareBitmap.height - cropY).coerceAtLeast(0)
                                                    val cropW = (b.width * scaleFactor).toInt().coerceIn(0, maxW)
                                                    val cropH = (b.height * scaleFactor).toInt().coerceIn(0, maxH)
                                                    if (cropW >= 16 && cropH >= 16) {
                                                        val rawCrop = Bitmap.createBitmap(softwareBitmap, cropX, cropY, cropW, cropH)
                                                        // Immutable softwareBitmap returns itself when crop covers full bounds; copy so finally never recycles target.bitmap
                                                        val cropBitmap = if (rawCrop === softwareBitmap) {
                                                            softwareBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                                        } else {
                                                            rawCrop
                                                        }
                                                        if (cropBitmap != null) {
                                                            targets.add(CropEvaluationTarget(region = region, bitmap = cropBitmap))
                                                        }
                                                    }
                                                }
                                                if (targets.isNotEmpty()) {
                                                    processScreenRegions(
                                                        targets = targets,
                                                        sourcePackage = sourcePackage,
                                                        extractedText = extractedText,
                                                        urlBarText = urlBarText,
                                                        hasEmbeddedWebOrAd = hasEmbeddedWebOrAd,
                                                        isFeedOrImageElementContext = isSocialContext || isBrowserOrWebView || isMonitoredVisualPackage(sourcePackage)
                                                    )
                                                    handedOffToProcessor = true
                                                    return
                                                }
                                            } finally {
                                                if (!handedOffToProcessor) {
                                                    for (target in targets) {
                                                        target.bitmap.recycle()
                                                    }
                                                }
                                            }
                                        }
                                        // Recycle multi-region scaled bitmaps before falling through to single-region fallback
                                        softwareBitmap?.recycle()
                                        softwareBitmap = null
                                        if (scaledHw != null && scaledHw !== hwBitmap) {
                                            scaledHw.recycle()
                                        }
                                        scaledHw = null
                                    }
                                }

                                val isBrowserOrSocial = isBrowserOrWebView || isSocialContext
                                val shouldCropChrome = isBrowserOrSocial && hwBitmap.height > hwBitmap.width

                                val targetWidth = TFLiteEmbeddingEngine.INPUT_WIDTH
                                val targetHeight = if (shouldCropChrome) {
                                    // Preserve feed viewport aspect ratio by scaling so the middle 75% is 224px tall
                                    (TFLiteEmbeddingEngine.INPUT_HEIGHT / 0.75f).toInt()
                                } else {
                                    TFLiteEmbeddingEngine.INPUT_HEIGHT
                                }

                                scaledHw = Bitmap.createScaledBitmap(hwBitmap, targetWidth, targetHeight, true)
                                softwareBitmap = scaledHw.copy(Bitmap.Config.ARGB_8888, false)

                                val finalBitmap = if (shouldCropChrome && softwareBitmap != null &&
                                    softwareBitmap.height >= TFLiteEmbeddingEngine.INPUT_HEIGHT
                                ) {
                                    val cropTop = (softwareBitmap.height * 0.15f).toInt()
                                        .coerceIn(0, softwareBitmap.height - TFLiteEmbeddingEngine.INPUT_HEIGHT)
                                    val cropped = Bitmap.createBitmap(
                                        softwareBitmap,
                                        0,
                                        cropTop,
                                        TFLiteEmbeddingEngine.INPUT_WIDTH,
                                        TFLiteEmbeddingEngine.INPUT_HEIGHT
                                    )
                                    if (cropped !== softwareBitmap) {
                                        softwareBitmap.recycle()
                                        softwareBitmap = null
                                    }
                                    cropped
                                } else {
                                    val result = softwareBitmap
                                    softwareBitmap = null
                                    result
                                }

                                if (finalBitmap != null) {
                                    processScreenBuffer(
                                        bitmap = finalBitmap,
                                        sourcePackage = sourcePackage,
                                        extractedText = extractedText,
                                        urlBarText = urlBarText,
                                        hasEmbeddedWebOrAd = hasEmbeddedWebOrAd
                                    )
                                } else {
                                    isEvaluatingFrame.set(false)
                                }
                            } else {
                                isEvaluatingFrame.set(false)
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error processing screenshot hardware buffer", e)
                            isEvaluatingFrame.set(false)
                        } finally {
                            softwareBitmap?.recycle()
                            if (scaledHw != null && scaledHw !== hwBitmap) {
                                scaledHw.recycle()
                            }
                            hwBitmap?.recycle()
                            hardwareBuffer.close()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.w(TAG, "takeScreenshot failed with error code: $errorCode")
                        isEvaluatingFrame.set(false)

                        // OS-Level FLAG_SECURE Incognito Detection:
                        // Android browsers (Chrome, Brave, Firefox, Edge, Samsung Internet) set FLAG_SECURE
                        // on Incognito / Private windows, causing takeScreenshot to fail with ERROR_TAKE_SCREENSHOT_SECURE_WINDOW (2).
                        val currentRootPkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Throwable) { null }
                        if (errorCode == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW &&
                            currentRootPkg == sourcePackage &&
                            BlockOverlayManager.isBrowserPackage(sourcePackage) &&
                            customFilterManager.isIncognitoGuardEnabled() &&
                            !DecisionEngine.isBrowserPasswordOrPaymentScreen(extractedText) &&
                            !DecisionEngine.isBrowserOverflowMenu(extractedText)
                        ) {
                            val now = SystemClock.elapsedRealtime()
                            if (now >= allowGraceUntilMs &&
                                now - lastInterceptionTimeMs >= 1500L &&
                                !overlayManager.isFullscreenOverlayShowing()
                            ) {
                                Log.w(TAG, "OS FLAG_SECURE window detected in browser $sourcePackage -> Blocking Incognito/Private tab")
                                customFilterManager.recordInterception()
                                executeInterception(
                                    reason = "🕵️ Incognito / Private Tab Blocked by CapyGuard Zen Shield",
                                    sourcePackage = sourcePackage,
                                    capturedEmbedding = null,
                                    similarityScore = 0f
                                )
                            }
                        }
                    }
                }
            )
        } else {
            isEvaluatingFrame.set(false)
        }
    }

    private fun processScreenRegions(
        targets: List<CropEvaluationTarget>,
        sourcePackage: String,
        extractedText: String,
        urlBarText: String,
        hasEmbeddedWebOrAd: Boolean,
        isFeedOrImageElementContext: Boolean
    ) {
        serviceScope.launch {
            try {
                val blockedHits = ArrayList<BlockedRegionHit>()
                for (target in targets) {
                    val decision = decisionEngine.evaluateScreenFrame(
                        screenBitmap = target.bitmap,
                        sourcePackage = sourcePackage,
                        contextText = extractedText,
                        skipFastPath = true,
                        urlBarText = urlBarText,
                        hasEmbeddedWebOrAd = hasEmbeddedWebOrAd
                    )
                    if (decision.shouldBlock) {
                        blockedHits.add(BlockedRegionHit(region = target.region, decision = decision))
                    }
                }

                if (blockedHits.isEmpty()) {
                    consecutiveSafeFrames++
                    return@launch
                }

                consecutiveSafeFrames = 0
                val useTargetedCover = ElementCoverLayout.shouldUseTargetedElementCover(
                    isTargetedCoverEnabled = customFilterManager.isTargetedElementCoverEnabled(),
                    isFeedOrImageElementHit = isFeedOrImageElementContext,
                    isExplicitDomainOrSearchUrl = false,
                    isIncognitoOrTamper = false,
                    isAlwaysPrivateBrowser = BlockOverlayManager.isAlwaysPrivateBrowser(sourcePackage)
                )

                if (useTargetedCover) {
                    val activePkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Throwable) { null }
                    if (activePkg != sourcePackage || overlayManager.isFullscreenOverlayShowing()) {
                        return@launch
                    }
                    val requests = blockedHits.map { hit ->
                        val b = hit.region.bounds
                        BlockOverlayManager.ElementCoverRequest(
                            id = "${sourcePackage}_${hit.region.id}",
                            bounds = Rect(b.left, b.top, b.right, b.bottom),
                            reason = hit.decision.reason,
                            nodeRef = hit.region.payload?.nodeRef
                        )
                    }
                    overlayManager.showElementCovers(requests)
                } else {
                    val primaryHit = blockedHits.first()
                    executeInterception(
                        reason = primaryHit.decision.reason,
                        sourcePackage = sourcePackage,
                        capturedEmbedding = primaryHit.decision.capturedEmbedding,
                        similarityScore = primaryHit.decision.similarityScore
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error evaluating multi-region screen crops", e)
            } finally {
                for (target in targets) {
                    target.bitmap.recycle()
                }
                isEvaluatingFrame.set(false)
            }
        }
    }

    private fun processScreenBuffer(
        bitmap: Bitmap,
        sourcePackage: String,
        extractedText: String,
        urlBarText: String = "",
        hasEmbeddedWebOrAd: Boolean = false
    ) {
        serviceScope.launch {
            try {
                // skipFastPath = true because onAccessibilityEvent already evaluated FastPath before capturing
                val decision = decisionEngine.evaluateScreenFrame(
                    screenBitmap = bitmap,
                    sourcePackage = sourcePackage,
                    contextText = extractedText,
                    skipFastPath = true,
                    urlBarText = urlBarText,
                    hasEmbeddedWebOrAd = hasEmbeddedWebOrAd
                )
                if (decision.shouldBlock) {
                    consecutiveSafeFrames = 0
                    executeInterception(
                        reason = decision.reason,
                        sourcePackage = sourcePackage,
                        capturedEmbedding = decision.capturedEmbedding,
                        similarityScore = decision.similarityScore
                    )
                } else {
                    consecutiveSafeFrames++
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error evaluating screen frame", e)
            } finally {
                bitmap.recycle()
                isEvaluatingFrame.set(false)
            }
        }
    }

    /**
     * Immediate Zen Shield Interception (single remediation orchestrator):
     * 1. Always-private browsers (Focus, Klar, DuckDuckGo, Tor): exits via GLOBAL_ACTION_HOME (never redirectBrowserTabToSafePage).
     * 2. Explicit Incognito launch click (3-dot menu): sends a single GLOBAL_ACTION_BACK to dismiss the menu/tab.
     * 3. Active incognito or offending page in multi-mode browsers: redirects tab via redirectBrowserTabToSafePage.
     * 4. Non-browser / social feed apps: scrolls past post and sends GLOBAL_ACTION_BACK.
     * 5. Displays the fullscreen Capybara Zen Shield overlay.
     */
    private fun executeInterception(
        reason: String,
        sourcePackage: String,
        capturedEmbedding: FloatArray?,
        similarityScore: Float,
        isLaunchClick: Boolean = false
    ) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            mainHandler.post {
                executeInterception(
                    reason = reason,
                    sourcePackage = sourcePackage,
                    capturedEmbedding = capturedEmbedding,
                    similarityScore = similarityScore,
                    isLaunchClick = isLaunchClick
                )
            }
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (overlayManager.isFullscreenOverlayShowing() || now - lastInterceptionTimeMs < 1500L) {
            return
        }

        Log.w(TAG, "EXECUTING CAPYGUARD ZEN SHIELD on $sourcePackage. Reason: $reason")
        lastInterceptionTimeMs = now
        pendingTrailingBrowserPkg = null
        mainHandler.removeCallbacks(trailingBrowserInspectRunnable)
        cancelMediaPulses()

        if (BlockOverlayManager.isAlwaysPrivateBrowser(sourcePackage)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        } else if (BlockOverlayManager.isBrowserPackage(sourcePackage)) {
            if (isLaunchClick) {
                performGlobalAction(GLOBAL_ACTION_BACK)
            } else {
                overlayManager.redirectBrowserTabToSafePage(sourcePackage)
            }
        } else {
            if (sourcePackage in DecisionEngine.SOCIAL_APP_PACKAGES) {
                scrollSocialFeedPastPost()
            }
            performGlobalAction(GLOBAL_ACTION_BACK)
        }

        overlayManager.showBlockOverlay(
            reason = reason,
            sourcePackage = sourcePackage,
            capturedEmbedding = capturedEmbedding,
            similarityScore = similarityScore,
            onAllowTemporarily = {
                allowGraceUntilMs = SystemClock.elapsedRealtime() + ALLOW_GRACE_PERIOD_MS
            }
        )
    }

    /**
     * Scrolls the active social media feed container forward so that when the user returns to
     * Instagram / Facebook / TikTok, the triggering bikini/revealing post has already been scrolled past.
     */
    private fun scrollSocialFeedPastPost() {
        try {
            val root = rootInActiveWindow ?: return
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var visited = 0
            while (queue.isNotEmpty() && visited < 60) {
                val node = queue.removeFirst()
                visited++
                if (node.isScrollable) {
                    node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    break
                }
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.add(it) }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to auto-scroll social feed container", e)
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "CapyGuard Zen Shield interrupted.")
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        if (isPackageReceiverRegistered) {
            try {
                unregisterReceiver(packageChangeReceiver)
            } catch (_: Throwable) {
            }
            isPackageReceiverRegistered = false
        }
        serviceScope.cancel()
        screenshotExecutor.shutdown()
        if (::tfliteEngine.isInitialized) {
            tfliteEngine.close()
        }
        if (::overlayManager.isInitialized) {
            overlayManager.dismissAllElementCovers()
            overlayManager.dismissOverlay()
        }
    }
}
