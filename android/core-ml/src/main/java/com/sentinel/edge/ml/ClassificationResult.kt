package com.sentinel.edge.ml

/**
 * ClassificationResult
 * 
 * Encapsulates the dual-tensor output from MobileNetV3 NSFW backbone:
 * - Output 0: Softmax probabilities across 5 classes
 * - Output 1: 512-dimensional penultimate visual embedding
 */
data class ClassificationResult(
    val neutral: Float,
    val sexy: Float,
    val porn: Float,
    val hentai: Float,
    val drawings: Float,
    val embedding: FloatArray,
    val zone: InferenceZone,
    val inferenceTimeMs: Long
) {
    val maxNsfwScore: Float
        get() = maxOf(porn, hentai)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as ClassificationResult
        return embedding.contentEquals(other.embedding)
    }

    override fun hashCode(): Int {
        return embedding.contentHashCode()
    }
}

enum class InferenceZone {
    /** Safe content: No intervention needed */
    SAFE,

    /** Ambiguous zone: Requires k-NN vector memory inspection (Sexy > 0.60 or Porn in [0.40, 0.85]) */
    AMBIGUOUS,

    /** Immediate hard block: Porn or Hentai > 0.85 */
    HARD_BLOCK
}
