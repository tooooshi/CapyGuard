package com.sentinel.edge.interceptor

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import com.sentinel.edge.decision.DecisionTrigger
import com.sentinel.edge.decision.LastBlockedItem
import com.sentinel.edge.decision.LastInspectionContext
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.ml.ClassificationResult
import com.sentinel.edge.policy.AccountabilityPasscodeManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * BlockOverlayManager
 *
 * Thin facade that injects the CapyGuard Zen Shield fullscreen overlay and Settings Self-Defense
 * shield using WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, delegating browser package
 * tracking, view building, and per-element covers to focused collaborators.
 */
class BlockOverlayManager(
    private val service: AccessibilityService,
    private val vectorStore: VectorStoreRepository,
    private val mediaPlaybackController: MediaPlaybackController = MediaPlaybackController(service)
) {

    data class ElementCoverRequest(
        val id: String,
        val bounds: Rect,
        val reason: String,
        val nodeRef: AccessibilityNodeInfo? = null
    )

    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var overlayView: View? = null
    private var isOverlayShowing = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val overlayScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val elementCoverController = ElementCoverOverlayController(
        service = service,
        windowManager = windowManager,
        mainHandler = mainHandler,
        isFullscreenOverlayShowing = { isOverlayShowing }
    )

    companion object {
        private const val TAG = "CapyGuardOverlay"

        const val SAFE_REDIRECT_URL = BrowserPackageRegistry.SAFE_REDIRECT_URL
        const val MAX_ELEMENT_COVERS = ElementCoverLayout.MAX_ELEMENT_COVERS
        const val MIN_ELEMENT_COVER_DP = ElementCoverLayout.MIN_ELEMENT_COVER_DP
        const val ZEN_COVER_PILL_MIN_HEIGHT_DP = ElementCoverLayout.ZEN_COVER_PILL_MIN_HEIGHT_DP

        val BROWSER_PACKAGES: Set<String>
            get() = BrowserPackageRegistry.BROWSER_PACKAGES

        val ALWAYS_PRIVATE_BROWSERS: Set<String>
            get() = BrowserPackageRegistry.ALWAYS_PRIVATE_BROWSERS

        /**
         * Deterministic rule violations (explicit adult domains, incognito tabs, custom block rules,
         * and Reddit NSFW guards) must NOT offer a "Not NSFW (Allow)" bypass. Probabilistic ML visual
         * triggers allow the 15s escape hatch so benign false positives can be recovered and calibrated.
         */
        fun isHighConfidenceBlock(reason: String): Boolean {
            return reason.contains("Explicit Domain", ignoreCase = true) ||
                reason.contains("Explicit Search/URL", ignoreCase = true) ||
                reason.contains("Explicit Content", ignoreCase = true) ||
                reason.contains("Social NSFW Subpath", ignoreCase = true) ||
                reason.contains("Reddit NSFW Guard", ignoreCase = true) ||
                reason.contains("Custom Block Rule", ignoreCase = true) ||
                reason.contains("Custom Blocked Website", ignoreCase = true) ||
                reason.contains("Incognito", ignoreCase = true)
        }

        fun isAlwaysPrivateBrowser(pkg: String): Boolean =
            BrowserPackageRegistry.isAlwaysPrivateBrowser(pkg)

        fun isBrowserPackage(pkg: String): Boolean =
            BrowserPackageRegistry.isBrowserPackage(pkg)

        fun refreshInstalledBrowsers(context: Context): Set<String> =
            BrowserPackageRegistry.refreshInstalledBrowsers(context)
    }

    fun isFullscreenOverlayShowing(): Boolean = isOverlayShowing

    fun isShowing(): Boolean = isFullscreenOverlayShowing()

    fun hasActiveElementCovers(): Boolean = elementCoverController.hasActiveElementCovers()

    fun showBlockOverlay(
        reason: String,
        sourcePackage: String,
        capturedEmbedding: FloatArray? = null,
        similarityScore: Float = 0f,
        urlOrDomain: String? = null,
        matchedSnippet: String? = null,
        classificationResult: ClassificationResult? = null,
        decisionTrigger: DecisionTrigger? = null,
        onAllowTemporarily: (() -> Unit)? = null
    ) {
        val resolvedAppLabel = resolveAppLabel(service, sourcePackage)
        val resolvedTrigger = decisionTrigger ?: when {
            similarityScore > 0f -> DecisionTrigger.VECTOR_MEMORY_MATCH
            classificationResult != null -> DecisionTrigger.TFLITE_HARD_BLOCK
            capturedEmbedding != null -> DecisionTrigger.VECTOR_MEMORY_MATCH
            else -> DecisionTrigger.FAST_PATH_TEXT
        }
        val existing = LastInspectionContext.get()
        if (existing == null || existing.reason != reason || existing.sourcePackage != sourcePackage) {
            LastInspectionContext.set(
                LastBlockedItem(
                    timestamp = System.currentTimeMillis(),
                    trigger = resolvedTrigger,
                    reason = reason,
                    sourcePackage = sourcePackage,
                    classification = classificationResult,
                    embedding = capturedEmbedding,
                    matchedVectorId = null,
                    similarityScore = similarityScore,
                    urlOrDomain = urlOrDomain,
                    matchedSnippet = matchedSnippet,
                    appLabel = resolvedAppLabel
                )
            )
        } else if (
            existing.appLabel == null ||
            (classificationResult != null && existing.classification == null) ||
            (urlOrDomain != null && existing.urlOrDomain == null) ||
            (matchedSnippet != null && existing.matchedSnippet == null)
        ) {
            LastInspectionContext.set(
                existing.copy(
                    trigger = decisionTrigger ?: existing.trigger,
                    classification = existing.classification ?: classificationResult,
                    appLabel = existing.appLabel ?: resolvedAppLabel,
                    urlOrDomain = existing.urlOrDomain ?: urlOrDomain,
                    matchedSnippet = existing.matchedSnippet ?: matchedSnippet
                )
            )
        }

        mainHandler.post {
            elementCoverController.dismissAllElementCoversImmediate()
            if (isOverlayShowing) return@post
            mediaPlaybackController.pauseActiveMedia(holdAudioFocus = true)

            val isBrowser = isBrowserPackage(sourcePackage)
            val actions = buildZenOverlayActions(
                sourcePackage = sourcePackage,
                isBrowser = isBrowser,
                capturedEmbedding = capturedEmbedding,
                onAllowTemporarily = onAllowTemporarily
            )
            val view = ZenBlockOverlayViewFactory.createZenOverlayView(
                context = service,
                reason = reason,
                sourcePackage = sourcePackage,
                similarityScore = similarityScore,
                isBrowser = isBrowser,
                allowFalsePositiveFeedback = !isHighConfidenceBlock(reason),
                actions = actions
            )
            overlayView = view

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_FULLSCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
            }

            try {
                windowManager.addView(view, params)
                isOverlayShowing = true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to display Zen block overlay", e)
            }
        }
    }

    /**
     * Displays the No-ADB Settings Self-Defense Shield when the user navigates to CapyGuard's
     * App Info (Uninstall / Force Stop) or Accessibility toggle page in Android Settings while
     * Accountability Partner Lock is armed.
     */
    fun showSettingsTamperShield(
        accountabilityManager: AccountabilityPasscodeManager,
        tamperReason: String,
        onPartnerUnlocked: () -> Unit
    ) {
        mainHandler.post {
            elementCoverController.dismissAllElementCoversImmediate()
            if (isOverlayShowing) return@post
            mediaPlaybackController.pauseActiveMedia(holdAudioFocus = true)

            val view = SettingsTamperOverlayViewFactory.createSettingsTamperView(
                context = service,
                partnerName = accountabilityManager.getPartnerName(),
                tamperReason = tamperReason,
                onStayStrong = {
                    dismissOverlay()
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                },
                onVerifyPin = { pin ->
                    val verification = accountabilityManager.verifyPasscode(pin)
                    if (verification.isValid) {
                        accountabilityManager.disarmLockdown(pin)
                        onPartnerUnlocked()
                        dismissOverlay()
                        null
                    } else {
                        verification.errorMessage ?: "Incorrect partner PIN."
                    }
                }
            )
            overlayView = view

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_FULLSCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }

            try {
                windowManager.addView(view, params)
                isOverlayShowing = true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to display Settings tamper shield", e)
            }
        }
    }

    /**
     * Displays the fullscreen Scripture-Gated App Blocker overlay when a user opens a gated
     * distraction app before earning a time-boxed pass via offline Bible reading.
     */
    fun showScriptureGateOverlay(
        sourcePackage: String,
        passDurationMinutes: Int,
        minReadSeconds: Int,
        onBeforeTransition: () -> Unit,
        targetWebsite: String? = null
    ) {
        mainHandler.post {
            elementCoverController.dismissAllElementCoversImmediate()
            if (isOverlayShowing) return@post
            mediaPlaybackController.pauseActiveMedia(holdAudioFocus = true)

            val appLabel = targetWebsite ?: resolveAppLabel(service, sourcePackage)

            val view = ScriptureGateOverlayViewFactory.createScriptureGateView(
                context = service,
                appLabel = appLabel,
                passDurationMinutes = passDurationMinutes,
                minReadSeconds = minReadSeconds,
                onReadScripture = {
                    mediaPlaybackController.pauseActiveMedia(holdAudioFocus = false)
                    onBeforeTransition()
                    dismissOverlay()
                    val intent = Intent("com.capyguard.app.ACTION_SCRIPTURE_GATE").apply {
                        setPackage(service.packageName)
                        putExtra("extra_gated_package", sourcePackage)
                        if (targetWebsite != null) {
                            putExtra("extra_gated_website", targetWebsite)
                        }
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                    try {
                        service.startActivity(intent)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to launch Scripture Gate reader activity", e)
                    }
                },
                onReturnHome = {
                    mediaPlaybackController.pauseActiveMedia(holdAudioFocus = false)
                    onBeforeTransition()
                    dismissOverlay()
                    val isBrowser = targetWebsite != null || isBrowserPackage(sourcePackage)
                    if (isBrowser) {
                        redirectBrowserTabToSafePage(sourcePackage)
                    }
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                }
            )
            overlayView = view

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_FULLSCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
            }

            try {
                windowManager.addView(view, params)
                isOverlayShowing = true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to display Scripture Gate overlay", e)
            }
        }
    }

    fun dismissOverlay() {
        mainHandler.post {
            if (isOverlayShowing && overlayView != null) {
                try {
                    windowManager.removeView(overlayView)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to dismiss overlay view", e)
                } finally {
                    overlayView = null
                    isOverlayShowing = false
                    mediaPlaybackController.releaseAudioFocus()
                }
            } else {
                mediaPlaybackController.releaseAudioFocus()
            }
        }
    }

    fun showElementCovers(covers: List<ElementCoverRequest>) =
        elementCoverController.showElementCovers(covers)

    fun syncElementCoversOnScroll() =
        elementCoverController.syncElementCoversOnScroll()

    fun dismissAllElementCovers() =
        elementCoverController.dismissAllElementCovers()

    fun redirectBrowserTabToSafePage(sourcePackage: String) =
        BrowserPackageRegistry.redirectBrowserTabToSafePage(service, sourcePackage)

    fun destroy() {
        overlayScope.cancel()
        dismissAllElementCovers()
        dismissOverlay()
        mediaPlaybackController.releaseAudioFocus()
    }

    private fun buildZenOverlayActions(
        sourcePackage: String,
        isBrowser: Boolean,
        capturedEmbedding: FloatArray?,
        onAllowTemporarily: (() -> Unit)?
    ): ZenBlockOverlayViewFactory.ZenOverlayActions {
        return ZenBlockOverlayViewFactory.ZenOverlayActions(
            onCleanSafeTab = {
                dismissOverlay()
                redirectBrowserTabToSafePage(sourcePackage)
            },
            onAllowTemporarily = {
                onAllowTemporarily?.invoke()
                if (capturedEmbedding != null && capturedEmbedding.isNotEmpty()) {
                    overlayScope.launch {
                        withContext(Dispatchers.IO) {
                            vectorStore.learnFalsePositiveSafe(
                                vector = capturedEmbedding,
                                sourcePackage = sourcePackage
                            )
                        }
                        dismissOverlay()
                    }
                } else {
                    dismissOverlay()
                }
            },
            onConfirmNsfw = { showFeedback ->
                if (capturedEmbedding != null && capturedEmbedding.isNotEmpty()) {
                    overlayScope.launch {
                        withContext(Dispatchers.IO) {
                            vectorStore.ingestConfirmedNsfw(
                                vector = capturedEmbedding,
                                label = VectorStoreRepository.LABEL_USER_CONFIRMED_NSFW,
                                sourcePackage = sourcePackage
                            )
                        }
                        showFeedback("✓ Pattern reinforced in local Vector Memory.")
                    }
                } else {
                    showFeedback("✓ Fast-path rule active. Redirecting...")
                    dismissOverlay()
                    redirectBrowserTabToSafePage(sourcePackage)
                }
            },
            onOpenCapyGuard = {
                dismissOverlay()
                val intent = Intent("com.capyguard.app.ACTION_FEEDBACK").apply {
                    setPackage(service.packageName)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                service.startActivity(intent)
            },
            onReturnHome = {
                dismissOverlay()
                if (isBrowser) {
                    redirectBrowserTabToSafePage(sourcePackage)
                }
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            }
        )
    }

    private fun resolveAppLabel(context: Context, sourcePackage: String): String {
        return try {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(sourcePackage, 0)
            pm.getApplicationLabel(appInfo).toString().ifBlank { sourcePackage }
        } catch (_: Exception) {
            sourcePackage
        }
    }
}
