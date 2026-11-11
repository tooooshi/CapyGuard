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
 * - Automatically redirects blocked browser tabs to a clean safe page (like Blum/BlockerX) so Chrome is never locked out.
 * - Supports a temporary grace period when the user marks a page as "Not NSFW (Allow)".
 */
class SentinelAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "CapyGuardA11y"

        // Throttling to 1.5 FPS (650ms) to prevent thermal throttling and battery drain
        private const val MIN_FRAME_INTERVAL_MS = 650L

        // Grace period after user explicitly clicks "Not NSFW (Allow)"
        private const val ALLOW_GRACE_PERIOD_MS = 15_000L
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val screenshotExecutor = Executors.newSingleThreadExecutor()

    private lateinit var tfliteEngine: TFLiteEmbeddingEngine
    private lateinit var vectorStore: VectorStoreRepository
    private lateinit var customFilterManager: CustomFilterManager
    private lateinit var decisionEngine: DecisionEngine
    private lateinit var overlayManager: BlockOverlayManager

    private var lastCaptureTimeMs = 0L
    private var allowGraceUntilMs = 0L
    private var lastInterceptionTimeMs = 0L
    private val isEvaluatingFrame = AtomicBoolean(false)

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "CapyGuard Zen Shield connected to Android accessibility manager.")

        tfliteEngine = TFLiteEmbeddingEngine(applicationContext)
        vectorStore = VectorStoreRepository.create(applicationContext)
        customFilterManager = CustomFilterManager(applicationContext)
        decisionEngine = DecisionEngine(tfliteEngine, vectorStore, customFilterManager)
        overlayManager = BlockOverlayManager(this, vectorStore)

        serviceScope.launch {
            vectorStore.warmUpCache()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        // Do not re-evaluate while the CapyGuard Zen Shield overlay is currently displayed
        if (::overlayManager.isInitialized && overlayManager.isShowing()) {
            return
        }

        val now = SystemClock.elapsedRealtime()
        // Respect temporary grace period when user clicked "Not NSFW (Allow)"
        if (now < allowGraceUntilMs) {
            return
        }

        // Prevent rapid double-triggers within 1.5s of an interception while browser redirects
        if (now - lastInterceptionTimeMs < 1500L) {
            return
        }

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

        // 1. Fast-Path Text & URL Inspection
        val rootNode = rootInActiveWindow
        val extractedText = if (rootNode != null) extractTextAndUrls(rootNode) else ""

        val fastPathResult = decisionEngine.evaluateFastPath(extractedText, sourcePackage)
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

        // 2. Throttle visual screenshot capture to 1-2 FPS
        if (now - lastCaptureTimeMs < MIN_FRAME_INTERVAL_MS) {
            return
        }

        if (isEvaluatingFrame.compareAndSet(false, true)) {
            lastCaptureTimeMs = now
            dispatchScreenshotCapture(sourcePackage, extractedText)
        }
    }

    /**
     * Traverses the active AccessibilityNodeInfo tree to extract browser URLs and visible text.
     */
    private fun extractTextAndUrls(root: AccessibilityNodeInfo): String {
        val stringBuilder = StringBuilder()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        var inspectedNodes = 0
        val maxNodesToInspect = 60

        while (queue.isNotEmpty() && inspectedNodes < maxNodesToInspect) {
            val node = queue.removeFirst()
            inspectedNodes++

            node.text?.let {
                if (it.isNotBlank()) stringBuilder.append(it).append(" ")
            }
            node.contentDescription?.let {
                if (it.isNotBlank()) stringBuilder.append(it).append(" ")
            }

            node.viewIdResourceName?.let { id ->
                if (id.contains("url", ignoreCase = true) || id.contains("location_bar", ignoreCase = true)) {
                    node.text?.let { stringBuilder.append(it).append(" ") }
                }
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }

        return stringBuilder.toString()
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
                        val colorSpace = screenshotResult.colorSpace ?: ColorSpace.get(ColorSpace.Named.SRGB)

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
     *    so the offending page is replaced and Chrome can be used again without getting locked out!
     * 2. For non-browser apps, navigates back/home.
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
            // Blum-style browser tab redirection: overwrite the active tab with a safe page
            overlayManager.redirectBrowserTabToSafePage(sourcePackage)
        } else {
            // Navigate back first to exit the explicit view, then Home
            performGlobalAction(GLOBAL_ACTION_BACK)
        }

        // Display fullscreen Capybara Zen Shield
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
