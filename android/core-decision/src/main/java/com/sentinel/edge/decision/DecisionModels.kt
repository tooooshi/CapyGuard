package com.sentinel.edge.decision

import com.sentinel.edge.ml.ClassificationResult
import com.sentinel.edge.ml.InferenceZone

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

data class ParityDecisionOutcome(
    val shouldBlock: Boolean,
    val zone: InferenceZone,
    val trigger: DecisionTrigger,
    val similarityScore: Float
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
    val matchedVectorId: Long? = null,
    val urlOrDomain: String? = null,
    val matchedSnippet: String? = null
)

data class LastBlockedItem(
    val timestamp: Long,
    val trigger: DecisionTrigger,
    val reason: String,
    val sourcePackage: String,
    val classification: ClassificationResult?,
    val embedding: FloatArray?,
    val matchedVectorId: Long?,
    val similarityScore: Float,
    val urlOrDomain: String? = null,
    val matchedSnippet: String? = null,
    val appLabel: String? = null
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
