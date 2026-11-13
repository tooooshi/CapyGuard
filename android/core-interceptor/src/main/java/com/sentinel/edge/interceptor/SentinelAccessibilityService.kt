package com.sentinel.edge.interceptor

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.sentinel.edge.decision.CustomFilterManager
import com.sentinel.edge.decision.DecisionEngine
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
 * - Throttles capture to 1-2 FPS on TYPE_WINDOW_CONTENT_CHANGED / TYPE_VIEW_SCROLLED.
 * - Inspects AccessibilityNodeInfo trees for browser address bars and explicit terms (< 1ms fast-path).
 * - Incognito & Private Tab Guard: detects Chrome/Firefox/Brave/Samsung/Edge private browsing and redirects to a clean normal tab.
 * - No-ADB Settings Self-Defense: protects CapyGuard's App Info & Accessibility Settings screens with Partner PIN when Accountability Lock is armed.
 * - Night Owl Zen Mode (11 PM - 6 AM): tightens sensitivity during late-night scrolling hours.
 * - Built-in 512-dim Spatial Perceptual Descriptor + Room k-NN Vector Memory learning.
 */
class SentinelAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "CapyGuardA11y"

        // Throttling to 1.5 FPS (650ms) to prevent thermal throttling and battery drain
        private const val MIN_FRAME_INTERVAL_MS = 650L

        // Grace period after user explicitly clicks "Not NSFW (Allow)"
        private const val ALLOW_GRACE_PERIOD_MS = 15_000L

        // Grace period after Partner unlocks Settings Self-Defense
        private const val PARTNER_SETTINGS_UNLOCK_GRACE_MS = 60_000L

        private val SETTINGS_PACKAGES = setOf(
            "com.android.settings",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller",
            "com.samsung.android.packageinstaller",
            "com.miui.securitycenter"
        )
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val screenshotExecutor = Executors.newSingleThreadExecutor()

    private lateinit var tfliteEngine: TFLiteEmbeddingEngine
    private lateinit var vectorStore: VectorStoreRepository
    private lateinit var customFilterManager: CustomFilterManager
    private lateinit var accountabilityManager: AccountabilityPasscodeManager
    private lateinit var decisionEngine: DecisionEngine
    private lateinit var overlayManager: BlockOverlayManager

    private var lastCaptureTimeMs = 0L
    private var allowGraceUntilMs = 0L
    private var partnerSettingsGraceUntilMs = 0L
    private var lastInterceptionTimeMs = 0L
    private val isEvaluatingFrame = AtomicBoolean(false)

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "CapyGuard Zen Shield connected to Android accessibility manager.")

        try {
            tfliteEngine = TFLiteEmbeddingEngine(applicationContext)
            vectorStore = VectorStoreRepository.create(applicationContext)
            customFilterManager = CustomFilterManager(applicationContext)
            accountabilityManager = AccountabilityPasscodeManager(applicationContext)
            decisionEngine = DecisionEngine(tfliteEngine, vectorStore, customFilterManager)
            overlayManager = BlockOverlayManager(this, vectorStore)

            serviceScope.launch {
                try {
                    vectorStore.warmUpCache()
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to warm up vector cache", t)
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Error during onServiceConnected", t)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!::decisionEngine.isInitialized || !::overlayManager.isInitialized) return

        try {
            // Do not re-evaluate while the CapyGuard Zen Shield overlay is currently displayed
            if (overlayManager.isShowing()) {
                return
            }

            val now = SystemClock.elapsedRealtime()
            val sourcePackage = event.packageName?.toString() ?: ""

            // Ignore events originating from CapyGuard itself, keyboards, or system UI
            if (sourcePackage.isEmpty() ||
                sourcePackage == packageName ||
                sourcePackage == "com.android.systemui" ||
                sourcePackage.contains("inputmethod") ||
                sourcePackage.contains("keyboard") ||
                sourcePackage.contains("launcher")
            ) {
                return
            }

            val eventType = event.eventType
            if (eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
                eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED
            ) {
                return
            }

            val rootNode = rootInActiveWindow
            val inspection = if (rootNode != null) inspectWindowTree(rootNode, sourcePackage) else WindowInspectionResult("", false, null)

            // 0. No-ADB Settings Self-Defense Guard
            if (sourcePackage in SETTINGS_PACKAGES &&
                inspection.settingsTamperReason != null &&
                now >= partnerSettingsGraceUntilMs &&
                customFilterManager.isSettingsSelfDefenseEnabled() &&
                accountabilityManager.isLockdownArmed()
            ) {
                Log.w(TAG, "Settings Self-Defense triggered: ${inspection.settingsTamperReason}")
                lastInterceptionTimeMs = now
                performGlobalAction(GLOBAL_ACTION_BACK)
                overlayManager.showSettingsTamperShield(
                    accountabilityManager = accountabilityManager,
                    tamperReason = inspection.settingsTamperReason,
                    onPartnerUnlocked = {
                        partnerSettingsGraceUntilMs = SystemClock.elapsedRealtime() + PARTNER_SETTINGS_UNLOCK_GRACE_MS
                    }
                )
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

            // 1. Incognito / Private Browsing Guard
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

            // 2. Fast-Path Text & URL Inspection
            val fastPathResult = decisionEngine.evaluateFastPath(inspection.extractedText, sourcePackage)
            if (fastPathResult.isMatched) {
                Log.w(TAG, "Fast-path violation triggered: ${fastPathResult.reason}")
                customFilterManager.recordInterception()
                executeInterception(
                    reason = fastPathResult.reason ?: "Prohibited content detected",
                    sourcePackage = sourcePackage,
                    capturedEmbedding = null,
                    similarityScore = 0f
                )
                return
            }

            // 3. Throttle visual screenshot capture to 1-2 FPS
            if (now - lastCaptureTimeMs < MIN_FRAME_INTERVAL_MS) {
                return
            }

            if (isEvaluatingFrame.compareAndSet(false, true)) {
                lastCaptureTimeMs = now
                dispatchScreenshotCapture(sourcePackage, inspection.extractedText)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Unhandled error in onAccessibilityEvent", t)
            isEvaluatingFrame.set(false)
        }
    }

    private data class WindowInspectionResult(
        val extractedText: String,
        val isIncognitoDetected: Boolean,
        val settingsTamperReason: String?
    )

    /**
     * Traverses the active AccessibilityNodeInfo tree in a single sub-millisecond pass to extract:
     * 1. Browser URLs & visible text
     * 2. Incognito / Private browsing state
     * 3. Settings Self-Defense tamper attempts (Uninstall / Force Stop / Disable Accessibility)
     */
    private fun inspectWindowTree(root: AccessibilityNodeInfo, pkg: String): WindowInspectionResult {
        val stringBuilder = StringBuilder()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        val isBrowser = pkg in BlockOverlayManager.BROWSER_PACKAGES
        val isSettings = pkg in SETTINGS_PACKAGES

        var isIncognito = false
        var mentionsCapyGuard = false
        var mentionsTamperAction: String? = null

        var inspectedNodes = 0
        val maxNodesToInspect = 140

        while (queue.isNotEmpty() && inspectedNodes < maxNodesToInspect) {
            val node = queue.removeFirst()
            inspectedNodes++

            val nodeText = node.text?.toString() ?: ""
            val nodeDesc = node.contentDescription?.toString() ?: ""
            val viewId = node.viewIdResourceName ?: ""

            if (nodeText.isNotBlank()) stringBuilder.append(nodeText).append(" ")
            if (nodeDesc.isNotBlank()) stringBuilder.append(nodeDesc).append(" ")

            if (viewId.contains("url", ignoreCase = true) || viewId.contains("location_bar", ignoreCase = true)) {
                if (nodeText.isNotBlank()) stringBuilder.append(nodeText).append(" ")
            }

            // Detect Incognito / Private Browsing in browsers
            if (isBrowser && !isIncognito) {
                val combinedLower = "$nodeText $nodeDesc $viewId".lowercase()
                if (combinedLower.contains("you've gone incognito") ||
                    combinedLower.contains("you have gone incognito") ||
                    combinedLower.contains("incognito tab") ||
                    combinedLower.contains("close all incognito tabs") ||
                    combinedLower.contains("inprivate browsing") ||
                    combinedLower.contains("private browsing") ||
                    combinedLower.contains("secret mode") ||
                    viewId.contains("incognito", ignoreCase = true) ||
                    viewId.contains("private_tab", ignoreCase = true)
                ) {
                    isIncognito = true
                }
            }

            // Detect Tamper Attempts on CapyGuard inside Android Settings / Package Installer
            if (isSettings) {
                val combinedLower = "$nodeText $nodeDesc".lowercase()
                if (combinedLower.contains("capyguard") || combinedLower.contains("sentineledge") || combinedLower.contains("com.sentinel.edge")) {
                    mentionsCapyGuard = true
                }
                if (combinedLower.contains("uninstall") ||
                    combinedLower.contains("force stop") ||
                    combinedLower.contains("deactivate") ||
                    combinedLower.contains("use capyguard") ||
                    combinedLower.contains("use sentineledge") ||
                    combinedLower.contains("turn off") ||
                    combinedLower.contains("stop capyguard")
                ) {
                    if (mentionsTamperAction == null) {
                        mentionsTamperAction = nodeText.ifBlank { nodeDesc }.take(40)
                    }
                }
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }

        val tamperReason = if (isSettings && mentionsCapyGuard && mentionsTamperAction != null) {
            "CapyGuard Settings ($mentionsTamperAction)"
        } else {
            null
        }

        return WindowInspectionResult(
            extractedText = stringBuilder.toString(),
            isIncognitoDetected = isIncognito,
            settingsTamperReason = tamperReason
        )
    }

    /**
     * Asynchronously captures the screen buffer via Android 11+ takeScreenshot API.
     */
    private fun dispatchScreenshotCapture(sourcePackage: String, extractedText: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                screenshotExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshotResult: ScreenshotResult) {
                        val hardwareBuffer = screenshotResult.hardwareBuffer
                        val colorSpace = screenshotResult.colorSpace

                        try {
                            val bitmap = Bitmap.wrapHardwareBuffer(hardwareBuffer, colorSpace)
                            if (bitmap != null) {
                                val softwareBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false)
                                bitmap.recycle()

                                if (softwareBitmap != null) {
                                    processScreenBuffer(softwareBitmap, sourcePackage, extractedText)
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
                            hardwareBuffer.close()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.w(TAG, "takeScreenshot failed with error code: $errorCode")
                        isEvaluatingFrame.set(false)
                    }
                }
            )
        } else {
            isEvaluatingFrame.set(false)
        }
    }

    private fun processScreenBuffer(
        bitmap: Bitmap,
        sourcePackage: String,
        extractedText: String
    ) {
        serviceScope.launch {
            try {
                val decision = decisionEngine.evaluateScreenFrame(bitmap, sourcePackage, extractedText)
                if (decision.shouldBlock) {
                    executeInterception(
                        reason = decision.reason,
                        sourcePackage = sourcePackage,
                        capturedEmbedding = decision.capturedEmbedding,
                        similarityScore = decision.similarityScore
                    )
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
     * Immediate Zen Shield Interception:
     * 1. If in a browser (like Chrome), automatically redirects the active tab to a clean safe page
     *    so the offending page or Incognito tab is replaced and Chrome can be used again without getting locked out!
     * 2. If in a social feed app (Instagram, Facebook, TikTok, etc.), scrolls the feed past the triggering post
     *    and navigates back out of any open Reel/Explore post so the user isn't stuck on the same post.
     * 3. Displays the fullscreen Capybara Zen Shield overlay.
     */
    private fun executeInterception(
        reason: String,
        sourcePackage: String,
        capturedEmbedding: FloatArray?,
        similarityScore: Float
    ) {
        Log.w(TAG, "EXECUTING CAPYGUARD ZEN SHIELD on $sourcePackage. Reason: $reason")
        lastInterceptionTimeMs = SystemClock.elapsedRealtime()

        if (sourcePackage in BlockOverlayManager.BROWSER_PACKAGES) {
            overlayManager.redirectBrowserTabToSafePage(sourcePackage)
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
        serviceScope.cancel()
        screenshotExecutor.shutdown()
        if (::tfliteEngine.isInitialized) {
            tfliteEngine.close()
        }
        if (::overlayManager.isInitialized) {
            overlayManager.dismissOverlay()
        }
    }
}
