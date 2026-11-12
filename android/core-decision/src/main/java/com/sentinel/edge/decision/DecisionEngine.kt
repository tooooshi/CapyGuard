package com.sentinel.edge.decision

import android.graphics.Bitmap
import android.util.Log
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.ml.ClassificationResult
import com.sentinel.edge.ml.InferenceZone
import com.sentinel.edge.ml.TFLiteEmbeddingEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.regex.Pattern

/**
 * DecisionEngine
 * 
 * Unified multi-tiered evaluation pipeline orchestrating:
 * 1. Fast-Path Text & URL Heuristics (< 1ms execution)
 * 2. TFLite Edge Inference (MobileNetV3 dual output: logits + 512-dim vector)
 * 3. On-Device k-NN Memory Store Cosine Similarity (> 0.88 threshold)
 * 
 * Maintains the LastInspectionContext to power the user feedback loop
 * (False Positive removal & True Positive reinforcement).
 */
class DecisionEngine(
    private val tfliteEngine: TFLiteEmbeddingEngine,
    private val vectorStore: VectorStoreRepository,
    private val customFilterManager: CustomFilterManager? = null
) {
    companion object {
        private const val TAG = "DecisionEngine"

        // URL & Text Fast-Path Patterns (compiled once)
        private val EXPLICIT_DOMAINS = Pattern.compile(
            """(?i)\b(pornhub|xvideos|xnxx|redtube|xhamster|onlyfans|chaturbate|erome|rule34|nhentai|spankbang|youporn|beeg)\.(com|net|org|xxx|tv|to|cc)\b"""
        )

        private val EXPLICIT_KEYWORDS = Pattern.compile(
            """(?i)\b(nsfw|hardcore|gangbang|hentai|pornography|fetish|milf|xxx|incest|erotic)\b"""
        )

        private val SOCIAL_NSFW_SUBPATHS = Pattern.compile(
            """(?i)(/r/nsfw|/r/gonewild|/r/realgirls|/r/porn|nsfw_sub|nsfw_content)"""
        )

        // Instagram & Facebook auto-generate accessibility contentDescription on ImageViews:
        // e.g., "Photo by X, may be an image of 1 person, bikini, swimwear, beach"
        val META_AI_REVEALING_ALT_TEXT: Pattern = Pattern.compile(
            """(?i)(may be an image of|photo by|image may contain)[^.\n]{0,120}\b(bikini|swimsuit|swimwear|lingerie|underwear|panties|thong|bra|cleavage|underboob|sideboob|topless|shirtless|boudoir)\b"""
        )

        // Revealing / Bikini / Thirst-Trap captions, hashtags, and bio bait on Social Media & Web
        val SOCIAL_REVEALING_TRIGGERS: Pattern = Pattern.compile(
            """(?i)(\b(bikini|swimsuit|swimwear|lingerie|underboob|sideboob|cleavage|thong|panties|boudoir|thirst\s*trap|thirsttrap|twerk|booty\s*pic|onlyfans\s*leak|fansly|camgirl|stripchat)\b|#bikini|#swimwear|#lingerie|#thirsttrap|#baddie|#cleavage|#booty|👙)"""
        )

        private val NIGHT_OWL_RISK_TERMS = Pattern.compile(
            """(?i)\b(thirst\s*trap|lingerie|bikini\s*haul|boudoir|onlyfans\s*leak|camgirl|stripchat|fansly|leaked\s*nudes|18\+|nsfw_twt|after\s*dark|uncensored|spicy\s*link|link\s*in\s*bio)\b"""
        )

        val SOCIAL_APP_PACKAGES = setOf(
            "com.instagram.android",
            "com.instagram.barcelona",
            "com.facebook.katana",
            "com.facebook.lite",
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.twitter.android",
            "com.reddit.frontpage",
            "com.snapchat.android",
            "com.pinterest"
        )
    }

    /**
     * Fast-Path Step: Evaluates visible text, accessibility alt-text, and URL nodes from AccessibilityNodeInfo.
     * Bypasses heavy screen capture when an obvious explicit domain, keyword, or Instagram/FB alt-text is present.
     */
    fun evaluateFastPath(textPayload: String, currentPackage: String): FastPathResult {
        if (textPayload.isBlank()) {
            return FastPathResult(isMatched = false)
        }

        val lowerPayload = textPayload.lowercase()
        val isSocialFeedShieldOn = customFilterManager?.isSocialFeedShieldEnabled() ?: true

        // 0. Check user-defined custom blocked terms first
        customFilterManager?.getCustomBlockedTerms()?.forEach { term ->
            if (term.isNotEmpty() && lowerPayload.contains(term)) {
                Log.w(TAG, "Custom blocklist term matched: $term ($currentPackage)")
                return FastPathResult(
                    isMatched = true,
                    reason = "Custom Block Rule: $term",
                    matchedKeyword = term
                )
            }
        }

        // 1. Check known explicit domains (never bypassed by whitelist)
        val domainMatcher = EXPLICIT_DOMAINS.matcher(textPayload)
        if (domainMatcher.find()) {
            val matched = domainMatcher.group()
            Log.w(TAG, "Fast-path domain violation detected: $matched ($currentPackage)")
            return FastPathResult(
                isMatched = true,
                reason = "Explicit Domain: $matched",
                matchedKeyword = matched
            )
        }

        // 2. Check social platform sub-paths (e.g. reddit nsfw subreddits)
        val subpathMatcher = SOCIAL_NSFW_SUBPATHS.matcher(textPayload)
        if (subpathMatcher.find()) {
            val matched = subpathMatcher.group()
            Log.w(TAG, "Fast-path social NSFW subpath matched: $matched")
            return FastPathResult(
                isMatched = true,
                reason = "Social NSFW Subpath: $matched",
                matchedKeyword = matched
            )
        }

        // Check if current page is on a user-whitelisted safe domain (avoids false positives on educational articles)
        val isWhitelistedDomain = customFilterManager?.getWhitelistedDomains()?.any { domain ->
            domain.isNotEmpty() && lowerPayload.contains(domain)
        } == true

        if (!isWhitelistedDomain) {
            // 3. Check high-confidence explicit terms
            val keywordMatcher = EXPLICIT_KEYWORDS.matcher(textPayload)
            if (keywordMatcher.find()) {
                val matched = keywordMatcher.group()
                Log.w(TAG, "Fast-path explicit keyword detected: $matched")
                return FastPathResult(
                    isMatched = true,
                    reason = "Explicit Keyword: $matched",
                    matchedKeyword = matched
                )
            }

            // 4. Social Feed Shield: Check Instagram / Facebook AI image alt-text & bikini/revealing triggers
            if (isSocialFeedShieldOn) {
                val altTextMatcher = META_AI_REVEALING_ALT_TEXT.matcher(textPayload)
                if (altTextMatcher.find()) {
                    val matched = altTextMatcher.group()
                    Log.w(TAG, "Social Feed Shield matched Meta/IG image alt-text: $matched")
                    return FastPathResult(
                        isMatched = true,
                        reason = "👙 Social Feed Shield (Image Alt-Text): '$matched'",
                        matchedKeyword = matched
                    )
                }

                val socialTriggerMatcher = SOCIAL_REVEALING_TRIGGERS.matcher(textPayload)
                if (socialTriggerMatcher.find()) {
                    val matched = socialTriggerMatcher.group()
                    Log.w(TAG, "Social Feed Shield matched revealing trigger: $matched ($currentPackage)")
                    return FastPathResult(
                        isMatched = true,
                        reason = "👙 Social Feed Shield: Revealing trigger '$matched' blocked",
                        matchedKeyword = matched
                    )
                }
            }

            // 5. Night Owl Zen Mode (11 PM - 6 AM): tighten late-night scrolling rules
            if (customFilterManager?.isNightWatchCurrentlyActive() == true) {
                val nightRiskMatcher = NIGHT_OWL_RISK_TERMS.matcher(textPayload)
                if (nightRiskMatcher.find()) {
                    val matched = nightRiskMatcher.group()
                    Log.w(TAG, "Night Owl Zen Mode intercepted late-night risk term: $matched")
                    return FastPathResult(
                        isMatched = true,
                        reason = "🌙 Night Owl Zen Guard (11 PM–6 AM): '$matched' blocked for restful sleep",
                        matchedKeyword = matched
                    )
                }
            }
        }

        return FastPathResult(isMatched = false)
    }

    /**
     * Visual & Vector Evaluation: Takes downscaled screen bitmap, runs TFLite dual-tensor
     * inference (or 512-dim spatial perceptual descriptor), and routes frames to on-device k-NN vector memory.
     */
    suspend fun evaluateScreenFrame(
        screenBitmap: Bitmap,
        sourcePackage: String,
        contextText: String = ""
    ): DecisionResult = withContext(Dispatchers.Default) {
        val startTime = System.currentTimeMillis()
        val isNightWatch = customFilterManager?.isNightWatchCurrentlyActive() == true
        val isSocialFeedShieldOn = customFilterManager?.isSocialFeedShieldEnabled() ?: true
        val isSocialApp = sourcePackage in SOCIAL_APP_PACKAGES

        // 1. Fast-Path Heuristic Check on any text visible in frame
        val fastPath = evaluateFastPath(contextText, sourcePackage)
        if (fastPath.isMatched) {
            val result = DecisionResult(
                shouldBlock = true,
                trigger = DecisionTrigger.FAST_PATH_TEXT,
                reason = fastPath.reason ?: "Prohibited content detected",
                classificationResult = null,
                similarityScore = 0f,
                evaluatedInMs = System.currentTimeMillis() - startTime,
                sourcePackage = sourcePackage,
                capturedEmbedding = null
            )
            updateLastBlockedContext(result)
            return@withContext result
        }

        // 2. TFLite Dual-Tensor Inference (or 512-dim Spatial Perceptual Descriptor)
        val classification = tfliteEngine.classifyFrame(screenBitmap)

        // Case A: Hard Block (Porn or Hentai > 0.85, or > 0.72 during Night Owl hours)
        val hardBlockThreshold = if (isNightWatch) 0.72f else 0.85f
        if (classification.zone == InferenceZone.HARD_BLOCK ||
            classification.porn > hardBlockThreshold ||
            classification.hentai > hardBlockThreshold
        ) {
            val dominantClass = if (classification.porn > classification.hentai) "Porn" else "Hentai"
            val score = maxOf(classification.porn, classification.hentai)
            val result = DecisionResult(
                shouldBlock = true,
                trigger = DecisionTrigger.TFLITE_HARD_BLOCK,
                reason = "Visual Model: $dominantClass confidence ${(score * 100).toInt()}%",
                classificationResult = classification,
                similarityScore = 0f,
                evaluatedInMs = System.currentTimeMillis() - startTime,
                sourcePackage = sourcePackage,
                capturedEmbedding = classification.embedding
            )
            updateLastBlockedContext(result)
            return@withContext result
        }

        // Case B: Safe Zone
        if (classification.zone == InferenceZone.SAFE) {
            return@withContext DecisionResult(
                shouldBlock = false,
                trigger = DecisionTrigger.NONE,
                reason = "Content Verified Safe (Neutral: ${(classification.neutral * 100).toInt()}%)",
                classificationResult = classification,
                similarityScore = 0f,
                evaluatedInMs = System.currentTimeMillis() - startTime,
                sourcePackage = sourcePackage,
                capturedEmbedding = classification.embedding
            )
        }

        // Case C: Ambiguous Zone -> Pass 512-dim embedding to local k-NN Vector Memory
        // Night Owl Zen Mode lowers similarity threshold from 0.88 to 0.82 for heightened protection
        val similarityThreshold = if (isNightWatch) 0.82f else 0.88f
        val memoryMatch = vectorStore.isKnownNsfwMatch(classification.embedding, threshold = similarityThreshold)

        if (memoryMatch.isMatch) {
            val result = DecisionResult(
                shouldBlock = true,
                trigger = DecisionTrigger.VECTOR_MEMORY_MATCH,
                reason = "Vector Memory Match: ${(memoryMatch.bestSimilarity * 100).toInt()}% similarity to learned pattern",
                classificationResult = classification,
                similarityScore = memoryMatch.bestSimilarity,
                evaluatedInMs = System.currentTimeMillis() - startTime,
                sourcePackage = sourcePackage,
                capturedEmbedding = classification.embedding,
                matchedVectorId = memoryMatch.matchedEntityId
            )
            updateLastBlockedContext(result)
            return@withContext result
        }

        // Case D: Social Feed Shield (Bikini / Lingerie / Revealing Body Skin-Cluster Detection)
        if (isSocialFeedShieldOn) {
            val revealingThreshold = if (isSocialApp) 0.62f else 0.68f
            if (classification.sexy >= revealingThreshold) {
                val appLabel = if (isSocialApp) "Instagram/Social Feed" else "Screen"
                val result = DecisionResult(
                    shouldBlock = true,
                    trigger = DecisionTrigger.TFLITE_HARD_BLOCK,
                    reason = "👙 Social Feed Shield ($appLabel): Revealing skin-cluster exposure (${(classification.sexy * 100).toInt()}%) paused",
                    classificationResult = classification,
                    similarityScore = memoryMatch.bestSimilarity,
                    evaluatedInMs = System.currentTimeMillis() - startTime,
                    sourcePackage = sourcePackage,
                    capturedEmbedding = classification.embedding
                )
                updateLastBlockedContext(result)
                return@withContext result
            }
        }

        // Case E: Night Owl Zen Mode: Also block high-skin-exposure visuals (> 68% Sexy score) late at night
        if (isNightWatch && classification.sexy > 0.68f) {
            val result = DecisionResult(
                shouldBlock = true,
                trigger = DecisionTrigger.TFLITE_HARD_BLOCK,
                reason = "🌙 Night Owl Zen Guard: High visual skin exposure (${(classification.sexy * 100).toInt()}%) paused during late-night hours",
                classificationResult = classification,
                similarityScore = memoryMatch.bestSimilarity,
                evaluatedInMs = System.currentTimeMillis() - startTime,
                sourcePackage = sourcePackage,
                capturedEmbedding = classification.embedding
            )
            updateLastBlockedContext(result)
            return@withContext result
        }

        // In ambiguous zone, but no memory vector matched > 0.88 -> Allow frame, but preserve context
        return@withContext DecisionResult(
            shouldBlock = false,
            trigger = DecisionTrigger.NONE,
            reason = "Ambiguous visual passed; highest vector memory similarity: ${"%.2f".format(memoryMatch.bestSimilarity)}",
            classificationResult = classification,
            similarityScore = memoryMatch.bestSimilarity,
            evaluatedInMs = System.currentTimeMillis() - startTime,
            sourcePackage = sourcePackage,
            capturedEmbedding = classification.embedding
        )
    }

    private fun updateLastBlockedContext(result: DecisionResult) {
        if (result.shouldBlock) {
            customFilterManager?.recordInterception()
            LastInspectionContext.set(
                LastBlockedItem(
                    timestamp = System.currentTimeMillis(),
                    trigger = result.trigger,
                    reason = result.reason,
                    sourcePackage = result.sourcePackage,
                    classification = result.classificationResult,
                    embedding = result.capturedEmbedding,
                    matchedVectorId = result.matchedVectorId,
                    similarityScore = result.similarityScore
                )
            )
        }
    }
}

enum class DecisionTrigger {
    NONE,
    FAST_PATH_TEXT,
    TFLITE_HARD_BLOCK,
    VECTOR_MEMORY_MATCH
}

data class FastPathResult(
    val isMatched: Boolean,
    val reason: String? = null,
    val matchedKeyword: String? = null
)

data class DecisionResult(
    val shouldBlock: Boolean,
    val trigger: DecisionTrigger,
    val reason: String,
    val classificationResult: ClassificationResult?,
    val similarityScore: Float,
    val evaluatedInMs: Long,
    val sourcePackage: String,
    val capturedEmbedding: FloatArray?,
    val matchedVectorId: Long? = null
)

data class LastBlockedItem(
    val timestamp: Long,
    val trigger: DecisionTrigger,
    val reason: String,
    val sourcePackage: String,
    val classification: ClassificationResult?,
    val embedding: FloatArray?,
    val matchedVectorId: Long?,
    val similarityScore: Float
)

/**
 * Singleton holder for the most recent block event.
 * Directly read and updated by the feedback UI dialogs and dashboard.
 */
object LastInspectionContext {
    private var lastBlocked: LastBlockedItem? = null

    @Synchronized
    fun set(item: LastBlockedItem) {
        lastBlocked = item
    }

    @Synchronized
    fun get(): LastBlockedItem? = lastBlocked

    @Synchronized
    fun clear() {
        lastBlocked = null
    }
}
