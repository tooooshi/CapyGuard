package com.sentinel.edge.interceptor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ElementCoverLayoutTest {

    @Test
    fun clampCoverBounds_clampsPartialAndFullyOffscreenRects() {
        val partial = ElementCoverLayout.clampCoverBounds(
            bounds = CoverBounds(-40, -20, 600, 1200),
            screenWidth = 1080,
            screenHeight = 2400
        )
        assertEquals(CoverBounds(0, 0, 600, 1200), partial)

        val rightBottomOverflow = ElementCoverLayout.clampCoverBounds(
            bounds = CoverBounds(900, 2200, 1300, 2600),
            screenWidth = 1080,
            screenHeight = 2400
        )
        assertEquals(CoverBounds(900, 2200, 1080, 2400), rightBottomOverflow)

        val fullyOffscreen = ElementCoverLayout.clampCoverBounds(
            bounds = CoverBounds(-300, -300, -10, -10),
            screenWidth = 1080,
            screenHeight = 2400
        )
        assertTrue(fullyOffscreen.isEmpty)
        assertEquals(0, fullyOffscreen.width)
        assertEquals(0, fullyOffscreen.height)
    }

    @Test
    fun filterAndCapElementCovers_filtersSmallRectsAndCapsAtMaxEight() {
        val candidates = (1..12).map { i ->
            val top = i * 150
            "item_$i" to CoverBounds(100, top, 500, top + 120)
        } + listOf(
            "too_narrow" to CoverBounds(10, 10, 100, 200),
            "too_short" to CoverBounds(10, 10, 300, 100)
        )

        val filtered = ElementCoverLayout.filterAndCapElementCovers(
            items = candidates,
            screenWidth = 1080,
            screenHeight = 2400,
            minSizePx = 144, // e.g., 48dp at 3x density
            maxCovers = ElementCoverLayout.MAX_ELEMENT_COVERS
        ) { it.second }

        // Each candidate has height 120 < 144, so let's test with minSizePx = 100
        assertEquals(0, filtered.size)

        val validFiltered = ElementCoverLayout.filterAndCapElementCovers(
            items = candidates,
            screenWidth = 1080,
            screenHeight = 2400,
            minSizePx = 100,
            maxCovers = ElementCoverLayout.MAX_ELEMENT_COVERS
        ) { it.second }

        assertEquals(ElementCoverLayout.MAX_ELEMENT_COVERS, validFiltered.size)
        assertEquals("item_1", validFiltered.first().first.first)
        assertEquals("item_8", validFiltered.last().first.first)
    }

    @Test
    fun shouldShowZenCoverPill_respectsMinimumHeightThreshold() {
        val minPillHeightPx = 300 // 100dp * 3
        assertFalse(ElementCoverLayout.shouldShowZenCoverPill(heightPx = 299, minPillHeightPx = minPillHeightPx))
        assertTrue(ElementCoverLayout.shouldShowZenCoverPill(heightPx = 300, minPillHeightPx = minPillHeightPx))
        assertTrue(ElementCoverLayout.shouldShowZenCoverPill(heightPx = 600, minPillHeightPx = minPillHeightPx))
    }

    @Test
    fun evaluateScrollSync_handlesRemoveKeepAndUpdateTransitions() {
        val last = CoverBounds(100, 400, 900, 1000)

        // 1. Stale node (refresh() == false) -> REMOVE
        val stale = ElementCoverLayout.evaluateScrollSync(
            refreshed = false,
            newBounds = last,
            lastBounds = last,
            screenWidth = 1080,
            screenHeight = 2400,
            minSizePx = 144
        )
        assertEquals(ScrollSyncAction.REMOVE, stale.action)
        assertNull(stale.clampedBounds)

        // 2. Scrolled offscreen / shrunk below minSizePx -> REMOVE
        val shrunk = ElementCoverLayout.evaluateScrollSync(
            refreshed = true,
            newBounds = CoverBounds(100, -500, 900, 80),
            lastBounds = last,
            screenWidth = 1080,
            screenHeight = 2400,
            minSizePx = 144
        )
        assertEquals(ScrollSyncAction.REMOVE, shrunk.action)

        // 3. Unchanged bounds -> KEEP
        val unchanged = ElementCoverLayout.evaluateScrollSync(
            refreshed = true,
            newBounds = last,
            lastBounds = last,
            screenWidth = 1080,
            screenHeight = 2400,
            minSizePx = 144
        )
        assertEquals(ScrollSyncAction.KEEP, unchanged.action)

        // 4. Moved bounds -> UPDATE with clamped coordinates
        val moved = ElementCoverLayout.evaluateScrollSync(
            refreshed = true,
            newBounds = CoverBounds(100, 250, 900, 850),
            lastBounds = last,
            screenWidth = 1080,
            screenHeight = 2400,
            minSizePx = 144
        )
        assertEquals(ScrollSyncAction.UPDATE, moved.action)
        assertEquals(CoverBounds(100, 250, 900, 850), moved.clampedBounds)
    }

    @Test
    fun selectInspectionRegions_deduplicatesOverlappingCandidatesAndCapsAtSix() {
        val candidates = listOf(
            "outer_post" to CoverBounds(40, 200, 1040, 1100),
            "nested_thumb" to CoverBounds(60, 220, 1020, 1080), // >90% overlap with outer_post -> deduplicated
            "card_2" to CoverBounds(40, 1150, 520, 1650),
            "card_3" to CoverBounds(560, 1150, 1040, 1650),
            "card_4" to CoverBounds(40, 1700, 520, 2200),
            "card_5" to CoverBounds(560, 1700, 1040, 2200),
            "card_6" to CoverBounds(40, 2210, 520, 2380),
            "card_7" to CoverBounds(560, 2210, 1040, 2380)
        )

        val regions = ElementCoverLayout.selectInspectionRegions(
            candidates = candidates,
            screenWidth = 1080,
            screenHeight = 2400,
            isBrowserOrWebView = false,
            minSizePx = 144,
            maxRegions = ElementCoverLayout.MAX_INSPECTION_REGIONS
        )

        assertEquals(6, regions.size)
        assertEquals("outer_post", regions[0].payload)
        assertFalse(regions.any { it.payload == "nested_thumb" })
        assertFalse(regions.any { it.isGridFallback })
    }

    @Test
    fun selectInspectionRegions_usesBrowserGridFallbackWithFullWidthBandsAndQuadrants() {
        // Tall portrait phone (height > width * 1.6) -> 2 full-width bands + 2x2 quadrants = 6 regions
        val portraitGrid = ElementCoverLayout.selectInspectionRegions<String>(
            candidates = emptyList(),
            screenWidth = 1080,
            screenHeight = 2400,
            isBrowserOrWebView = true,
            minSizePx = 144
        )
        assertEquals(6, portraitGrid.size)
        assertTrue(portraitGrid.all { it.isGridFallback })
        assertTrue(portraitGrid.any { it.bounds.width == 1080 })
        assertTrue(portraitGrid.all { it.bounds.top >= (2400 * 0.12f).toInt() })
        assertTrue(portraitGrid.all { it.bounds.bottom <= (2400 * 0.92f).toInt() })

        // Square/landscape tablet -> 1 full-width center band + 2x2 quadrants = 5 regions
        val tabletGrid = ElementCoverLayout.selectInspectionRegions<String>(
            candidates = emptyList(),
            screenWidth = 1600,
            screenHeight = 1200,
            isBrowserOrWebView = true,
            minSizePx = 144
        )
        assertEquals(5, tabletGrid.size)
        assertTrue(tabletGrid.all { it.isGridFallback })
        assertTrue(tabletGrid.any { it.bounds.width == 1600 })

        // Non-browser with empty candidates -> empty (caller uses single center crop)
        val nonBrowser = ElementCoverLayout.selectInspectionRegions<String>(
            candidates = emptyList(),
            screenWidth = 1080,
            screenHeight = 2400,
            isBrowserOrWebView = false,
            minSizePx = 144
        )
        assertTrue(nonBrowser.isEmpty())
    }

    @Test
    fun selectInspectionRegions_supplementsSmallAvatarCandidatesOnlyWhenEnabled() {
        val smallAvatar = "avatar" to CoverBounds(24, 400, 174, 550) // 150x150 (< 1080/4 = 270)
        val fallbackRegions = ElementCoverLayout.selectInspectionRegions(
            candidates = listOf(smallAvatar),
            screenWidth = 1080,
            screenHeight = 2400,
            isBrowserOrWebView = true,
            minSizePx = 144,
            supplementWithGridWhenSmallOnly = true
        )
        assertEquals(ElementCoverLayout.MAX_INSPECTION_REGIONS, fallbackRegions.size)
        assertTrue(fallbackRegions.all { it.isGridFallback })
        assertTrue(fallbackRegions.any { it.id == "grid_1_0" })
        assertTrue(fallbackRegions.any { it.id == "grid_1_1" })

        val photoBubble = "photo_bubble" to CoverBounds(100, 500, 800, 1200) // 700x700 (>= 270)
        val substantialOnly = ElementCoverLayout.selectInspectionRegions(
            candidates = listOf(smallAvatar, photoBubble),
            screenWidth = 1080,
            screenHeight = 2400,
            isBrowserOrWebView = true,
            minSizePx = 144,
            supplementWithGridWhenSmallOnly = true
        )
        assertEquals(2, substantialOnly.size)
        assertFalse(substantialOnly.any { it.isGridFallback })
    }

    @Test
    fun shouldUseTargetedElementCover_routesCorrectly() {
        // Normal social/YouTube/browser feed visual hit with targeted cover ON -> true
        assertTrue(
            ElementCoverLayout.shouldUseTargetedElementCover(
                isTargetedCoverEnabled = true,
                isFeedOrImageElementHit = true,
                isExplicitDomainOrSearchUrl = false,
                isIncognitoOrTamper = false,
                isAlwaysPrivateBrowser = false
            )
        )

        // Setting disabled -> fullscreen
        assertFalse(
            ElementCoverLayout.shouldUseTargetedElementCover(
                isTargetedCoverEnabled = false,
                isFeedOrImageElementHit = true,
                isExplicitDomainOrSearchUrl = false,
                isIncognitoOrTamper = false,
                isAlwaysPrivateBrowser = false
            )
        )

        // Explicit domain / suggestive search URL -> fullscreen
        assertFalse(
            ElementCoverLayout.shouldUseTargetedElementCover(
                isTargetedCoverEnabled = true,
                isFeedOrImageElementHit = true,
                isExplicitDomainOrSearchUrl = true,
                isIncognitoOrTamper = false,
                isAlwaysPrivateBrowser = false
            )
        )

        // Incognito or Settings Self-Defense -> fullscreen
        assertFalse(
            ElementCoverLayout.shouldUseTargetedElementCover(
                isTargetedCoverEnabled = true,
                isFeedOrImageElementHit = true,
                isExplicitDomainOrSearchUrl = false,
                isIncognitoOrTamper = true,
                isAlwaysPrivateBrowser = false
            )
        )

        // Always-private browser (Focus, Klar, DuckDuckGo, Tor) -> fullscreen
        assertFalse(
            ElementCoverLayout.shouldUseTargetedElementCover(
                isTargetedCoverEnabled = true,
                isFeedOrImageElementHit = true,
                isExplicitDomainOrSearchUrl = false,
                isIncognitoOrTamper = false,
                isAlwaysPrivateBrowser = true
            )
        )
    }

    @Test
    fun planElementCoverMerge_retainsValidCoversAndRemovesStaleStaticOrReplaced() {
        val existing = listOf(
            // Still valid, unmoved -> KEEP
            ElementCoverLayout.ExistingCoverState(
                id = "post_a",
                hasNodeRef = true,
                refreshed = true,
                newBounds = CoverBounds(40, 200, 1040, 700),
                lastBounds = CoverBounds(40, 200, 1040, 700)
            ),
            // Still valid, shifted -> UPDATE
            ElementCoverLayout.ExistingCoverState(
                id = "post_b",
                hasNodeRef = true,
                refreshed = true,
                newBounds = CoverBounds(40, 600, 1040, 1100),
                lastBounds = CoverBounds(40, 750, 1040, 1250)
            ),
            // Static browser-grid cover (no nodeRef) -> REMOVE
            ElementCoverLayout.ExistingCoverState(
                id = "grid_0_0",
                hasNodeRef = false,
                refreshed = false,
                newBounds = null,
                lastBounds = CoverBounds(0, 300, 540, 900)
            ),
            // Stale node (refresh() == false) -> REMOVE
            ElementCoverLayout.ExistingCoverState(
                id = "stale_post",
                hasNodeRef = true,
                refreshed = false,
                newBounds = null,
                lastBounds = CoverBounds(40, 1200, 1040, 1700)
            ),
            // Scrolled offscreen / too small -> REMOVE
            ElementCoverLayout.ExistingCoverState(
                id = "offscreen_post",
                hasNodeRef = true,
                refreshed = true,
                newBounds = CoverBounds(40, -500, 1040, 80),
                lastBounds = CoverBounds(40, 100, 1040, 600)
            ),
            // Replaced by incoming with same ID -> REMOVE old, ADD incoming
            ElementCoverLayout.ExistingCoverState(
                id = "post_c",
                hasNodeRef = true,
                refreshed = true,
                newBounds = CoverBounds(40, 1300, 1040, 1800),
                lastBounds = CoverBounds(40, 1300, 1040, 1800)
            )
        )

        val incoming = listOf(
            "post_c" to CoverBounds(40, 1250, 1040, 1750),
            "post_d" to CoverBounds(40, 1800, 1040, 2300)
        )

        val plan = ElementCoverLayout.planElementCoverMerge(
            existing = existing,
            incoming = incoming,
            screenWidth = 1080,
            screenHeight = 2400,
            minSizePx = 144,
            maxCovers = ElementCoverLayout.MAX_ELEMENT_COVERS,
            idOf = { it.first },
            boundsOf = { it.second }
        )

        assertEquals(listOf("post_a", "post_b"), plan.retainedIds)
        assertEquals(
            setOf("grid_0_0", "stale_post", "offscreen_post", "post_c"),
            plan.removeIds.toSet()
        )
        assertEquals(
            mapOf("post_b" to CoverBounds(40, 600, 1040, 1100)),
            plan.updateBounds
        )
        assertEquals(listOf("post_c", "post_d"), plan.incomingToAdd.map { it.first.first })
    }

    @Test
    fun planElementCoverMerge_evictsOldestCoversBeyondMaxEight() {
        val existing = (1..6).map { i ->
            val bounds = CoverBounds(40, i * 200, 1040, i * 200 + 180)
            ElementCoverLayout.ExistingCoverState(
                id = "old_$i",
                hasNodeRef = true,
                refreshed = true,
                newBounds = bounds,
                lastBounds = bounds
            )
        }
        val incoming = (1..4).map { i ->
            "new_$i" to CoverBounds(40, 1400 + i * 200, 1040, 1580 + i * 200)
        }

        val plan = ElementCoverLayout.planElementCoverMerge(
            existing = existing,
            incoming = incoming,
            screenWidth = 1080,
            screenHeight = 2400,
            minSizePx = 144,
            maxCovers = ElementCoverLayout.MAX_ELEMENT_COVERS,
            idOf = { it.first },
            boundsOf = { it.second }
        )

        // 6 existing + 4 incoming = 10 -> evict 2 oldest (old_1, old_2), retain 4 (old_3..old_6) + 4 new = 8
        assertEquals(listOf("old_1", "old_2"), plan.removeIds)
        assertEquals(listOf("old_3", "old_4", "old_5", "old_6"), plan.retainedIds)
        assertEquals(4, plan.incomingToAdd.size)
        assertEquals(
            ElementCoverLayout.MAX_ELEMENT_COVERS,
            plan.retainedIds.size + plan.incomingToAdd.size
        )
    }

    @Test
    fun isVerticalPagerCover_identifiesTallVideoPagersAndRejectsStandardFeedCards() {
        val screenW = 1080
        val screenH = 2400

        // Fullscreen YouTube Short (0, 0, 1080, 2400) -> height 2400 >= 1320 (55%)
        val fullShort = CoverBounds(0, 0, screenW, screenH)
        assertTrue(ElementCoverLayout.isVerticalPagerCover(fullShort, screenW, screenH))

        // Short with system bars / letterboxing (height 1800) -> true
        val tallReel = CoverBounds(0, 120, screenW, 1920)
        assertTrue(ElementCoverLayout.isVerticalPagerCover(tallReel, screenW, screenH))

        // Standard 16:9 feed video or post thumbnail (height 607) -> false
        val standardFeedPost = CoverBounds(0, 200, screenW, 807)
        assertFalse(ElementCoverLayout.isVerticalPagerCover(standardFeedPost, screenW, screenH))

        // Zero / negative screen dimensions -> false
        assertFalse(ElementCoverLayout.isVerticalPagerCover(fullShort, 0, 0))
    }

    @Test
    fun evaluateScrollSync_evictsVerticalPagerCoverWhenBoundsUnchangedOnScroll() {
        val screenW = 1080
        val screenH = 2400
        val shortBounds = CoverBounds(0, 0, screenW, screenH)

        // When scrolling to next short, container bounds remain identical -> evict so next short is clean & re-evaluated
        val result = ElementCoverLayout.evaluateScrollSync(
            refreshed = true,
            newBounds = shortBounds,
            lastBounds = shortBounds,
            screenWidth = screenW,
            screenHeight = screenH,
            minSizePx = 144
        )
        assertEquals(ScrollSyncAction.REMOVE, result.action)
        assertNull(result.clampedBounds)

        // Contrast with a smaller standard feed card with unchanged bounds -> keep
        val standardBounds = CoverBounds(40, 200, 1040, 800)
        val standardResult = ElementCoverLayout.evaluateScrollSync(
            refreshed = true,
            newBounds = standardBounds,
            lastBounds = standardBounds,
            screenWidth = screenW,
            screenHeight = screenH,
            minSizePx = 144
        )
        assertEquals(ScrollSyncAction.KEEP, standardResult.action)
        assertEquals(standardBounds, standardResult.clampedBounds)
    }

    @Test
    fun computeAspectPreservingViewportPlan_preservesAspectRatioWithoutSquashing() {
        // 9:20 portrait screenshot (e.g. YouTube Shorts 456x1024) with portrait chrome crop
        val portraitPlan = ElementCoverLayout.computeAspectPreservingViewportPlan(
            srcWidth = 456,
            srcHeight = 1024,
            targetSize = 224,
            cropPortraitChrome = true
        )
        assertEquals(224, portraitPlan.scaledWidth)
        assertEquals(503, portraitPlan.scaledHeight) // round(1024 * 224 / 456) = 503 -> zero aspect distortion
        assertEquals(224, portraitPlan.cropBounds.width)
        assertEquals(224, portraitPlan.cropBounds.height)
        assertEquals(0, portraitPlan.cropBounds.left)
        // Center of [12%, 90%] = 51% of 503 = 256 -> cropTop = 256 - 112 = 144
        assertEquals(144, portraitPlan.cropBounds.top)
        assertEquals(368, portraitPlan.cropBounds.bottom)

        // Tall 1080x2400 full center crop (no chrome bias)
        val fullPortraitPlan = ElementCoverLayout.computeAspectPreservingViewportPlan(
            srcWidth = 1080,
            srcHeight = 2400,
            targetSize = 224,
            cropPortraitChrome = false
        )
        assertEquals(224, fullPortraitPlan.scaledWidth)
        assertEquals(498, fullPortraitPlan.scaledHeight)
        assertEquals(224, fullPortraitPlan.cropBounds.width)
        assertEquals(224, fullPortraitPlan.cropBounds.height)
        assertEquals((498 - 224) / 2, fullPortraitPlan.cropBounds.top)

        // Landscape 2400x1080 -> scales height to 224, width to 498, center-crops 224x224
        val landscapePlan = ElementCoverLayout.computeAspectPreservingViewportPlan(
            srcWidth = 2400,
            srcHeight = 1080,
            targetSize = 224,
            cropPortraitChrome = true
        )
        assertEquals(498, landscapePlan.scaledWidth)
        assertEquals(224, landscapePlan.scaledHeight)
        assertEquals(224, landscapePlan.cropBounds.width)
        assertEquals(224, landscapePlan.cropBounds.height)
        assertEquals((498 - 224) / 2, landscapePlan.cropBounds.left)
        assertEquals(0, landscapePlan.cropBounds.top)

        // Square 500x500 -> exact 224x224
        val squarePlan = ElementCoverLayout.computeAspectPreservingViewportPlan(
            srcWidth = 500,
            srcHeight = 500,
            targetSize = 224,
            cropPortraitChrome = true
        )
        assertEquals(224, squarePlan.scaledWidth)
        assertEquals(224, squarePlan.scaledHeight)
        assertEquals(CoverBounds(0, 0, 224, 224), squarePlan.cropBounds)
    }

    @Test
    fun shouldUseTargetedElementCover_routesFullscreenPagersAndDynamicVideoAdsToFullscreenOverlay() {
        assertFalse(
            ElementCoverLayout.shouldUseTargetedElementCover(
                isTargetedCoverEnabled = true,
                isFeedOrImageElementHit = true,
                isExplicitDomainOrSearchUrl = false,
                isIncognitoOrTamper = false,
                isAlwaysPrivateBrowser = false,
                isFullScreenOrPagerHit = true,
                isDynamicVideoOrAdContext = false
            )
        )
        assertFalse(
            ElementCoverLayout.shouldUseTargetedElementCover(
                isTargetedCoverEnabled = true,
                isFeedOrImageElementHit = true,
                isExplicitDomainOrSearchUrl = false,
                isIncognitoOrTamper = false,
                isAlwaysPrivateBrowser = false,
                isFullScreenOrPagerHit = false,
                isDynamicVideoOrAdContext = true
            )
        )
    }
}
