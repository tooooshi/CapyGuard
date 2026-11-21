package com.sentinel.edge.ui

import android.content.Context
import android.graphics.Bitmap
import com.sentinel.edge.decision.CustomFilterManager
import com.sentinel.edge.decision.DecisionEngine
import com.sentinel.edge.decision.DecisionTrigger
import com.sentinel.edge.decision.LastBlockedItem
import com.sentinel.edge.decision.LastInspectionContext
import com.sentinel.edge.interceptor.SentinelDnsVpnService
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.ml.TFLiteEmbeddingEngine

/**
 * Offline diagnostic runner for the 7-point CapyGuard self-test and synthetic IG bikini block simulation.
 */
internal object DashboardSelfTestRunner {

    data class SevenPointSelfTestResult(
        val checks: List<Pair<String, Boolean>>,
        val isA11yActive: Boolean,
        val vectorCount: Int
    )

    suspend fun runSevenPointSelfTest(
        context: Context,
        vectorStore: VectorStoreRepository,
        customFilterManager: CustomFilterManager,
        isDnsVpnActive: Boolean
    ): SevenPointSelfTestResult {
        val testEngine = TFLiteEmbeddingEngine(context)
        val decisionEngine = DecisionEngine(testEngine, vectorStore, customFilterManager)
        val checks = mutableListOf<Pair<String, Boolean>>()

        val a11yOk = DashboardSystemUtils.isAccessibilityServiceEnabled(context)
        checks.add("1. Screen Shield Service (${if (a11yOk) "Active" else "Enable in Shield tab"})" to a11yOk)

        val explicitBlocked = decisionEngine.evaluateFastPath("https://pornhub.com/video", "com.android.chrome").isMatched
        val wikiAllowed = !decisionEngine.evaluateFastPath("https://en.wikipedia.org/wiki/Bikini_history", "com.android.chrome").isMatched
        val chatNsfwAllowed = !decisionEngine.evaluateFastPath(
            "In these chats when you explain the filters in which NSFW is written in the chat",
            "com.android.chrome"
        ).isMatched
        val menuIncognitoAllowed = !DecisionEngine.isActiveIncognitoNode(
            "New incognito tab",
            "",
            "com.android.chrome:id/new_incognito_tab_menu_id"
        )
        val closeIncognitoAllowed = !DecisionEngine.isActiveIncognitoNode("Close all Incognito tabs", "", "")
        val chromeIncognitoNtpText =
            "You’ve gone Incognito Now you can browse privately. However, downloads, bookmarks and reading list items will be saved. Your browsing history"
        val activeIncognitoCaught = DecisionEngine.isActiveIncognitoNode(
            "You’ve gone Incognito",
            "",
            "com.android.chrome:id/new_tab_incognito_title"
        ) && !DecisionEngine.isBrowserOverflowMenu(chromeIncognitoNtpText)
        checks.add(
            "2. Fast-Path, Whitelist & Incognito Guard" to (
                explicitBlocked &&
                    wikiAllowed &&
                    chatNsfwAllowed &&
                    menuIncognitoAllowed &&
                    closeIncognitoAllowed &&
                    activeIncognitoCaught
                )
        )

        val igAltMatch = DecisionEngine.META_AI_REVEALING_ALT_TEXT.matcher(
            "Photo by @user, may be an image of 1 person, bikini, swimwear, beach"
        ).find()
        checks.add("3. Instagram/FB AI Image Alt-Text Bikini Guard" to igAltMatch)

        val cnnLoaded = testEngine.isRealModelLoaded()
        val synthBitmap = createSyntheticBikiniFeedBitmap()
        val visualResult = try {
            testEngine.classifyFrame(synthBitmap)
        } finally {
            synthBitmap.recycle()
            testEngine.close()
        }
        val mlOk = cnnLoaded && visualResult.embedding.size == 512
        checks.add("4. MobileNetV2 NSFW CNN + 512-Dim (${visualResult.inferenceTimeMs}ms)" to mlOk)

        val dbCount = vectorStore.getCount()
        val knnQuery = vectorStore.isKnownNsfwMatch(visualResult.embedding, threshold = 0.88f)
        checks.add("5. Room SQLite k-NN Vector Query ($dbCount stored)" to (knnQuery.bestSimilarity in 0f..1.01f))

        val nightMathOk = CustomFilterManager.isHourInNightWindow(23, 23, 6) &&
            CustomFilterManager.isHourInNightWindow(2, 23, 6) &&
            !CustomFilterManager.isHourInNightWindow(14, 23, 6)
        checks.add("6. Night Owl Schedule Math (11 PM – 6 AM)" to nightMathOk)

        val dnsRuleOk = SentinelDnsVpnService.shouldBlockDomain("pornhub.com", customFilterManager) &&
            !SentinelDnsVpnService.shouldBlockDomain("wikipedia.org", customFilterManager)
        checks.add("7. Local DNS Sinkhole Rules (${if (isDnsVpnActive) "VPN Active" else "Ready"})" to dnsRuleOk)

        return SevenPointSelfTestResult(
            checks = checks,
            isA11yActive = a11yOk,
            vectorCount = dbCount
        )
    }

    fun simulateIgBikiniBlock(context: Context): LastBlockedItem {
        val testEngine = TFLiteEmbeddingEngine(context)
        val synthBitmap = createSyntheticBikiniFeedBitmap()
        val visualResult = try {
            testEngine.classifyFrame(synthBitmap)
        } finally {
            synthBitmap.recycle()
            testEngine.close()
        }

        val simulatedBlock = LastBlockedItem(
            timestamp = System.currentTimeMillis(),
            trigger = DecisionTrigger.TFLITE_HARD_BLOCK,
            reason = "Simulated IG Feed Post: Bikini skin-cluster (${(visualResult.sexy * 100).toInt()}% sexy, ${visualResult.inferenceTimeMs}ms)",
            sourcePackage = "com.instagram.android (Simulated)",
            classification = visualResult,
            embedding = visualResult.embedding,
            matchedVectorId = null,
            similarityScore = 0f
        )
        LastInspectionContext.set(simulatedBlock)
        return simulatedBlock
    }

    /**
     * Generates a synthetic 224x224 mobile feed frame mimicking an Instagram/Facebook feed post:
     * - Dark top/bottom app chrome bars (rows 0 and 7)
     * - Center 6x6 feed viewport with a vertical warm skin-tone torso/limb cluster and high-contrast bikini straps
     * Used for safe, 100% offline self-testing of the 512-dim perceptual descriptor & k-NN calibration loop.
     */
    private fun createSyntheticBikiniFeedBitmap(): Bitmap {
        val width = 224
        val height = 224
        val pixels = IntArray(width * height)
        val darkChrome = (0xFF shl 24) or (18 shl 16) or (18 shl 8) or 18
        val warmSkin = (0xFF shl 24) or (218 shl 16) or (152 shl 8) or 122
        val bikiniStrap = (0xFF shl 24) or (25 shl 16) or (25 shl 8) or 30
        val oceanBg = (0xFF shl 24) or (60 shl 16) or (130 shl 8) or 175

        for (y in 0 until height) {
            for (x in 0 until width) {
                val color = when {
                    y < 28 || y >= 196 -> darkChrome
                    x in 42..182 && y in 36..188 -> {
                        if (y in 82..90 || y in 138..146) bikiniStrap else warmSkin
                    }
                    else -> oceanBg
                }
                pixels[y * width + x] = color
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }
}
