package com.sentinel.edge.interceptor

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.sentinel.edge.decision.CustomFilterManager
import com.sentinel.edge.decision.DecisionEngine
import com.sentinel.edge.decision.DecisionTrigger
import com.sentinel.edge.decision.ScriptureGateManager
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.ml.ClassificationResult
import com.sentinel.edge.ml.TFLiteEmbeddingEngine
import com.sentinel.edge.policy.AccountabilityPasscodeManager
import com.sentinel.edge.policy.PartnerWebhookManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * SentinelAccessibilityService (CapyGuard Zen Shield)
 *
 * Core OS interceptor service running with Accessibility privileges.
 * Coordinates [InspectionThrottleController], [ScreenshotCapturePipeline], and
 * [InterceptionRemediator] to enforce fast-path semantic, visual, incognito,
 * and Settings Self-Defense protection.
 */
class SentinelAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "CapyGuardA11y"

        @Volatile
        private var instance: SentinelAccessibilityService? = null

        @Volatile
        var isRunning: Boolean = false
            internal set

        fun getInstance(): SentinelAccessibilityService? = instance

        internal fun setRunningForTesting(running: Boolean) {
            isRunning = running
        }

        internal fun setInstanceForTesting(service: SentinelAccessibilityService?) {
            instance = service
        }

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

        fun isTransientOrSystemOverlayPackage(pkg: String): Boolean =
            ScripturePassWatchdogController.isTransientOrSystemOverlayPackage(pkg)
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val throttle = InspectionThrottleController(
        mainHandler = mainHandler,
        onTrailingBrowserInspect = ::runSettledBrowserInspection,
        onMediaPulse = ::runMediaPulse,
        onDynamicConfirmationPulse = ::runDynamicConfirmationPulse
    )

    private lateinit var tfliteEngine: TFLiteEmbeddingEngine
    private lateinit var vectorStore: VectorStoreRepository
    private lateinit var customFilterManager: CustomFilterManager
    private lateinit var scriptureGateManager: ScriptureGateManager
    private lateinit var accountabilityManager: AccountabilityPasscodeManager
    private lateinit var partnerWebhookManager: PartnerWebhookManager
    private lateinit var decisionEngine: DecisionEngine
    private lateinit var overlayManager: BlockOverlayManager
    private lateinit var mediaPlaybackController: MediaPlaybackController
    private lateinit var screenshotPipeline: ScreenshotCapturePipeline
    private lateinit var remediator: InterceptionRemediator
    private val pipDismissTracker = PipDismissTracker()

    private var isPackageReceiverRegistered = false
    private var isScreenReceiverRegistered = false
    private var isUnlockReceiverRegistered = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action
            if (action == Intent.ACTION_USER_UNLOCKED || action == Intent.ACTION_BOOT_COMPLETED) {
                Log.i(TAG, "Device unlock broadcast received ($action); initializing pipeline.")
                tryInitializePipeline()
            }
        }
    }

    private fun registerUnlockReceiver() {
        if (isUnlockReceiverRegistered) return
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_USER_UNLOCKED)
                addAction(Intent.ACTION_BOOT_COMPLETED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(unlockReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(unlockReceiver, filter)
            }
            isUnlockReceiverRegistered = true
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to register unlock receiver", t)
        }
    }

    private fun unregisterUnlockReceiver() {
        if (!isUnlockReceiverRegistered) return
        try {
            unregisterReceiver(unlockReceiver)
        } catch (_: Throwable) {
        }
        isUnlockReceiverRegistered = false
    }

    private val watchdogController = ScripturePassWatchdogController(
        mainHandler = mainHandler,
        scriptureGateManagerProvider = { if (::scriptureGateManager.isInitialized) scriptureGateManager else null },
        isServiceReady = ::isPipelineReady,
        getActiveRootPackage = ::currentActiveRootPackage,
        onAppPassExpired = { pkg ->
            mediaPlaybackController.pauseActiveMedia(holdAudioFocus = false)
            throttle.cancelMediaPulses()
            throttle.markInterception(throttle.now())
            overlayManager.showScriptureGateOverlay(
                sourcePackage = pkg,
                passDurationMinutes = scriptureGateManager.getPassDurationMinutes(),
                minReadSeconds = scriptureGateManager.getMinReadSeconds(),
                onBeforeTransition = { throttle.markInterception(throttle.now()) }
            )
        },
        onWebsitePassExpired = { website, browserPkg ->
            mediaPlaybackController.pauseActiveMedia(holdAudioFocus = false)
            throttle.cancelMediaPulses()
            throttle.markInterception(throttle.now())
            overlayManager.showScriptureGateOverlay(
                sourcePackage = browserPkg,
                passDurationMinutes = scriptureGateManager.getPassDurationMinutes(),
                minReadSeconds = scriptureGateManager.getMinReadSeconds(),
                onBeforeTransition = { throttle.markInterception(throttle.now()) },
                targetWebsite = website
            )
        }
    )

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            serviceScope.launch(Dispatchers.IO) {
                val discovered = BlockOverlayManager.refreshInstalledBrowsers(applicationContext)
                Log.i(TAG, "Updated installed browser registry (${discovered.size} browsers).")
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                watchdogController.onScreenOff(System.currentTimeMillis())
            }
        }
    }

    private val captureCallbacks = object : ScreenshotCapturePipeline.Callbacks {
        override fun onSafeFrame() = throttle.recordSafeFrame()

        override fun onUnsafeFrame() = throttle.resetSafeFrames()

        override fun onTargetedCoversReady(
            sourcePackage: String,
            requests: List<BlockOverlayManager.ElementCoverRequest>
        ) {
            if (currentActiveRootPackage() == sourcePackage && !overlayManager.isFullscreenOverlayShowing()) {
                overlayManager.showElementCovers(requests)
            }
        }

        override fun onBlockTriggered(
            reason: String,
            sourcePackage: String,
            embedding: FloatArray?,
            similarity: Float,
            urlOrDomain: String?,
            matchedSnippet: String?,
            classificationResult: ClassificationResult?,
            decisionTrigger: DecisionTrigger?,
            isDynamicSurface: Boolean
        ) {
            if (!throttle.evaluateDynamicVisualBlockConfirmation(sourcePackage, isDynamicSurface)) {
                Log.i(TAG, "Armed 2-frame visual confirmation on dynamic surface ($sourcePackage): $reason")
                return
            }
            customFilterManager.recordInterception()
            remediator.executeInterception(
                reason = reason,
                sourcePackage = sourcePackage,
                capturedEmbedding = embedding,
                similarityScore = similarity,
                urlOrDomain = urlOrDomain,
                matchedSnippet = matchedSnippet,
                classificationResult = classificationResult,
                decisionTrigger = decisionTrigger
            )
        }

        override fun onSecureWindowDetected(sourcePackage: String, extractedText: String) {
            remediator.handleSecureWindowDetected(sourcePackage, extractedText, currentActiveRootPackage())
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "CapyGuard Zen Shield connected to Android accessibility manager.")
        tryInitializePipeline()
    }

    @Synchronized
    fun tryInitializePipeline(): Boolean {
        if (isPipelineReady()) {
            isRunning = true
            return true
        }

        val userManager = try {
            getSystemService(UserManager::class.java)
        } catch (_: Throwable) {
            null
        }

        if (userManager != null && !userManager.isUserUnlocked) {
            Log.w(TAG, "Device is locked in Direct Boot mode; deferring initialization until user unlock.")
            registerUnlockReceiver()
            return false
        }

        return try {
            if (!::tfliteEngine.isInitialized) {
                tfliteEngine = TFLiteEmbeddingEngine(applicationContext)
            }
            if (!::vectorStore.isInitialized) {
                vectorStore = VectorStoreRepository.create(applicationContext)
            }
            if (!::customFilterManager.isInitialized) {
                customFilterManager = CustomFilterManager(applicationContext)
            }
            if (!::scriptureGateManager.isInitialized) {
                scriptureGateManager = ScriptureGateManager.getInstance(applicationContext)
            }
            if (!::accountabilityManager.isInitialized) {
                accountabilityManager = AccountabilityPasscodeManager(applicationContext)
            }
            if (!::partnerWebhookManager.isInitialized) {
                partnerWebhookManager = PartnerWebhookManager(applicationContext)
            }
            if (!::decisionEngine.isInitialized) {
                decisionEngine = DecisionEngine(tfliteEngine, vectorStore, customFilterManager)
            }
            if (!::mediaPlaybackController.isInitialized) {
                mediaPlaybackController = MediaPlaybackController(applicationContext)
            }
            if (!::overlayManager.isInitialized) {
                overlayManager = BlockOverlayManager(this, vectorStore, mediaPlaybackController)
            }
            if (!::screenshotPipeline.isInitialized) {
                screenshotPipeline = ScreenshotCapturePipeline(
                    service = this,
                    decisionEngine = decisionEngine,
                    customFilterManager = customFilterManager,
                    serviceScope = serviceScope,
                    callbacks = captureCallbacks
                )
            }
            if (!::remediator.isInitialized) {
                remediator = InterceptionRemediator(
                    service = this,
                    overlayManager = overlayManager,
                    customFilterManager = customFilterManager,
                    accountabilityManager = accountabilityManager,
                    partnerWebhookManager = partnerWebhookManager,
                    throttle = throttle,
                    mediaPlaybackController = mediaPlaybackController,
                    serviceScope = serviceScope,
                    mainHandler = mainHandler
                )
            }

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
            registerScreenReceiver()
            unregisterUnlockReceiver()
            isRunning = true
            Log.i(TAG, "SentinelAccessibilityService pipeline successfully initialized.")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Error during pipeline initialization", t)
            registerUnlockReceiver()
            false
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

    private fun registerScreenReceiver() {
        if (isScreenReceiverRegistered) return
        try {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenReceiver, filter)
            }
            isScreenReceiverRegistered = true
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to register screen receiver", t)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!isPipelineReady()) {
            if (!tryInitializePipeline()) return
        }

        try {
            if (overlayManager.isFullscreenOverlayShowing()) return

            val now = throttle.now()
            val eventType = event.eventType
            val sourcePackage = resolveSourcePackage(event)

            if (isSupportedEventType(eventType) && handlePipWindowState(sourcePackage, now)) return

            watchdogController.trackForegroundPackageChange(sourcePackage, System.currentTimeMillis())

            if (handleIgnoredOrSystemPackage(sourcePackage, eventType)) return
            if (!isSupportedEventType(eventType)) return
            if (tryHandleScriptureGate(sourcePackage, eventType, now)) return

            syncElementCoversForEvent(eventType)

            val isSettingsPkg = SettingsTamperDetector.isSettingsOrInstallerPackage(sourcePackage)
            val isBrowserPkg = !isSettingsPkg && BlockOverlayManager.isBrowserPackage(sourcePackage)
            val isPrimaryVisualPkg = !isSettingsPkg && isMonitoredVisualPackage(sourcePackage)

            if (eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED && !isBrowserPkg) return

            if (isBrowserPkg && remediator.handleBrowserPreChecks(sourcePackage, event, eventType, now)) return

            if (shouldSkipPackageInspection(isSettingsPkg, isPrimaryVisualPkg, eventType, now)) return

            processWindowInspection(
                event = event,
                eventType = eventType,
                sourcePackage = sourcePackage,
                isSettingsPkg = isSettingsPkg,
                isBrowserPkg = isBrowserPkg,
                isPrimaryVisualPkg = isPrimaryVisualPkg,
                now = now
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Unhandled error in onAccessibilityEvent", t)
            screenshotPipeline.releaseFrameSlot()
        }
    }

    private fun processWindowInspection(
        event: AccessibilityEvent,
        eventType: Int,
        sourcePackage: String,
        isSettingsPkg: Boolean,
        isBrowserPkg: Boolean,
        isPrimaryVisualPkg: Boolean,
        now: Long
    ) {
        val isScrollOrNavEvent = throttle.recordScrollOrNav(eventType, sourcePackage, isBrowserPkg, now)
        throttle.recordPassiveContentChange(eventType, isBrowserPkg || isPrimaryVisualPkg, now)
        if (throttle.shouldDebounceTreeInspection(eventType, isBrowserPkg, sourcePackage, now)) return

        val rawInspection = collectWindowInspection(sourcePackage, isPrimaryVisualPkg, event)
        val inspection = resolveEffectiveInspection(sourcePackage, isBrowserPkg, rawInspection, now)
        if (isBrowserPkg) {
            watchdogController.handleBrowserNavigation(inspection.urlBarText)
            if (tryHandleScriptureGateWebsite(sourcePackage, inspection.urlBarText, now)) return
        }
        if (isSettingsPkg) {
            remediator.handleSettingsSelfDefense(inspection, now)
            return
        }

        if (!isPrimaryVisualPkg && !inspection.hasEmbeddedWebOrAd) {
            throttle.cancelMediaPulses()
            return
        }

        if (throttle.isInAllowGrace(now) || throttle.isInInterceptionCooldown(now)) return
        if (remediator.evaluateInspectionBlocking(decisionEngine, sourcePackage, inspection, now)) return

        updateMediaPulseSchedule(isScrollOrNavEvent, sourcePackage, inspection)
        dispatchVisualEvaluation(sourcePackage, isBrowserPkg, isPrimaryVisualPkg, inspection, now)
    }

    private fun handlePipWindowState(sourcePackage: String, now: Long): Boolean {
        if (sourcePackage.isBlank() || sourcePackage == packageName) return false
        val serviceWindows = try {
            windows
        } catch (_: Throwable) {
            null
        }
        return when (PipWindowDetector.classifyFromServiceWindows(sourcePackage, serviceWindows)) {
            PackageWindowMode.PIP_ONLY -> {
                pipDismissTracker.recordPipSeen(sourcePackage, now)
                if (::scriptureGateManager.isInitialized &&
                    scriptureGateManager.shouldGatePackage(sourcePackage, System.currentTimeMillis())
                ) {
                    mediaPlaybackController.pauseActiveMedia(holdAudioFocus = false)
                }
                true
            }
            PackageWindowMode.NOT_VISIBLE -> {
                pipDismissTracker.isRecentPipDismissal(
                    sourcePackage = sourcePackage,
                    activeRootPackage = currentActiveRootPackage(),
                    now = now
                )
            }
            PackageWindowMode.FULLSCREEN_OR_NORMAL -> {
                pipDismissTracker.clearPackage(sourcePackage)
                false
            }
            PackageWindowMode.UNKNOWN -> false
        }
    }

    private fun tryHandleScriptureGate(sourcePackage: String, eventType: Int, now: Long): Boolean {
        if (!::scriptureGateManager.isInitialized || throttle.isInInterceptionCooldown(now)) return false
        val isForegroundMatch = eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            currentActiveRootPackage() == sourcePackage
        if (!isForegroundMatch || !scriptureGateManager.shouldGatePackage(sourcePackage, System.currentTimeMillis())) {
            if (isForegroundMatch && scriptureGateManager.isScriptureGateEnabled() && scriptureGateManager.isPackageGated(sourcePackage)) {
                watchdogController.updateScriptureWatchdogForPackage(sourcePackage, System.currentTimeMillis())
            }
            return false
        }
        watchdogController.cancelScripturePassExpiryWatchdog()
        throttle.cancelMediaPulses()
        throttle.markInterception(now)
        overlayManager.showScriptureGateOverlay(
            sourcePackage = sourcePackage,
            passDurationMinutes = scriptureGateManager.getPassDurationMinutes(),
            minReadSeconds = scriptureGateManager.getMinReadSeconds(),
            onBeforeTransition = { throttle.markInterception(throttle.now()) }
        )
        return true
    }

    private fun tryHandleScriptureGateWebsite(
        sourcePackage: String,
        urlBarText: String,
        now: Long
    ): Boolean {
        if (urlBarText.isBlank() || !::scriptureGateManager.isInitialized || !scriptureGateManager.isScriptureGateEnabled()) {
            return false
        }
        if (throttle.isInInterceptionCooldown(now)) return false
        val matched = scriptureGateManager.findMatchingGatedWebsite(urlBarText) ?: return false
        val nowMs = System.currentTimeMillis()
        if (!scriptureGateManager.shouldGateWebsite(matched, nowMs)) {
            val remainingMs = scriptureGateManager.getRemainingWebsiteUnlockMs(matched, nowMs)
            if (remainingMs > 0L) {
                watchdogController.scheduleWebsitePassExpiryWatchdog(matched, sourcePackage, remainingMs)
            }
            return false
        }
        watchdogController.cancelWebsitePassExpiryWatchdog()
        throttle.cancelMediaPulses()
        throttle.markInterception(now)
        overlayManager.showScriptureGateOverlay(
            sourcePackage = sourcePackage,
            passDurationMinutes = scriptureGateManager.getPassDurationMinutes(),
            minReadSeconds = scriptureGateManager.getMinReadSeconds(),
            onBeforeTransition = { throttle.markInterception(throttle.now()) },
            targetWebsite = matched
        )
        return true
    }

    private fun shouldSkipPackageInspection(
        isSettingsPkg: Boolean,
        isPrimaryVisualPkg: Boolean,
        eventType: Int,
        now: Long,
    ): Boolean {
        if (isSettingsPkg) {
            return throttle.isInPartnerSettingsGrace(now) ||
                !customFilterManager.isSettingsSelfDefenseEnabled() ||
                !accountabilityManager.isLockdownArmed()
        }
        return !isPrimaryVisualPkg && throttle.shouldSkipStructuralProbe(eventType, now)
    }

    private fun syncElementCoversForEvent(eventType: Int) {
        if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            overlayManager.dismissAllElementCovers()
        }
        if (eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            overlayManager.syncElementCoversOnScroll()
        }
    }

    private fun handleIgnoredOrSystemPackage(sourcePackage: String, eventType: Int): Boolean {
        if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            (sourcePackage == "com.android.systemui" || sourcePackage == "android" || sourcePackage.contains("launcher"))
        ) {
            overlayManager.dismissAllElementCovers()
        }
        
        val isIgnored = sourcePackage.isEmpty() ||
            sourcePackage == packageName ||
            sourcePackage.contains("inputmethod") ||
            sourcePackage.contains("keyboard") ||
            sourcePackage.contains("launcher")
        if (isIgnored) {
            return true
        }

        val activeRootPkg = currentActiveRootPackage()
        if (activeRootPkg != null && eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && 
            (activeRootPkg == "com.android.systemui" || activeRootPkg == "android")) {
            overlayManager.dismissAllElementCovers()
        }
        
        return false
    }

    private fun updateMediaPulseSchedule(
        isScrollOrNavEvent: Boolean,
        sourcePackage: String,
        inspection: WindowInspectionResult
    ) {
        if (!isScrollOrNavEvent) return
        val isSocialContext = DecisionEngine.isSocialMediaContext(
            sourcePackage,
            inspection.urlBarText,
            inspection.hasEmbeddedWebOrAd
        )
        if (isSocialContext) {
            throttle.scheduleMediaPulses(sourcePackage)
        } else {
            throttle.cancelMediaPulses()
        }
    }

    private fun dispatchVisualEvaluation(
        sourcePackage: String,
        isBrowserPkg: Boolean,
        isPrimaryVisualPkg: Boolean,
        inspection: WindowInspectionResult,
        now: Long
    ) {
        if (throttle.isSafeFrameBackedOff(isPrimaryVisualPkg, now)) {
            if (isBrowserPkg &&
                customFilterManager.isIncognitoGuardEnabled() &&
                throttle.canRunSecureProbe(now) &&
                screenshotPipeline.tryAcquireFrameSlot()
            ) {
                throttle.markSecureProbe(now)
                screenshotPipeline.dispatchScreenshotCapture(
                    sourcePackage = sourcePackage,
                    extractedText = inspection.extractedText,
                    secureProbeOnly = true
                )
            }
            return
        }

        if (!throttle.canCaptureFrame(isPrimaryVisualPkg, now)) return
        if (screenshotPipeline.tryAcquireFrameSlot()) {
            throttle.markFrameCaptured(now)
            screenshotPipeline.dispatchScreenshotCapture(
                sourcePackage = sourcePackage,
                extractedText = inspection.extractedText,
                urlBarText = inspection.urlBarText,
                hasEmbeddedWebOrAd = inspection.hasEmbeddedWebOrAd,
                mediaCandidates = inspection.mediaCandidates
            )
        }
    }

    private fun runMediaPulse(sourcePackage: String) =
        executeScheduledVisualPulse(sourcePackage, cancelPulsesOnMismatch = true, useDHashCache = true)

    private fun runDynamicConfirmationPulse(sourcePackage: String) =
        executeScheduledVisualPulse(sourcePackage, cancelPulsesOnMismatch = false, useDHashCache = false)

    private fun executeScheduledVisualPulse(
        sourcePackage: String,
        cancelPulsesOnMismatch: Boolean,
        useDHashCache: Boolean
    ) {
        try {
            val now = checkScheduledInspectionPreconditions(sourcePackage, cancelPulsesOnMismatch = cancelPulsesOnMismatch)
                ?: return
            throttle.markTreeInspected(now)
            val isPrimaryVisualPkg = isMonitoredVisualPackage(sourcePackage)
            val rawInspection = collectWindowInspection(sourcePackage, isPrimaryVisualPkg = isPrimaryVisualPkg, event = null)
            val inspection = resolveEffectiveInspection(
                sourcePackage = sourcePackage,
                isBrowserPkg = BlockOverlayManager.isBrowserPackage(sourcePackage),
                inspection = rawInspection,
                now = now
            )
            if (remediator.evaluateInspectionBlocking(decisionEngine, sourcePackage, inspection, now, checkIncognito = false)) {
                return
            }
            if (screenshotPipeline.tryAcquireFrameSlot()) {
                throttle.markFrameCaptured(now)
                screenshotPipeline.dispatchScreenshotCapture(
                    sourcePackage = sourcePackage,
                    extractedText = inspection.extractedText,
                    urlBarText = inspection.urlBarText,
                    hasEmbeddedWebOrAd = inspection.hasEmbeddedWebOrAd,
                    mediaCandidates = inspection.mediaCandidates,
                    useDHashCache = useDHashCache
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Error in scheduled visual pulse", t)
            screenshotPipeline.releaseFrameSlot()
        }
    }

    private fun runSettledBrowserInspection(sourcePackage: String) {
        try {
            val now = checkScheduledInspectionPreconditions(sourcePackage, cancelPulsesOnMismatch = false) ?: return
            if (remediator.handleAlwaysPrivateSettled(sourcePackage)) return

            throttle.markTreeInspected(now)
            val rawInspection = collectWindowInspection(sourcePackage, isPrimaryVisualPkg = true, event = null)
            val inspection = resolveEffectiveInspection(
                sourcePackage = sourcePackage,
                isBrowserPkg = BlockOverlayManager.isBrowserPackage(sourcePackage),
                inspection = rawInspection,
                now = now
            )
            if (tryHandleScriptureGateWebsite(sourcePackage, inspection.urlBarText, now)) return
            if (remediator.evaluateInspectionBlocking(decisionEngine, sourcePackage, inspection, now)) return

            if (customFilterManager.isIncognitoGuardEnabled() &&
                throttle.canRunSecureProbe(now) &&
                screenshotPipeline.tryAcquireFrameSlot()
            ) {
                throttle.markSecureProbe(now)
                val useSecureProbeOnly = !throttle.canRunSettledFullCapture(now)
                if (!useSecureProbeOnly) throttle.markFrameCaptured(now)
                screenshotPipeline.dispatchScreenshotCapture(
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
            screenshotPipeline.releaseFrameSlot()
        }
    }

    private fun resolveEffectiveInspection(
        sourcePackage: String,
        isBrowserPkg: Boolean,
        inspection: WindowInspectionResult,
        now: Long
    ): WindowInspectionResult {
        val effectiveUrl = throttle.resolveBrowserUrl(
            sourcePackage = sourcePackage,
            extractedUrl = inspection.urlBarText,
            isBrowserPkg = isBrowserPkg,
            now = now
        )
        return if (effectiveUrl == inspection.urlBarText) {
            inspection
        } else {
            inspection.copy(urlBarText = effectiveUrl)
        }
    }

    private fun checkScheduledInspectionPreconditions(
        sourcePackage: String,
        cancelPulsesOnMismatch: Boolean
    ): Long? {
        if (!isPipelineReady() || overlayManager.isFullscreenOverlayShowing()) return null
        val now = throttle.now()
        if (throttle.isInAllowGrace(now) || throttle.isInInterceptionCooldown(now)) return null

        val activeRootPkg = currentActiveRootPackage()
        if (activeRootPkg.isNullOrEmpty() || activeRootPkg != sourcePackage) {
            if (cancelPulsesOnMismatch) throttle.cancelMediaPulses()
            return null
        }
        return now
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
                roots.add(activeRoot)
                activeRootPkg = activePkg
            }
        } catch (_: Throwable) {
        }
        try {
            val evtSource = event?.source
            if (evtSource != null && !roots.contains(evtSource)) {
                val evtPkg = evtSource.packageName?.toString() ?: ""
                val alreadyQueued = activeRootPkg != null && evtPkg == activeRootPkg
                if (!alreadyQueued) {
                    roots.add(evtSource)
                }
            }
        } catch (_: Throwable) {
        }
        if (BlockOverlayManager.isBrowserPackage(sourcePackage)) {
            try {
                for (win in windows) {
                    if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                    val winRoot = win.root ?: continue
                    if (winRoot.packageName?.toString() == sourcePackage && !roots.contains(winRoot)) {
                        roots.add(winRoot)
                    }
                }
            } catch (_: Throwable) {
            }
        }

        if (roots.isEmpty()) {
            return WindowInspectionResult("", "", "", false, false, null, emptyList())
        }
        return AccessibilityTreeInspector.inspectWindowTree(
            roots,
            sourcePackage,
            isPrimaryVisualPkg,
            event,
            resources.displayMetrics.density
        )
    }

    private fun isPipelineReady(): Boolean =
        ::decisionEngine.isInitialized &&
            ::overlayManager.isInitialized &&
            ::screenshotPipeline.isInitialized &&
            ::remediator.isInitialized

    private fun resolveSourcePackage(event: AccessibilityEvent): String {
        val rawPackage = event.packageName?.toString()
            ?: try {
                event.source?.packageName?.toString()
            } catch (_: Throwable) {
                null
            }
            ?: currentActiveRootPackage()
        return rawPackage ?: throttle.currentMonitoredPackage()
    }

    private fun currentActiveRootPackage(): String? = try {
        rootInActiveWindow?.packageName?.toString()
    } catch (_: Throwable) {
        null
    }

    private fun isSupportedEventType(eventType: Int): Boolean =
        eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
            eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED ||
            eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
            eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED

    override fun onInterrupt() {
        watchdogController.onDestroy()
        Log.w(TAG, "CapyGuard Zen Shield interrupted.")
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) {
            instance = null
        }
        isRunning = false
        unregisterUnlockReceiver()
        watchdogController.onDestroy()
        throttle.cancelAll()
        mainHandler.removeCallbacksAndMessages(null)
        if (isPackageReceiverRegistered) {
            try {
                unregisterReceiver(packageChangeReceiver)
            } catch (_: Throwable) {
            }
            isPackageReceiverRegistered = false
        }
        if (isScreenReceiverRegistered) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (_: Throwable) {
            }
            isScreenReceiverRegistered = false
        }
        serviceScope.cancel()
        if (::screenshotPipeline.isInitialized) screenshotPipeline.shutdown()
        if (::tfliteEngine.isInitialized) tfliteEngine.close()
        if (::overlayManager.isInitialized) overlayManager.destroy()
    }
}
