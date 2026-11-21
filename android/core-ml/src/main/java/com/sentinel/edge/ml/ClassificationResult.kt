package com.sentinel.edge.ml

/**
 * ClassificationResult
 *
 * Encapsulates the hybrid visual evaluation output from [TFLiteEmbeddingEngine]:
 * - 5-class classification probabilities (`[Neutral, Sexy, Porn, Hentai, Drawings]`) from the
 *   single-tensor quantized MobileNetV2 NSFW TFLite model (`mobilenet_v3_nsfw_quant.tflite`),
 *   or optional custom dual-tensor model.
 * - Lazy 512-dimensional L2-normalized spatial YCbCr perceptual [embedding] computed on
 *   [InferenceZone.AMBIGUOUS] and [InferenceZone.HARD_BLOCK] frames (or extracted from Output 1
 *   when a custom 2-output model is used; empty on fast-gated [InferenceZone.SAFE] frames) to
 *   power the Room k-NN vector memory store.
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

    /** Ambiguous zone: Requires k-NN vector memory inspection (Sexy > 0.54 or Porn in [0.40, 0.85]) */
    AMBIGUOUS,

    /** Immediate hard block: Porn or Hentai > 0.85 */
    HARD_BLOCK
}
