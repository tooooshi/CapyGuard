package com.sentinel.edge.interceptor

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.Display
import com.sentinel.edge.decision.CustomFilterManager
import com.sentinel.edge.decision.DecisionEngine
import com.sentinel.edge.decision.DecisionResult
import com.sentinel.edge.ml.TFLiteEmbeddingEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Owns Android 11+ takeScreenshot capture, GPU HardwareBuffer downscaling/cropping,
 * multi-region & single-frame TFLite/k-NN evaluation, and strict Bitmap/HardwareBuffer cleanup.
 */
internal class ScreenshotCapturePipeline(
    private val service: AccessibilityService,
    private val decisionEngine: DecisionEngine,
    private val customFilterManager: CustomFilterManager,
    private val serviceScope: CoroutineScope,
    private val callbacks: Callbacks
) {

    interface Callbacks {
        fun onSafeFrame()
        fun onUnsafeFrame()
        fun onTargetedCoversReady(sourcePackage: String, requests: List<BlockOverlayManager.ElementCoverRequest>)
        fun onBlockTriggered(
            reason: String,
            sourcePackage: String,
            embedding: FloatArray?,
            similarity: Float,
            urlOrDomain: String? = null,
            matchedSnippet: String? = null
        )
        fun onSecureWindowDetected(sourcePackage: String, extractedText: String)
    }

    private companion object {
        const val TAG = "CapyGuardCapture"
        const val FULL_VIEWPORT_REGION_ID = "full_viewport"
    }

    private data class CropEvaluationTarget(
        val region: InspectionRegion<MediaNodeCandidate>,
        val bitmap: Bitmap
    )

    private data class BlockedRegionHit(
        val region: InspectionRegion<MediaNodeCandidate>,
        val decision: DecisionResult
    )

    private val screenshotExecutor = Executors.newSingleThreadExecutor()
    private val isEvaluatingFrame = AtomicBoolean(false)

    fun tryAcquireFrameSlot(): Boolean = isEvaluatingFrame.compareAndSet(false, true)

    fun releaseFrameSlot() {
        isEvaluatingFrame.set(false)
    }

    fun shutdown() {
        screenshotExecutor.shutdown()
    }

    /**
     * Asynchronously captures the screen buffer via Android 11+ takeScreenshot API.
     * Downscales the GPU HardwareBuffer directly to 224x224 (or 540px wide for multi-region crops)
     * before copying to CPU memory, eliminating ~18MB per-frame full-resolution RAM copies.
     * When [secureProbeOnly] is true, a successful capture is immediately released without running TFLite.
     */
    fun dispatchScreenshotCapture(
        sourcePackage: String,
        extractedText: String,
        secureProbeOnly: Boolean = false,
        urlBarText: String = "",
        hasEmbeddedWebOrAd: Boolean = false,
        mediaCandidates: List<MediaNodeCandidate> = emptyList()
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            isEvaluatingFrame.set(false)
            return
        }

        service.takeScreenshot(
            Display.DEFAULT_DISPLAY,
            screenshotExecutor,
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(screenshotResult: AccessibilityService.ScreenshotResult) {
                    handleScreenshotSuccess(
                        screenshotResult = screenshotResult,
                        sourcePackage = sourcePackage,
                        extractedText = extractedText,
                        secureProbeOnly = secureProbeOnly,
                        urlBarText = urlBarText,
                        hasEmbeddedWebOrAd = hasEmbeddedWebOrAd,
                        mediaCandidates = mediaCandidates
                    )
                }

                override fun onFailure(errorCode: Int) {
                    Log.w(TAG, "takeScreenshot failed with error code: $errorCode")
                    isEvaluatingFrame.set(false)
                    if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW) {
                        callbacks.onSecureWindowDetected(sourcePackage, extractedText)
                    }
                }
            }
        )
    }

    private fun handleScreenshotSuccess(
        screenshotResult: AccessibilityService.ScreenshotResult,
        sourcePackage: String,
        extractedText: String,
        secureProbeOnly: Boolean,
        urlBarText: String,
        hasEmbeddedWebOrAd: Boolean,
        mediaCandidates: List<MediaNodeCandidate>
    ) {
        val hardwareBuffer = screenshotResult.hardwareBuffer
        val colorSpace = screenshotResult.colorSpace
        var hwBitmap: Bitmap? = null

        try {
            if (secureProbeOnly) {
                isEvaluatingFrame.set(false)
                return
            }
            hwBitmap = Bitmap.wrapHardwareBuffer(hardwareBuffer, colorSpace)
            if (hwBitmap == null) {
                isEvaluatingFrame.set(false)
                return
            }

            val isBrowserOrWebView = BlockOverlayManager.isBrowserPackage(sourcePackage) || hasEmbeddedWebOrAd
            val isSocialContext = DecisionEngine.isSocialMediaContext(sourcePackage, urlBarText, hasEmbeddedWebOrAd)

            val multiRegionTargets = extractMultiRegionCrops(
                hwBitmap = hwBitmap,
                isBrowserOrWebView = isBrowserOrWebView,
                isSocialContext = isSocialContext,
                mediaCandidates = mediaCandidates
            )
            if (multiRegionTargets.isNotEmpty()) {
                val fullViewportBitmap = extractSingleFrameBitmap(
                    hwBitmap = hwBitmap,
                    isBrowserOrSocial = isBrowserOrWebView || isSocialContext
                )
                val combinedTargets = if (fullViewportBitmap != null) {
                    val fullRegion = InspectionRegion<MediaNodeCandidate>(
                        id = FULL_VIEWPORT_REGION_ID,
                        bounds = CoverBounds(0, 0, hwBitmap.width, hwBitmap.height),
                        payload = null,
                        isGridFallback = true
                    )
                    listOf(CropEvaluationTarget(region = fullRegion, bitmap = fullViewportBitmap)) + multiRegionTargets
                } else {
                    multiRegionTargets
                }
                processScreenRegions(
                    targets = combinedTargets,
                    sourcePackage = sourcePackage,
                    extractedText = extractedText,
                    urlBarText = urlBarText,
                    hasEmbeddedWebOrAd = hasEmbeddedWebOrAd,
                    isFeedOrImageElementContext = isSocialContext ||
                        isBrowserOrWebView ||
                        SentinelAccessibilityService.isMonitoredVisualPackage(sourcePackage)
                )
                return
            }

            val finalBitmap = extractSingleFrameBitmap(
                hwBitmap = hwBitmap,
                isBrowserOrSocial = isBrowserOrWebView || isSocialContext
            )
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
        } catch (e: Exception) {
            Log.e(TAG, "Error processing screenshot hardware buffer", e)
            isEvaluatingFrame.set(false)
        } finally {
            hwBitmap?.recycle()
            hardwareBuffer.close()
        }
    }

    private fun extractMultiRegionCrops(
        hwBitmap: Bitmap,
        isBrowserOrWebView: Boolean,
        isSocialContext: Boolean,
        mediaCandidates: List<MediaNodeCandidate>
    ): List<CropEvaluationTarget> {
        val useMultiRegion = customFilterManager.isTargetedElementCoverEnabled() &&
            (isBrowserOrWebView || isSocialContext || mediaCandidates.isNotEmpty())
        if (!useMultiRegion || hwBitmap.width <= 0 || hwBitmap.height <= 0) {
            return emptyList()
        }

        val minMediaPx = (BlockOverlayManager.MIN_ELEMENT_COVER_DP * service.resources.displayMetrics.density)
            .toInt()
            .coerceAtLeast(BlockOverlayManager.MIN_ELEMENT_COVER_DP)
        val regions = ElementCoverLayout.selectInspectionRegions(
            candidates = mediaCandidates.map { it to it.bounds },
            screenWidth = hwBitmap.width,
            screenHeight = hwBitmap.height,
            isBrowserOrWebView = isBrowserOrWebView,
            minSizePx = minMediaPx
        )
        if (regions.isEmpty()) return emptyList()

        val scaledWidth = minOf(hwBitmap.width, 540).coerceAtLeast(1)
        val scaleFactor = scaledWidth.toFloat() / hwBitmap.width.toFloat()
        val scaledHeight = (hwBitmap.height * scaleFactor).toInt().coerceAtLeast(1)

        var scaledHw: Bitmap? = null
        var softwareBitmap: Bitmap? = null
        val targets = ArrayList<CropEvaluationTarget>(regions.size)
        var handedOff = false
        try {
            scaledHw = Bitmap.createScaledBitmap(hwBitmap, scaledWidth, scaledHeight, true)
            softwareBitmap = scaledHw.copy(Bitmap.Config.ARGB_8888, false)
            if (softwareBitmap != null) {
                for (region in regions) {
                    val cropBitmap = cropRegionFromSoftwareBitmap(softwareBitmap, region.bounds, scaleFactor)
                    if (cropBitmap != null) {
                        targets.add(CropEvaluationTarget(region = region, bitmap = cropBitmap))
                    }
                }
            }
            if (targets.isNotEmpty()) {
                handedOff = true
                return targets
            }
            return emptyList()
        } finally {
            if (!handedOff) {
                for (target in targets) {
                    target.bitmap.recycle()
                }
            }
            softwareBitmap?.recycle()
            if (scaledHw != null && scaledHw !== hwBitmap) {
                scaledHw.recycle()
            }
        }
    }

    private fun cropRegionFromSoftwareBitmap(
        softwareBitmap: Bitmap,
        bounds: CoverBounds,
        scaleFactor: Float
    ): Bitmap? {
        val cropX = (bounds.left * scaleFactor).toInt().coerceIn(0, (softwareBitmap.width - 1).coerceAtLeast(0))
        val cropY = (bounds.top * scaleFactor).toInt().coerceIn(0, (softwareBitmap.height - 1).coerceAtLeast(0))
        val maxW = (softwareBitmap.width - cropX).coerceAtLeast(0)
        val maxH = (softwareBitmap.height - cropY).coerceAtLeast(0)
        val cropW = (bounds.width * scaleFactor).toInt().coerceIn(0, maxW)
        val cropH = (bounds.height * scaleFactor).toInt().coerceIn(0, maxH)
        if (cropW < 16 || cropH < 16) return null

        val rawCrop = Bitmap.createBitmap(softwareBitmap, cropX, cropY, cropW, cropH)
        // Immutable softwareBitmap returns itself when crop covers full bounds; copy so finally never recycles target.bitmap
        return if (rawCrop === softwareBitmap) {
            softwareBitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            rawCrop
        }
    }

    private fun extractSingleFrameBitmap(hwBitmap: Bitmap, isBrowserOrSocial: Boolean): Bitmap? {
        val shouldCropChrome = isBrowserOrSocial && hwBitmap.height > hwBitmap.width
        val targetWidth = TFLiteEmbeddingEngine.INPUT_WIDTH
        val targetHeight = if (shouldCropChrome) {
            // Preserve feed viewport aspect ratio by scaling so the middle 75% is 224px tall
            (TFLiteEmbeddingEngine.INPUT_HEIGHT / 0.75f).toInt()
        } else {
            TFLiteEmbeddingEngine.INPUT_HEIGHT
        }

        var scaledHw: Bitmap? = null
        var softwareBitmap: Bitmap? = null
        try {
            scaledHw = Bitmap.createScaledBitmap(hwBitmap, targetWidth, targetHeight, true)
            softwareBitmap = scaledHw.copy(Bitmap.Config.ARGB_8888, false)
            if (shouldCropChrome &&
                softwareBitmap != null &&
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
                if (cropped === softwareBitmap) {
                    val copied = softwareBitmap.copy(Bitmap.Config.ARGB_8888, false)
                    softwareBitmap.recycle()
                    softwareBitmap = null
                    return copied
                }
                softwareBitmap.recycle()
                softwareBitmap = null
                return cropped
            }
            val result = softwareBitmap
            softwareBitmap = null
            return result
        } finally {
            softwareBitmap?.recycle()
            if (scaledHw != null && scaledHw !== hwBitmap) {
                scaledHw.recycle()
            }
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
                        hasEmbeddedWebOrAd = hasEmbeddedWebOrAd,
                        useDHashCache = false
                    )
                    if (decision.shouldBlock) {
                        blockedHits.add(BlockedRegionHit(region = target.region, decision = decision))
                    }
                }

                if (blockedHits.isEmpty()) {
                    callbacks.onSafeFrame()
                    return@launch
                }

                callbacks.onUnsafeFrame()
                val specificHits = blockedHits.filter { it.region.id != FULL_VIEWPORT_REGION_ID }
                val useTargetedCover = specificHits.isNotEmpty() &&
                    ElementCoverLayout.shouldUseTargetedElementCover(
                        isTargetedCoverEnabled = customFilterManager.isTargetedElementCoverEnabled(),
                        isFeedOrImageElementHit = isFeedOrImageElementContext,
                        isExplicitDomainOrSearchUrl = false,
                        isIncognitoOrTamper = false,
                        isAlwaysPrivateBrowser = BlockOverlayManager.isAlwaysPrivateBrowser(sourcePackage)
                    )

                if (useTargetedCover) {
                    val requests = specificHits.map { hit ->
                        val b = hit.region.bounds
                        BlockOverlayManager.ElementCoverRequest(
                            id = "${sourcePackage}_${hit.region.id}",
                            bounds = Rect(b.left, b.top, b.right, b.bottom),
                            reason = hit.decision.reason,
                            nodeRef = hit.region.payload?.nodeRef
                        )
                    }
                    callbacks.onTargetedCoversReady(sourcePackage, requests)
                } else {
                    val primaryHit = specificHits.firstOrNull() ?: blockedHits.first()
                    callbacks.onBlockTriggered(
                        reason = primaryHit.decision.reason,
                        sourcePackage = sourcePackage,
                        embedding = primaryHit.decision.capturedEmbedding,
                        similarity = primaryHit.decision.similarityScore,
                        urlOrDomain = primaryHit.decision.urlOrDomain,
                        matchedSnippet = primaryHit.decision.matchedSnippet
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
                    callbacks.onUnsafeFrame()
                    callbacks.onBlockTriggered(
                        reason = decision.reason,
                        sourcePackage = sourcePackage,
                        embedding = decision.capturedEmbedding,
                        similarity = decision.similarityScore,
                        urlOrDomain = decision.urlOrDomain,
                        matchedSnippet = decision.matchedSnippet
                    )
                } else {
                    callbacks.onSafeFrame()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error evaluating screen frame", e)
            } finally {
                bitmap.recycle()
                isEvaluatingFrame.set(false)
            }
        }
    }
}
