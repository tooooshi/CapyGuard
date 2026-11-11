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
    }

    /**
     * Fast-Path Step: Evaluates visible text and URL nodes from AccessibilityNodeInfo.
     * Bypasses heavy screen capture when an obvious explicit domain or keyword is present.
     */
    fun evaluateFastPath(textPayload: String, currentPackage: String): FastPathResult {
        if (textPayload.isBlank()) {
            return FastPathResult(isMatched = false)
        }

        val lowerPayload = textPayload.lowercase()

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
        }

        return FastPathResult(isMatched = false)
    }

    /**
     * Visual & Vector Evaluation: Takes downscaled screen bitmap, runs TFLite dual-tensor
     * inference, and routes ambiguous frames to on-device k-NN vector memory.
     */
    suspend fun evaluateScreenFrame(
        screenBitmap: Bitmap,
        sourcePackage: String,
        contextText: String = ""
    ): DecisionResult = withContext(Dispatchers.Default) {
        val startTime = System.currentTimeMillis()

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

        // 2. TFLite Dual-Tensor Inference
        val classification = tfliteEngine.classifyFrame(screenBitmap)

        // Case A: Hard Block (Porn or Hentai > 0.85)
        if (classification.zone == InferenceZone.HARD_BLOCK) {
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

        // Case C: Ambiguous Zone (Sexy > 0.60 or Porn in [0.40, 0.85])
        // Pass 512-dim embedding to local k-NN Vector Memory
        val memoryMatch = vectorStore.isKnownNsfwMatch(classification.embedding, threshold = 0.88f)

        if (memoryMatch.isMatch) {
            val result = DecisionResult(
                shouldBlock = true,
                trigger = DecisionTrigger.VECTOR_MEMORY_MATCH,
                reason = "Vector Memory Match: ${(memoryMatch.bestSimilarity * 100).toInt()}% similarity to known blocked pattern",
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
