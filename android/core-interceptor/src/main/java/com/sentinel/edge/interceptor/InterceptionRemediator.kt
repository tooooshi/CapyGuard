package com.sentinel.edge.interceptor

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.sentinel.edge.decision.CustomFilterManager
import com.sentinel.edge.decision.DecisionEngine
import com.sentinel.edge.decision.DecisionTrigger
import com.sentinel.edge.ml.ClassificationResult
import com.sentinel.edge.policy.AccountabilityPasscodeManager
import com.sentinel.edge.policy.PartnerWebhookManager
import com.sentinel.edge.policy.WebhookAlertEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Single remediation orchestrator for CapyGuard interceptions:
 * handles main-thread marshalling, double-trigger cooldowns, always-private browser exit,
 * incognito launch click interception, settings self-defense, browser safe-tab redirection,
 * social-feed auto-scroll, targeted element covers, and overlay display.
 */
internal class InterceptionRemediator(
    private val service: AccessibilityService,
    private val overlayManager: BlockOverlayManager,
    private val customFilterManager: CustomFilterManager,
    private val accountabilityManager: AccountabilityPasscodeManager,
    private val partnerWebhookManager: PartnerWebhookManager,
    private val throttle: InspectionThrottleController,
    private val mediaPlaybackController: MediaPlaybackController,
    private val serviceScope: CoroutineScope,
    private val mainHandler: Handler
) {

    private companion object {
        const val TAG = "CapyGuardRemediate"
        const val REASON_ALWAYS_PRIVATE = "🕵️ Incognito / Always-Private Browser Blocked by CapyGuard Zen Shield"
        const val REASON_INCOGNITO_TAB = "🕵️ Incognito / Private Tab Blocked by CapyGuard Zen Shield"
        const val MEDIA_PAUSE_SETTLE_DELAY_MS = 150L
    }

    fun handleBrowserPreChecks(
        sourcePackage: String,
        event: AccessibilityEvent,
        eventType: Int,
        now: Long
    ): Boolean {
        if (BlockOverlayManager.isAlwaysPrivateBrowser(sourcePackage) &&
            customFilterManager.isIncognitoGuardEnabled() &&
            !throttle.isInAllowGrace(now) &&
            !throttle.isInInterceptionCooldown(now)
        ) {
            Log.w(TAG, "Always-private browser blocked at package level: $sourcePackage")
            customFilterManager.recordInterception()
            executeInterception(REASON_ALWAYS_PRIVATE, sourcePackage, null, 0f)
            return true
        }

        if (eventType != AccessibilityEvent.TYPE_VIEW_CLICKED) return false

        val clickedText = event.text?.joinToString(" ") ?: ""
        val clickedDesc = event.contentDescription?.toString() ?: ""
        val clickedSource = try {
            event.source
        } catch (_: Throwable) {
            null
        }
        val clickedViewId = clickedSource?.viewIdResourceName ?: ""
        val fullClickedText = "$clickedText ${clickedSource?.text ?: ""}".trim()
        val fullClickedDesc = "$clickedDesc ${clickedSource?.contentDescription ?: ""}".trim()
        val clickedInWebView = AccessibilityTreeInspector.isNodeInsideWebView(clickedSource)

        if (customFilterManager.isIncognitoGuardEnabled() &&
            !throttle.isInAllowGrace(now) &&
            !throttle.isInInterceptionCooldown(now) &&
            DecisionEngine.isIncognitoLaunchClick(fullClickedText, fullClickedDesc, clickedViewId, clickedInWebView)
        ) {
            Log.w(TAG, "Incognito launch click intercepted in $sourcePackage ($fullClickedText / $clickedViewId)")
            customFilterManager.recordInterception()
            executeInterception(REASON_INCOGNITO_TAB, sourcePackage, null, 0f, isLaunchClick = true)
            return true
        }

        throttle.scheduleTrailingBrowserInspection(sourcePackage, 180L)
        return false
    }

    fun handleSettingsSelfDefense(inspection: WindowInspectionResult, now: Long) {
        throttle.cancelMediaPulses()
        val tamperReason = inspection.settingsTamperReason ?: return
        Log.w(TAG, "Settings Self-Defense triggered: $tamperReason")
        throttle.markInterception(now)
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        serviceScope.launch(Dispatchers.IO) {
            partnerWebhookManager.dispatchEvent(WebhookAlertEvent.SETTINGS_TAMPER_ATTEMPT)
        }
        overlayManager.showSettingsTamperShield(
            accountabilityManager = accountabilityManager,
            tamperReason = tamperReason,
            onPartnerUnlocked = { throttle.grantPartnerSettingsGrace() }
        )
    }

    fun handleAlwaysPrivateSettled(sourcePackage: String): Boolean {
        if (!BlockOverlayManager.isAlwaysPrivateBrowser(sourcePackage) ||
            !customFilterManager.isIncognitoGuardEnabled()
        ) {
            return false
        }
        Log.w(TAG, "Settled inspection blocked always-private browser: $sourcePackage")
        customFilterManager.recordInterception()
        executeInterception(REASON_ALWAYS_PRIVATE, sourcePackage, null, 0f)
        return true
    }

    fun handleSecureWindowDetected(sourcePackage: String, extractedText: String, activeRootPkg: String?) {
        if (activeRootPkg != sourcePackage ||
            !BlockOverlayManager.isBrowserPackage(sourcePackage) ||
            !customFilterManager.isIncognitoGuardEnabled() ||
            DecisionEngine.isBrowserPasswordOrPaymentScreen(extractedText) ||
            DecisionEngine.isBrowserOverflowMenu(extractedText)
        ) {
            return
        }
        val now = throttle.now()
        if (!throttle.isInAllowGrace(now) &&
            !throttle.isInInterceptionCooldown(now) &&
            !overlayManager.isFullscreenOverlayShowing()
        ) {
            Log.w(TAG, "OS FLAG_SECURE window detected in browser $sourcePackage -> Blocking Incognito/Private tab")
            customFilterManager.recordInterception()
            executeInterception(REASON_INCOGNITO_TAB, sourcePackage, null, 0f)
        }
    }

    fun evaluateInspectionBlocking(
        decisionEngine: DecisionEngine,
        sourcePackage: String,
        inspection: WindowInspectionResult,
        now: Long,
        checkIncognito: Boolean = true
    ): Boolean {
        if (checkIncognito && inspection.isIncognitoDetected && customFilterManager.isIncognitoGuardEnabled()) {
            Log.w(TAG, "Incognito / Private browsing detected in $sourcePackage")
            customFilterManager.recordInterception()
            executeInterception(REASON_INCOGNITO_TAB, sourcePackage, null, 0f)
            return true
        }

        val fastPathResult = decisionEngine.evaluateFastPath(
            textPayload = inspection.extractedText,
            currentPackage = sourcePackage,
            urlBarText = inspection.urlBarText,
            mediaAltText = inspection.mediaAltText,
            hasEmbeddedWebOrAd = inspection.hasEmbeddedWebOrAd,
            isIncognitoContext = inspection.isIncognitoDetected
        )
        if (!fastPathResult.isMatched) return false

        Log.w(TAG, "Fast-path violation triggered: ${fastPathResult.reason}")
        customFilterManager.recordInterception()
        val fastPathReason = fastPathResult.reason ?: "Prohibited content detected"
        if (handleSocialFeedFastPathTargetedCover(fastPathReason, sourcePackage, inspection, now)) {
            return true
        }
        executeInterception(
            reason = fastPathReason,
            sourcePackage = sourcePackage,
            capturedEmbedding = null,
            similarityScore = 0f,
            urlOrDomain = DecisionEngine.extractUrlOrDomain(inspection.urlBarText),
            matchedSnippet = fastPathResult.matchedKeyword?.take(120)
        )
        return true
    }

    /**
     * Immediate Zen Shield Interception:
     * 1. Always-private browsers (Focus, Klar, DuckDuckGo, Tor): exits via GLOBAL_ACTION_HOME.
     * 2. Explicit Incognito launch click (3-dot menu): sends a single GLOBAL_ACTION_BACK.
     * 3. Active incognito or offending page in multi-mode browsers: redirects tab to safe page.
     * 4. Non-browser / social feed apps: scrolls past post and sends GLOBAL_ACTION_BACK.
     * 5. Displays the fullscreen Capybara Zen Shield overlay.
     */
    fun executeInterception(
        reason: String,
        sourcePackage: String,
        capturedEmbedding: FloatArray?,
        similarityScore: Float,
        isLaunchClick: Boolean = false,
        urlOrDomain: String? = null,
        matchedSnippet: String? = null,
        classificationResult: ClassificationResult? = null,
        decisionTrigger: DecisionTrigger? = null
    ) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post {
                executeInterception(
                    reason = reason,
                    sourcePackage = sourcePackage,
                    capturedEmbedding = capturedEmbedding,
                    similarityScore = similarityScore,
                    isLaunchClick = isLaunchClick,
                    urlOrDomain = urlOrDomain,
                    matchedSnippet = matchedSnippet,
                    classificationResult = classificationResult,
                    decisionTrigger = decisionTrigger
                )
            }
            return
        }

        val now = throttle.now()
        if (overlayManager.isFullscreenOverlayShowing() || throttle.isInInterceptionCooldown(now)) {
            return
        }

        Log.w(TAG, "EXECUTING CAPYGUARD ZEN SHIELD on $sourcePackage. Reason: $reason")
        throttle.markInterception(now)
        throttle.cancelTrailingBrowserInspection()
        throttle.cancelMediaPulses()
        mediaPlaybackController.pauseActiveMedia(holdAudioFocus = true)

        overlayManager.showBlockOverlay(
            reason = reason,
            sourcePackage = sourcePackage,
            capturedEmbedding = capturedEmbedding,
            similarityScore = similarityScore,
            urlOrDomain = urlOrDomain,
            matchedSnippet = matchedSnippet,
            classificationResult = classificationResult,
            decisionTrigger = decisionTrigger,
            onAllowTemporarily = { throttle.grantAllowGrace() }
        )

        if (BlockOverlayManager.isAlwaysPrivateBrowser(sourcePackage)) {
            mainHandler.postDelayed({
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            }, MEDIA_PAUSE_SETTLE_DELAY_MS)
        } else if (BlockOverlayManager.isBrowserPackage(sourcePackage)) {
            if (isLaunchClick) {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            } else {
                overlayManager.redirectBrowserTabToSafePage(sourcePackage)
            }
        } else {
            mainHandler.postDelayed({
                if (sourcePackage in DecisionEngine.SOCIAL_APP_PACKAGES) {
                    scrollSocialFeedPastPost()
                }
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            }, MEDIA_PAUSE_SETTLE_DELAY_MS)
        }
    }

    private fun handleSocialFeedFastPathTargetedCover(
        reason: String,
        sourcePackage: String,
        inspection: WindowInspectionResult,
        now: Long
    ): Boolean {
        val isSocialFeedShieldHit = reason.contains("Social Feed Shield", ignoreCase = true)
        if (!isSocialFeedShieldHit || inspection.mediaCandidates.isEmpty()) return false

        val canUseTargeted = ElementCoverLayout.shouldUseTargetedElementCover(
            isTargetedCoverEnabled = customFilterManager.isTargetedElementCoverEnabled(),
            isFeedOrImageElementHit = true,
            isExplicitDomainOrSearchUrl = false,
            isIncognitoOrTamper = inspection.isIncognitoDetected || inspection.settingsTamperReason != null,
            isAlwaysPrivateBrowser = BlockOverlayManager.isAlwaysPrivateBrowser(sourcePackage)
        )
        if (!canUseTargeted) return false

        val metrics = service.resources.displayMetrics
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
        if (regions.isEmpty()) return false

        val activePkg = try {
            service.rootInActiveWindow?.packageName?.toString()
        } catch (_: Throwable) {
            null
        }
        if (activePkg != sourcePackage || overlayManager.isFullscreenOverlayShowing()) return false

        throttle.markInterception(now)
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

    private fun scrollSocialFeedPastPost() {
        try {
            val root = service.rootInActiveWindow ?: return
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
}
