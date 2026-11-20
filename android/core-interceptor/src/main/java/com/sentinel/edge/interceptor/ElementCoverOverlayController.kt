package com.sentinel.edge.interceptor

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Manages targeted per-element Capybara Zen Cover overlays, including merge planning,
 * scroll-sync repositioning, and safe WindowManager teardown.
 */
internal class ElementCoverOverlayController(
    private val service: AccessibilityService,
    private val windowManager: WindowManager,
    private val mainHandler: Handler,
    private val isFullscreenOverlayShowing: () -> Boolean
) {

    private companion object {
        const val TAG = "CapyGuardCover"
    }

    private data class ActiveElementCover(
        val id: String,
        val view: View,
        val params: WindowManager.LayoutParams,
        val reason: String,
        val nodeRef: AccessibilityNodeInfo?,
        var lastBounds: CoverBounds
    )

    private val activeElementCovers = LinkedHashMap<String, ActiveElementCover>()

    fun hasActiveElementCovers(): Boolean = activeElementCovers.isNotEmpty()

    fun showElementCovers(covers: List<BlockOverlayManager.ElementCoverRequest>) {
        mainHandler.post {
            if (isFullscreenOverlayShowing()) return@post

            val (screenW, screenH) = getScreenDimensions()
            val minSizePx = OverlayStyleHelper.dp(service, ElementCoverLayout.MIN_ELEMENT_COVER_DP)
            val existingStates = activeElementCovers.values.map { buildExistingCoverState(it) }

            val plan = ElementCoverLayout.planElementCoverMerge(
                existing = existingStates,
                incoming = covers,
                screenWidth = screenW,
                screenHeight = screenH,
                minSizePx = minSizePx,
                maxCovers = ElementCoverLayout.MAX_ELEMENT_COVERS,
                idOf = { it.id },
                boundsOf = { req ->
                    CoverBounds(req.bounds.left, req.bounds.top, req.bounds.right, req.bounds.bottom)
                }
            )

            removeCovers(plan.removeIds)
            updateCoverBounds(plan.updateBounds)
            addIncomingCovers(plan.incomingToAdd)
        }
    }

    fun syncElementCoversOnScroll() {
        mainHandler.post {
            if (activeElementCovers.isEmpty()) return@post
            val (screenW, screenH) = getScreenDimensions()
            val minSizePx = OverlayStyleHelper.dp(service, ElementCoverLayout.MIN_ELEMENT_COVER_DP)
            val iterator = activeElementCovers.entries.iterator()
            while (iterator.hasNext()) {
                val cover = iterator.next().value
                val (refreshed, newBounds) = refreshNodeBounds(cover.nodeRef)
                val syncResult = ElementCoverLayout.evaluateScrollSync(
                    refreshed = refreshed,
                    newBounds = newBounds,
                    lastBounds = cover.lastBounds,
                    screenWidth = screenW,
                    screenHeight = screenH,
                    minSizePx = minSizePx
                )
                when (syncResult.action) {
                    ScrollSyncAction.REMOVE -> {
                        try {
                            windowManager.removeView(cover.view)
                        } catch (_: Exception) {
                        }
                        iterator.remove()
                    }
                    ScrollSyncAction.UPDATE -> {
                        val updated = syncResult.clampedBounds ?: continue
                        applyBoundsToParams(cover, updated)
                        try {
                            windowManager.updateViewLayout(cover.view, cover.params)
                            cover.lastBounds = updated
                        } catch (_: Exception) {
                        }
                    }
                    ScrollSyncAction.KEEP -> Unit
                }
            }
        }
    }

    fun dismissAllElementCovers() {
        mainHandler.post {
            dismissAllElementCoversImmediate()
        }
    }

    fun dismissAllElementCoversImmediate() {
        if (activeElementCovers.isEmpty()) return
        for (cover in activeElementCovers.values) {
            try {
                windowManager.removeView(cover.view)
            } catch (_: Exception) {
            }
        }
        activeElementCovers.clear()
    }

    private fun buildExistingCoverState(cover: ActiveElementCover): ElementCoverLayout.ExistingCoverState {
        val hasNodeRef = cover.nodeRef != null
        val (refreshed, newBounds) = refreshNodeBounds(cover.nodeRef)
        return ElementCoverLayout.ExistingCoverState(
            id = cover.id,
            hasNodeRef = hasNodeRef,
            refreshed = refreshed,
            newBounds = newBounds,
            lastBounds = cover.lastBounds
        )
    }

    private fun refreshNodeBounds(nodeRef: AccessibilityNodeInfo?): Pair<Boolean, CoverBounds?> {
        if (nodeRef == null) return false to null
        val refreshed = try {
            nodeRef.refresh()
        } catch (_: Throwable) {
            false
        }
        if (!refreshed) return false to null
        val bounds = try {
            val rect = Rect()
            nodeRef.getBoundsInScreen(rect)
            CoverBounds(rect.left, rect.top, rect.right, rect.bottom)
        } catch (_: Throwable) {
            null
        }
        return true to bounds
    }

    private fun removeCovers(ids: Collection<String>) {
        for (id in ids) {
            val removed = activeElementCovers.remove(id) ?: continue
            try {
                windowManager.removeView(removed.view)
            } catch (_: Exception) {
            }
        }
    }

    private fun updateCoverBounds(updates: Map<String, CoverBounds>) {
        for ((id, updated) in updates) {
            val cover = activeElementCovers[id] ?: continue
            applyBoundsToParams(cover, updated)
            try {
                windowManager.updateViewLayout(cover.view, cover.params)
                cover.lastBounds = updated
            } catch (_: Exception) {
                activeElementCovers.remove(id)
                try {
                    windowManager.removeView(cover.view)
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun addIncomingCovers(
        incoming: List<Pair<BlockOverlayManager.ElementCoverRequest, CoverBounds>>
    ) {
        for ((request, clamped) in incoming) {
            val view = ZenBlockOverlayViewFactory.createElementCoverView(service, clamped.width, clamped.height)
            val params = WindowManager.LayoutParams(
                clamped.width,
                clamped.height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = clamped.left
                y = clamped.top
            }

            try {
                windowManager.addView(view, params)
                activeElementCovers[request.id] = ActiveElementCover(
                    id = request.id,
                    view = view,
                    params = params,
                    reason = request.reason,
                    nodeRef = request.nodeRef,
                    lastBounds = clamped
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to attach element cover overlay for ${request.id}", e)
            }
        }
    }

    private fun applyBoundsToParams(cover: ActiveElementCover, bounds: CoverBounds) {
        cover.params.x = bounds.left
        cover.params.y = bounds.top
        cover.params.width = bounds.width
        cover.params.height = bounds.height
    }

    private fun getScreenDimensions(): Pair<Int, Int> {
        return try {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } catch (_: Throwable) {
            val metrics = service.resources.displayMetrics
            metrics.widthPixels to metrics.heightPixels
        }
    }
}
