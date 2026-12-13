package com.sentinel.edge.interceptor

import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin screen-space integer bounds for targeted element covers and visual crop regions.
 * Kept independent of android.graphics.Rect so JVM unit tests run reliably with
 * `unitTests.isReturnDefaultValues = true`.
 */
data class CoverBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int
        get() = (right - left).coerceAtLeast(0)

    val height: Int
        get() = (bottom - top).coerceAtLeast(0)

    val area: Long
        get() = width.toLong() * height.toLong()

    val isEmpty: Boolean
        get() = width <= 0 || height <= 0
}

enum class ScrollSyncAction {
    KEEP,
    UPDATE,
    REMOVE
}

data class ScrollSyncResult(
    val action: ScrollSyncAction,
    val clampedBounds: CoverBounds? = null
)

data class InspectionRegion<T>(
    val id: String,
    val bounds: CoverBounds,
    val payload: T? = null,
    val isGridFallback: Boolean = false
)

/**
 * Pure-Kotlin layout, clamping, scroll-sync, multi-region selection, and remediation routing
 * helpers for Milestone M2 targeted element covers.
 */
object ElementCoverLayout {
    const val MAX_ELEMENT_COVERS = 8
    const val MIN_ELEMENT_COVER_DP = 48
    const val ZEN_COVER_PILL_MIN_HEIGHT_DP = 100
    const val MAX_INSPECTION_REGIONS = 6
    const val MAX_RAW_MEDIA_CANDIDATES = 16
    const val OVERLAP_DEDUP_THRESHOLD = 0.70f

    fun clampCoverBounds(
        bounds: CoverBounds,
        screenWidth: Int,
        screenHeight: Int
    ): CoverBounds {
        if (screenWidth <= 0 || screenHeight <= 0) {
            return CoverBounds(0, 0, 0, 0)
        }
        val left = bounds.left.coerceIn(0, screenWidth)
        val top = bounds.top.coerceIn(0, screenHeight)
        val right = bounds.right.coerceIn(left, screenWidth)
        val bottom = bounds.bottom.coerceIn(top, screenHeight)
        return CoverBounds(left = left, top = top, right = right, bottom = bottom)
    }

    fun <T> filterAndCapElementCovers(
        items: List<T>,
        screenWidth: Int,
        screenHeight: Int,
        minSizePx: Int,
        maxCovers: Int = MAX_ELEMENT_COVERS,
        boundsOf: (T) -> CoverBounds
    ): List<Pair<T, CoverBounds>> {
        if (maxCovers <= 0 || screenWidth <= 0 || screenHeight <= 0) return emptyList()
        val effectiveMin = minSizePx.coerceAtLeast(1)
        val result = ArrayList<Pair<T, CoverBounds>>(minOf(items.size, maxCovers))
        for (item in items) {
            if (result.size >= maxCovers) break
            val clamped = clampCoverBounds(boundsOf(item), screenWidth, screenHeight)
            if (!clamped.isEmpty && clamped.width >= effectiveMin && clamped.height >= effectiveMin) {
                result.add(item to clamped)
            }
        }
        return result
    }

    fun shouldShowZenCoverPill(heightPx: Int, minPillHeightPx: Int): Boolean {
        return heightPx >= minPillHeightPx
    }

    fun isVerticalPagerCover(
        bounds: CoverBounds,
        screenWidth: Int,
        screenHeight: Int
    ): Boolean {
        if (screenWidth <= 0 || screenHeight <= 0) return false
        val minPagerHeight = (screenHeight * 0.55f).toInt()
        return bounds.height >= minPagerHeight
    }

    fun evaluateScrollSync(
        refreshed: Boolean,
        newBounds: CoverBounds?,
        lastBounds: CoverBounds,
        screenWidth: Int,
        screenHeight: Int,
        minSizePx: Int
    ): ScrollSyncResult {
        if (!refreshed || newBounds == null) {
            return ScrollSyncResult(ScrollSyncAction.REMOVE)
        }
        val clamped = clampCoverBounds(newBounds, screenWidth, screenHeight)
        val effectiveMin = minSizePx.coerceAtLeast(1)
        if (clamped.isEmpty || clamped.width < effectiveMin || clamped.height < effectiveMin) {
            return ScrollSyncResult(ScrollSyncAction.REMOVE)
        }
        return if (clamped != lastBounds) {
            ScrollSyncResult(ScrollSyncAction.UPDATE, clamped)
        } else if (isVerticalPagerCover(clamped, screenWidth, screenHeight)) {
            ScrollSyncResult(ScrollSyncAction.REMOVE)
        } else {
            ScrollSyncResult(ScrollSyncAction.KEEP, clamped)
        }
    }

    data class ExistingCoverState(
        val id: String,
        val hasNodeRef: Boolean,
        val refreshed: Boolean,
        val newBounds: CoverBounds?,
        val lastBounds: CoverBounds
    )

    data class ElementCoverMergePlan<T>(
        val removeIds: List<String>,
        val updateBounds: Map<String, CoverBounds>,
        val retainedIds: List<String>,
        val incomingToAdd: List<Pair<T, CoverBounds>>
    )

    fun <T> planElementCoverMerge(
        existing: List<ExistingCoverState>,
        incoming: List<T>,
        screenWidth: Int,
        screenHeight: Int,
        minSizePx: Int,
        maxCovers: Int = MAX_ELEMENT_COVERS,
        idOf: (T) -> String,
        boundsOf: (T) -> CoverBounds
    ): ElementCoverMergePlan<T> {
        val filteredIncoming = filterAndCapElementCovers(
            items = incoming,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            minSizePx = minSizePx,
            maxCovers = maxCovers,
            boundsOf = boundsOf
        )
        val incomingIds = filteredIncoming.map { idOf(it.first) }.toSet()

        val removeIds = ArrayList<String>()
        val updateBounds = LinkedHashMap<String, CoverBounds>()
        val validRetained = ArrayList<String>()

        for (cov in existing) {
            if (cov.id in incomingIds || !cov.hasNodeRef) {
                removeIds.add(cov.id)
                continue
            }
            val sync = evaluateScrollSync(
                refreshed = cov.refreshed,
                newBounds = cov.newBounds,
                lastBounds = cov.lastBounds,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
                minSizePx = minSizePx
            )
            when (sync.action) {
                ScrollSyncAction.REMOVE -> removeIds.add(cov.id)
                ScrollSyncAction.UPDATE -> {
                    sync.clampedBounds?.let { updateBounds[cov.id] = it }
                    validRetained.add(cov.id)
                }
                ScrollSyncAction.KEEP -> validRetained.add(cov.id)
            }
        }

        val excess = (validRetained.size + filteredIncoming.size - maxCovers).coerceAtLeast(0)
        val evictCount = excess.coerceAtMost(validRetained.size)
        for (i in 0 until evictCount) {
            val evictedId = validRetained[i]
            removeIds.add(evictedId)
            updateBounds.remove(evictedId)
        }
        val retainedIds = if (evictCount > 0) validRetained.drop(evictCount) else validRetained

        return ElementCoverMergePlan(
            removeIds = removeIds,
            updateBounds = updateBounds,
            retainedIds = retainedIds,
            incomingToAdd = filteredIncoming
        )
    }

    fun intersectionOverSmallerArea(a: CoverBounds, b: CoverBounds): Float {
        if (a.isEmpty || b.isEmpty) return 0f
        val interLeft = max(a.left, b.left)
        val interTop = max(a.top, b.top)
        val interRight = min(a.right, b.right)
        val interBottom = min(a.bottom, b.bottom)
        if (interRight <= interLeft || interBottom <= interTop) return 0f
        val interArea = (interRight - interLeft).toLong() * (interBottom - interTop).toLong()
        val minArea = min(a.area, b.area)
        if (minArea <= 0L) return 0f
        return interArea.toFloat() / minArea.toFloat()
    }

    fun <T> generateBrowserGridRegions(
        screenWidth: Int,
        screenHeight: Int,
        minSizePx: Int
    ): List<InspectionRegion<T>> {
        if (screenWidth <= 0 || screenHeight <= 0) return emptyList()
        val effectiveMin = minSizePx.coerceAtLeast(1)
        val contentTop = (screenHeight * 0.12f).toInt().coerceIn(0, screenHeight)
        val contentBottom = (screenHeight * 0.92f).toInt().coerceIn(contentTop, screenHeight)
        val contentHeight = contentBottom - contentTop
        if (screenWidth < effectiveMin || contentHeight < effectiveMin) return emptyList()

        val isTallPortrait = screenHeight > screenWidth * 1.6f
        val regions = ArrayList<InspectionRegion<T>>(6)

        // Include full-width horizontal bands first so centered close-up photos are never sliced
        // vertically in half without being evaluated whole.
        if (isTallPortrait) {
            val upperBottom = (contentTop + contentHeight * 0.55f).toInt().coerceIn(contentTop, contentBottom)
            if (upperBottom - contentTop >= effectiveMin) {
                regions.add(
                    InspectionRegion(
                        id = "grid_band_upper",
                        bounds = CoverBounds(0, contentTop, screenWidth, upperBottom),
                        payload = null,
                        isGridFallback = true
                    )
                )
            }
            val centerTop = (contentTop + contentHeight * 0.22f).toInt().coerceIn(contentTop, contentBottom)
            val centerBottom = (contentTop + contentHeight * 0.78f).toInt().coerceIn(centerTop, contentBottom)
            if (centerBottom - centerTop >= effectiveMin) {
                regions.add(
                    InspectionRegion(
                        id = "grid_band_center",
                        bounds = CoverBounds(0, centerTop, screenWidth, centerBottom),
                        payload = null,
                        isGridFallback = true
                    )
                )
            }
        } else {
            val centerTop = (contentTop + contentHeight * 0.15f).toInt().coerceIn(contentTop, contentBottom)
            val centerBottom = (contentTop + contentHeight * 0.85f).toInt().coerceIn(centerTop, contentBottom)
            if (centerBottom - centerTop >= effectiveMin) {
                regions.add(
                    InspectionRegion(
                        id = "grid_band_center",
                        bounds = CoverBounds(0, centerTop, screenWidth, centerBottom),
                        payload = null,
                        isGridFallback = true
                    )
                )
            }
        }

        val cols = 2
        val rows = 2
        val cellWidth = screenWidth / cols
        val cellHeight = contentHeight / rows
        if (cellWidth < effectiveMin || cellHeight < effectiveMin) return regions

        for (r in 0 until rows) {
            val top = contentTop + r * cellHeight
            val bottom = if (r == rows - 1) contentBottom else top + cellHeight
            for (c in 0 until cols) {
                val left = c * cellWidth
                val right = if (c == cols - 1) screenWidth else left + cellWidth
                val bounds = CoverBounds(left, top, right, bottom)
                if (bounds.width >= effectiveMin && bounds.height >= effectiveMin) {
                    regions.add(
                        InspectionRegion(
                            id = "grid_${r}_${c}",
                            bounds = bounds,
                            payload = null,
                            isGridFallback = true
                        )
                    )
                }
            }
        }
        return regions
    }

    fun <T> selectInspectionRegions(
        candidates: List<Pair<T, CoverBounds>>,
        screenWidth: Int,
        screenHeight: Int,
        isBrowserOrWebView: Boolean,
        minSizePx: Int,
        maxRegions: Int = MAX_INSPECTION_REGIONS,
        supplementWithGridWhenSmallOnly: Boolean = false,
        idBuilder: (T, CoverBounds, Int) -> String = { _, b, idx ->
            "region_${idx}_${b.left}_${b.top}_${b.right}_${b.bottom}"
        }
    ): List<InspectionRegion<T>> {
        if (maxRegions <= 0 || screenWidth <= 0 || screenHeight <= 0) return emptyList()
        val effectiveMin = minSizePx.coerceAtLeast(1)

        val validSorted = candidates
            .map { (payload, rawBounds) ->
                payload to clampCoverBounds(rawBounds, screenWidth, screenHeight)
            }
            .filter { (_, b) ->
                !b.isEmpty && b.width >= effectiveMin && b.height >= effectiveMin
            }
            .sortedByDescending { (_, b) -> b.area }

        val selected = ArrayList<InspectionRegion<T>>(minOf(validSorted.size, maxRegions))
        for ((payload, bounds) in validSorted) {
            if (selected.size >= maxRegions) break
            val overlapsExisting = selected.any { existing ->
                intersectionOverSmallerArea(existing.bounds, bounds) > OVERLAP_DEDUP_THRESHOLD
            }
            if (!overlapsExisting) {
                selected.add(
                    InspectionRegion(
                        id = idBuilder(payload, bounds, selected.size),
                        bounds = bounds,
                        payload = payload,
                        isGridFallback = false
                    )
                )
            }
        }

        if (selected.isEmpty() && isBrowserOrWebView) {
            return generateBrowserGridRegions<T>(screenWidth, screenHeight, effectiveMin)
                .take(maxRegions)
        }
        if (isBrowserOrWebView && supplementWithGridWhenSmallOnly && selected.isNotEmpty()) {
            supplementSmallRegionsWithGrid(selected, screenWidth, screenHeight, effectiveMin, maxRegions)
        }
        return selected
    }

    private fun <T> supplementSmallRegionsWithGrid(
        selected: MutableList<InspectionRegion<T>>,
        screenWidth: Int,
        screenHeight: Int,
        effectiveMin: Int,
        maxRegions: Int
    ) {
        if (selected.size >= maxRegions) return
        val substantialMinPx = (minOf(screenWidth, screenHeight) / 4).coerceAtLeast(effectiveMin)
        val hasSubstantialCandidate = selected.any { region ->
            maxOf(region.bounds.width, region.bounds.height) >= substantialMinPx
        }
        if (hasSubstantialCandidate) return

        for (gridRegion in generateBrowserGridRegions<T>(screenWidth, screenHeight, effectiveMin)) {
            if (selected.size >= maxRegions) break
            val overlapsExisting = selected.any { existing ->
                intersectionOverSmallerArea(existing.bounds, gridRegion.bounds) > OVERLAP_DEDUP_THRESHOLD
            }
            if (!overlapsExisting) {
                selected.add(gridRegion)
            }
        }
    }

    data class AspectPreservingCropPlan(
        val scaledWidth: Int,
        val scaledHeight: Int,
        val cropBounds: CoverBounds
    )

    fun computeAspectPreservingViewportPlan(
        srcWidth: Int,
        srcHeight: Int,
        targetSize: Int = 224,
        cropPortraitChrome: Boolean = false
    ): AspectPreservingCropPlan {
        val safeTarget = targetSize.coerceAtLeast(1)
        if (srcWidth <= 0 || srcHeight <= 0) {
            return AspectPreservingCropPlan(
                scaledWidth = safeTarget,
                scaledHeight = safeTarget,
                cropBounds = CoverBounds(0, 0, safeTarget, safeTarget)
            )
        }
        val scale = max(safeTarget.toFloat() / srcWidth.toFloat(), safeTarget.toFloat() / srcHeight.toFloat())
        val scaledW = max(safeTarget, kotlin.math.round(srcWidth * scale).toInt())
        val scaledH = max(safeTarget, kotlin.math.round(srcHeight * scale).toInt())
        val cropLeft = ((scaledW - safeTarget) / 2).coerceIn(0, (scaledW - safeTarget).coerceAtLeast(0))
        val cropTop = if (cropPortraitChrome && scaledH > scaledW) {
            val contentTop = (scaledH * 0.12f).toInt()
            val contentBottom = (scaledH * 0.90f).toInt()
            val centerY = (contentTop + contentBottom) / 2
            (centerY - safeTarget / 2).coerceIn(0, (scaledH - safeTarget).coerceAtLeast(0))
        } else {
            ((scaledH - safeTarget) / 2).coerceIn(0, (scaledH - safeTarget).coerceAtLeast(0))
        }
        return AspectPreservingCropPlan(
            scaledWidth = scaledW,
            scaledHeight = scaledH,
            cropBounds = CoverBounds(
                left = cropLeft,
                top = cropTop,
                right = cropLeft + safeTarget,
                bottom = cropTop + safeTarget
            )
        )
    }

    fun shouldUseTargetedElementCover(
        isTargetedCoverEnabled: Boolean,
        isFeedOrImageElementHit: Boolean,
        isExplicitDomainOrSearchUrl: Boolean,
        isIncognitoOrTamper: Boolean,
        isAlwaysPrivateBrowser: Boolean,
        isFullScreenOrPagerHit: Boolean = false,
        isDynamicVideoOrAdContext: Boolean = false
    ): Boolean {
        return isTargetedCoverEnabled &&
            isFeedOrImageElementHit &&
            !isExplicitDomainOrSearchUrl &&
            !isIncognitoOrTamper &&
            !isAlwaysPrivateBrowser &&
            !isFullScreenOrPagerHit &&
            !isDynamicVideoOrAdContext
    }
}
