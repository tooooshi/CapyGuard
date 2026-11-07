package com.sentinel.edge.interceptor

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.hardware.HardwareBuffer
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.sentinel.edge.decision.DecisionEngine
import com.sentinel.edge.decision.DecisionResult
import com.sentinel.edge.decision.LastBlockedItem
import com.sentinel.edge.decision.LastInspectionContext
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
 * SentinelAccessibilityService
 * 
 * Core OS interceptor service running with Accessibility privileges:
 * - Throttles capture to 1-2 FPS on TYPE_WINDOW_CONTENT_CHANGED / TYPE_VIEW_SCROLLED.
 * - Inspects AccessibilityNodeInfo trees for browser address bars and explicit terms (< 1ms fast-path).
 * - Dispatches asynchronous takeScreenshot() hardware buffer capture.
 * - Invokes DecisionEngine and enforces immediate GLOBAL_ACTION_HOME + TYPE_ACCESSIBILITY_OVERLAY shield.
 */
class SentinelAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "SentinelA11yService"
        
        // Throttling to 1.5 FPS (666ms) to prevent thermal throttling and battery drain
        private const val MIN_FRAME_INTERVAL_MS = 650L

        // Common browser package signatures
        private val BROWSER_PACKAGES = setOf(
            "com.android.chrome",
            "org.mozilla.firefox",
            "com.sec.android.app.sbrowser",
            "com.microsoft.emmx",
            "com.brave.browser",
            "com.duckduckgo.mobile.android",
            "com.opera.browser"
        )
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val screenshotExecutor = Executors.newSingleThreadExecutor()

    private lateinit var tfliteEngine: TFLiteEmbeddingEngine
    private lateinit var vectorStore: VectorStoreRepository
    private lateinit var decisionEngine: DecisionEngine
    private lateinit var overlayManager: BlockOverlayManager

    private var lastCaptureTimeMs = 0L
    private val isEvaluatingFrame = AtomicBoolean(false)

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "SentinelAccessibilityService connected to Android accessibility manager.")

        // Initialize edge ML and vector memory
        tfliteEngine = TFLiteEmbeddingEngine(applicationContext)
        vectorStore = VectorStoreRepository.create(applicationContext)
        decisionEngine = DecisionEngine(tfliteEngine, vectorStore)
        overlayManager = BlockOverlayManager(this)

        serviceScope.launch {
            vectorStore.warmUpCache()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val sourcePackage = event.packageName?.toString() ?: ""
        // Ignore events originating from SentinelEdge itself or system navigation elements
        if (sourcePackage == packageName || sourcePackage == "com.android.systemui") {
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
        val extractedText = if (rootNode != null) extractTextAndUrls(rootNode, sourcePackage) else ""

        val fastPathResult = decisionEngine.evaluateFastPath(extractedText, sourcePackage)
        if (fastPathResult.isMatched) {
            Log.w(TAG, "Fast-path violation triggered: ${fastPathResult.reason}")
            executeInterception(
                reason = fastPathResult.reason ?: "Prohibited content detected",
                sourcePackage = sourcePackage,
                capturedEmbedding = null
            )
            return
        }

        // 2. Throttle visual screenshot capture to 1-2 FPS
        val now = SystemClock.elapsedRealtime()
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
    private fun extractTextAndUrls(root: AccessibilityNodeInfo, pkg: String): String {
        val stringBuilder = StringBuilder()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        var inspectedNodes = 0
        val maxNodesToInspect = 60 // Bound tree traversal for sub-millisecond execution

        while (queue.isNotEmpty() && inspectedNodes < maxNodesToInspect) {
            val node = queue.removeFirst()
            inspectedNodes++

            // Inspect text and content description
            node.text?.let {
                if (it.isNotBlank()) stringBuilder.append(it).append(" ")
            }
            node.contentDescription?.let {
                if (it.isNotBlank()) stringBuilder.append(it).append(" ")
            }

            // Check view IDs for browser URL input fields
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
                                // Convert hardware bitmap to software copy for TFLite pixel sampling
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
                        capturedEmbedding = decision.capturedEmbedding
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
     * Immediate Hard Interception:
     * 1. Directs OS back to Home screen (kicking user out of illicit app)
     * 2. Draws fullscreen TYPE_ACCESSIBILITY_OVERLAY shield
     */
    private fun executeInterception(
        reason: String,
        sourcePackage: String,
        capturedEmbedding: FloatArray?
    ) {
        Log.w(TAG, "EXECUTING HARD INTERCEPTION on $sourcePackage. Reason: $reason")
        
        // 1. Kick out of application
        performGlobalAction(GLOBAL_ACTION_HOME)

        // 2. Display fullscreen protective shield
        overlayManager.showBlockOverlay(reason, sourcePackage)
    }

    override fun onInterrupt() {
        Log.w(TAG, "SentinelAccessibilityService interrupted.")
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
