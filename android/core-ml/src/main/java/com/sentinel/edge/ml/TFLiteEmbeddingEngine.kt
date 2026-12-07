package com.sentinel.edge.ml

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.GpuDelegate
import org.tensorflow.lite.nnapi.NnApiDelegate
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

internal const val SAFE_DHASH_RING_SIZE = 32
internal const val DEFAULT_DHASH_HAMMING_DISTANCE = 1

internal class SafeDHashRingBuffer(
    private val capacity: Int = SAFE_DHASH_RING_SIZE
) {
    init {
        require(capacity > 0) { "SafeDHashRingBuffer capacity must be positive" }
    }

    private val entries = LongArray(capacity)
    private var writeIndex = 0
    private var count = 0

    fun size(): Int = count

    fun containsSimilar(
        dHash: Long,
        maxHammingDistance: Int = DEFAULT_DHASH_HAMMING_DISTANCE
    ): Boolean {
        for (i in 0 until count) {
            if (java.lang.Long.bitCount(dHash xor entries[i]) <= maxHammingDistance) {
                return true
            }
        }
        return false
    }

    fun record(dHash: Long) {
        entries[writeIndex] = dHash
        writeIndex = (writeIndex + 1) % capacity
        if (count < capacity) {
            count++
        }
    }

    fun clear() {
        entries.fill(0L)
        writeIndex = 0
        count = 0
    }
}

/**
 * TFLiteEmbeddingEngine
 *
 * Production-grade hybrid edge inference engine combining:
 * - **Single-tensor TFLite model:** GantMan's quantized MobileNetV2 NSFW weights
 *   (`mobilenet_v3_nsfw_quant.tflite`, executed on 2-thread XNNPACK CPU) outputting 5-class
 *   probabilities (`[Neutral, Sexy, Porn, Hentai, Drawings]`), plus optional dual-tensor support
 *   if a custom 2-output model is ever dropped in.
 * - **Lazy 512-dim L2-normalized spatial YCbCr perceptual embedding:** Computed only on
 *   `AMBIGUOUS` or `HARD_BLOCK` frames (skipped on `SAFE` live frames) to power the Room k-NN
 *   vector memory store, and used as a 100% on-device heuristic fallback if the TFLite asset is absent.
 *
 * Features:
 * - 4-stage visual funnel: 64-bit dHash frame-diff gate -> coarse skin/color activity pre-filter ->
 *   TFLite 5-class CNN inference -> lazy 512-dim YCbCr descriptor extraction.
 * - Zero GC allocation hot path: reuses pre-allocated DirectByteBuffers and pixel arrays.
 * - Battery-optimized 2-thread XNNPACK CPU execution (avoids persistent background GPU context drain).
 */
class TFLiteEmbeddingEngine(
    private val context: Context,
    private val modelAssetName: String = "mobilenet_v3_nsfw_quant.tflite"
) : AutoCloseable {

    companion object {
        private const val TAG = "TFLiteEmbeddingEngine"
        const val INPUT_WIDTH = 224
        const val INPUT_HEIGHT = 224
        const val CHANNELS = 3
        const val EMBEDDING_DIM = 512
        const val NUM_CLASSES = 5

        // Decision Thresholds
        const val THRESHOLD_HARD_BLOCK = 0.85f
        const val THRESHOLD_AMBIGUOUS_SEXY = 0.54f
        const val THRESHOLD_AMBIGUOUS_PORN_MIN = 0.40f
    }

    private var interpreter: Interpreter? = null
    private var gpuDelegate: GpuDelegate? = null
    private var nnApiDelegate: NnApiDelegate? = null

    // Pre-allocated ByteBuffers to eliminate Garbage Collection churn during screen inspection
    private val inputBuffer: ByteBuffer = ByteBuffer.allocateDirect(
        1 * INPUT_WIDTH * INPUT_HEIGHT * CHANNELS * 4
    ).apply {
        order(ByteOrder.nativeOrder())
    }

    // Pre-allocated outputs for single-tensor 5-class probabilities (plus optional 2nd tensor if a custom dual-output model is loaded)
    private val logitsOutput = Array(1) { FloatArray(NUM_CLASSES) }
    private val embeddingsOutput = Array(1) { FloatArray(EMBEDDING_DIM) }
    private val emptySafeEmbedding = FloatArray(0)
    private val outputMap = HashMap<Int, Any>()

    private val intValues = IntArray(INPUT_WIDTH * INPUT_HEIGHT)
    private var scaledBitmapBuffer: Bitmap? = null
    private val safeDHashRing = SafeDHashRingBuffer(SAFE_DHASH_RING_SIZE)

    @Synchronized
    internal fun isSafeDHashCached(dHash: Long): Boolean = safeDHashRing.containsSimilar(dHash)

    @Synchronized
    internal fun recordSafeDHash(dHash: Long) = safeDHashRing.record(dHash)

    @Synchronized
    internal fun clearSafeDHashCache() = safeDHashRing.clear()

    init {
        initializeInterpreter()
        outputMap[0] = logitsOutput
        outputMap[1] = embeddingsOutput
    }

    private fun initializeInterpreter() {
        val modelBuffer = try {
            loadModelFile(modelAssetName)
        } catch (t: Throwable) {
            Log.w(TAG, "TFLite model asset '$modelAssetName' not available: ${t.message}. Running in heuristic fallback mode.")
            null
        } ?: return

        // Prefer 2-thread XNNPACK CPU in always-on AccessibilityService to avoid holding a persistent
        // background GPU context (which prevents mobile GPU deep sleep states and drains battery).
        try {
            val xnnpackOptions = Interpreter.Options().apply {
                setNumThreads(2)
                setUseXNNPACK(true)
            }
            interpreter = Interpreter(modelBuffer, xnnpackOptions)
            Log.i(TAG, "TFLite initialized with battery-optimized XNNPACK CPU (2 threads).")
            return
        } catch (t: Throwable) {
            Log.w(TAG, "XNNPACK CPU init failed; falling back to standard CPU: ${t.message}")
        }

        // Standard CPU Interpreter fallback
        try {
            val cpuOptions = Interpreter.Options().apply {
                setNumThreads(2)
            }
            interpreter = Interpreter(modelBuffer, cpuOptions)
            Log.i(TAG, "TFLite initialized on CPU fallback.")
        } catch (t: Throwable) {
            Log.e(TAG, "TFLite CPU initialization failed; using 512-dim perceptual descriptor fallback.", t)
            interpreter = null
        }
    }

    private fun loadModelFile(assetName: String): ByteBuffer {
        val fileDescriptor: AssetFileDescriptor = context.assets.openFd(assetName)
        val inputStream = FileInputStream(fileDescriptor.fileDescriptor)
        val fileChannel = inputStream.channel
        val startOffset = fileDescriptor.startOffset
        val declaredLength = fileDescriptor.declaredLength
        return fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength)
    }

    fun isRealModelLoaded(): Boolean = interpreter != null

    /**
     * Executes edge inference on downscaled screen bitmap buffer.
     * When [allowFastGate] is true (live screen frames), applies:
     * 1. 64-bit Perceptual dHash Frame-Diff Gate (< 0.05ms): skips TFLite if screen hasn't visually changed.
     * 2. Coarse Skin/Color Pre-Filter Gate (< 0.15ms): skips TFLite on pure text/dark-mode UI screens.
     * 3. Lazy 512-dim Embedding Extraction: skips the 50,176-pixel YCbCr descriptor loop when frame is SAFE.
     */
    @Synchronized
    fun classifyFrame(
        screenBitmap: Bitmap,
        allowFastGate: Boolean = false,
        useDHashCache: Boolean = true
    ): ClassificationResult {
        val startTime = SystemClock.elapsedRealtime()

        // 1. Resize or reuse bitmap downscale buffer
        val resized = prepareScaledBitmap(screenBitmap)
        resized.getPixels(intValues, 0, INPUT_WIDTH, 0, 0, INPUT_WIDTH, INPUT_HEIGHT)

        // 2. Gate 3A: 64-bit Perceptual dHash Frame-Diff Check (< 0.05ms) across 32-entry ring buffer
        val currentDHash = if (allowFastGate && useDHashCache) computeFastDHash64() else 0L
        if (allowFastGate && useDHashCache && isSafeDHashCached(currentDHash)) {
            return ClassificationResult(
                neutral = 0.98f,
                sexy = 0.01f,
                porn = 0.0f,
                hentai = 0.0f,
                drawings = 0.01f,
                embedding = emptySafeEmbedding,
                zone = InferenceZone.SAFE,
                inferenceTimeMs = SystemClock.elapsedRealtime() - startTime
            )
        }

        // 3. Preprocess pixels into normalized [0, 1] float input tensor & compute coarse visual activity ratio
        val visualActivityRatio = preprocessPixelsAndMeasureSkinOrColor()

        // Gate 3B: Skip heavy CNN inference if screen is pure text / dark UI (< 1.5% skin or vibrant media pixels)
        if (allowFastGate && visualActivityRatio < 0.015f) {
            if (useDHashCache) {
                recordSafeDHash(currentDHash)
            }
            return ClassificationResult(
                neutral = 0.99f,
                sexy = 0.005f,
                porn = 0.0f,
                hentai = 0.0f,
                drawings = 0.005f,
                embedding = emptySafeEmbedding,
                zone = InferenceZone.SAFE,
                inferenceTimeMs = SystemClock.elapsedRealtime() - startTime
            )
        }

        // 4. Clear output arrays
        logitsOutput[0].fill(0f)
        embeddingsOutput[0].fill(0f)

        // 5. Run TFLite CNN inference (or fall back to 512-dim spatial perceptual descriptor)
        val tflite = interpreter ?: return computePerceptualClassification(resized, startTime)

        val neutral: Float
        val sexy: Float
        val porn: Float
        val hentai: Float
        val drawings: Float
        val zone: InferenceZone
        val embeddingVector: FloatArray

        try {
            if (tflite.outputTensorCount >= 2) {
                val inputs = arrayOf<Any>(inputBuffer)
                tflite.runForMultipleInputsOutputs(inputs, outputMap)
                val probs = logitsOutput[0]
                neutral = probs[0]
                sexy = probs[1]
                porn = probs[2]
                hentai = probs[3]
                drawings = probs[4]
                zone = evaluateThresholdZone(porn = porn, hentai = hentai, sexy = sexy)
                embeddingVector = embeddingsOutput[0].clone()
                normalizeVectorInPlace(embeddingVector)
            } else {
                // Single-output MobileNetV2 NSFW model (GantMan/nsfw_model):
                // Class order from class_labels.txt: [0: drawings, 1: hentai, 2: neutral, 3: porn, 4: sexy]
                tflite.run(inputBuffer, logitsOutput)
                val probs = logitsOutput[0]
                drawings = probs[0]
                hentai = probs[1]
                neutral = probs[2]
                porn = probs[3]
                sexy = probs[4]
                zone = evaluateThresholdZone(porn = porn, hentai = hentai, sexy = sexy)

                // Lazy Embedding Extraction: Only run the 50,176-pixel perceptual descriptor if the frame
                // is AMBIGUOUS / HARD_BLOCK, nears Night Owl hentai thresholds, or during self-test
                embeddingVector = if (allowFastGate && zone == InferenceZone.SAFE && hentai < 0.70f) {
                    emptySafeEmbedding
                } else {
                    computePerceptualClassification(resized, startTime).embedding
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "TFLite inference failed; falling back to 512-dim perceptual descriptor.", t)
            return computePerceptualClassification(resized, startTime)
        }

        if (useDHashCache && zone == InferenceZone.SAFE) {
            recordSafeDHash(currentDHash)
        }

        val inferenceDuration = SystemClock.elapsedRealtime() - startTime

        return ClassificationResult(
            neutral = neutral,
            sexy = sexy,
            porn = porn,
            hentai = hentai,
            drawings = drawings,
            embedding = embeddingVector,
            zone = zone,
            inferenceTimeMs = inferenceDuration
        )
    }

    /**
     * Computes a 64-bit horizontal gradient perceptual hash (dHash) across an 8x9 grid of the 224x224 image.
     * Executes in ~0.03ms (72 pixel reads).
     */
    private fun computeFastDHash64(): Long {
        var hash = 0L
        var bit = 0
        for (gy in 0 until 8) {
            val y = gy * 28 + 14
            val rowOffset = y * INPUT_WIDTH
            var prevLum = -1
            for (gx in 0..8) {
                val x = (gx * 24 + 12).coerceAtMost(INPUT_WIDTH - 1)
                val pixel = intValues[rowOffset + x]
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val lum = (r * 77 + g * 150 + b * 29) shr 8
                if (prevLum >= 0) {
                    if (lum > prevLum) {
                        hash = hash or (1L shl bit)
                    }
                    bit++
                }
                prevLum = lum
            }
        }
        return hash
    }

    /**
     * Determines whether the frame is outright Safe, in the Ambiguous zone
     * requiring k-NN vector store evaluation, or an immediate Hard Block.
     */
    private fun evaluateThresholdZone(porn: Float, hentai: Float, sexy: Float): InferenceZone {
        // Automatic Hard Block: Porn or Hentai > 0.85
        if (porn > THRESHOLD_HARD_BLOCK || hentai > THRESHOLD_HARD_BLOCK) {
            return InferenceZone.HARD_BLOCK
        }

        // Ambiguous Zone: Sexy > 0.54 or Porn between 0.40 and 0.85
        if (sexy > THRESHOLD_AMBIGUOUS_SEXY || (porn in THRESHOLD_AMBIGUOUS_PORN_MIN..THRESHOLD_HARD_BLOCK)) {
            return InferenceZone.AMBIGUOUS
        }

        return InferenceZone.SAFE
    }

    private fun prepareScaledBitmap(src: Bitmap): Bitmap {
        if (src.width == INPUT_WIDTH && src.height == INPUT_HEIGHT) {
            return src
        }
        val buffer = scaledBitmapBuffer ?: Bitmap.createBitmap(
            INPUT_WIDTH,
            INPUT_HEIGHT,
            Bitmap.Config.ARGB_8888
        ).also { scaledBitmapBuffer = it }

        if (src.width <= 0 || src.height <= 0) {
            return buffer
        }

        val canvas = android.graphics.Canvas(buffer)
        val scale = maxOf(
            INPUT_WIDTH.toFloat() / src.width.toFloat(),
            INPUT_HEIGHT.toFloat() / src.height.toFloat()
        )
        val dx = (INPUT_WIDTH - src.width * scale) * 0.5f
        val dy = (INPUT_HEIGHT - src.height * scale) * 0.5f
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(dx, dy)
        }
        canvas.drawBitmap(src, matrix, null)
        return buffer
    }

    /**
     * Normalizes pixels into [inputBuffer] while sampling 1-in-4 pixels for skin-tone or high-chroma
     * visual media content so pure text/UI screens can bypass neural network execution.
     */
    private fun preprocessPixelsAndMeasureSkinOrColor(): Float {
        inputBuffer.rewind()
        var activeVisualSamples = 0
        var totalSamples = 0
        val totalPixels = INPUT_WIDTH * INPUT_HEIGHT

        for (pixelIndex in 0 until totalPixels) {
            val pixel = intValues[pixelIndex]
            val rInt = (pixel shr 16) and 0xFF
            val gInt = (pixel shr 8) and 0xFF
            val bInt = pixel and 0xFF

            // Sample every 4th pixel for skin-cluster or vibrant anime/media color
            if ((pixelIndex and 3) == 0) {
                totalSamples++
                val maxC = maxOf(rInt, maxOf(gInt, bInt))
                val minC = minOf(rInt, minOf(gInt, bInt))
                val isSkinLike = rInt > 80 && gInt > 30 && bInt > 15 && rInt > gInt && (rInt - minC) > 12
                val isVibrantMedia = maxC > 95 && (maxC - minC) > 65
                if (isSkinLike || isVibrantMedia) {
                    activeVisualSamples++
                }
            }

            inputBuffer.putFloat(rInt * (1.0f / 255.0f))
            inputBuffer.putFloat(gInt * (1.0f / 255.0f))
            inputBuffer.putFloat(bInt * (1.0f / 255.0f))
        }

        return if (totalSamples > 0) activeVisualSamples.toFloat() / totalSamples.toFloat() else 1.0f
    }

    private fun normalizeVectorInPlace(vector: FloatArray) {
        var sumSquares = 0.0
        for (v in vector) {
            sumSquares += (v * v).toDouble()
        }
        val norm = Math.sqrt(sumSquares).toFloat()
        if (norm > 1e-6f) {
            for (i in vector.indices) {
                vector[i] /= norm
            }
        }
    }

    /**
     * Built-in 512-dimensional Spatial Perceptual Descriptor & YCbCr Skin-Cluster / Bikini Estimator.
     * Divides the 224x224 frame into an 8x8 spatial grid (64 cells x 8 features = 512 dimensions):
     *   [meanR, meanG, meanB, meanY, meanCb, meanCr, skinRatio, edgeVariance]
     *
     * Specifically engineered for mobile feeds (Instagram / Facebook / TikTok) where the top & bottom
     * rows are UI chrome and the post image occupies the center 6x6 viewport (gy in 1..6, gx in 1..6):
     * - Measures overall skin ratio, center-viewport skin ratio, contiguous high-skin cells,
     *   and vertical torso/body span (skinActiveRows) to distinguish a small face avatar from
     *   a bikini / lingerie / revealing body post.
     */
    private fun computePerceptualClassification(bitmap: Bitmap, startTime: Long): ClassificationResult {
        val embedding = FloatArray(EMBEDDING_DIM)
        val gridSize = 8
        val cellW = INPUT_WIDTH / gridSize // 28
        val cellH = INPUT_HEIGHT / gridSize // 28
        val pixelsPerCell = (cellW * cellH).toFloat()

        var totalSkinPixels = 0
        var centerSkinPixels = 0
        var highSkinCenterCells = 0
        var veryHighSkinCenterCells = 0
        var strapContrastCells = 0
        val activeCenterRows = BooleanArray(gridSize)
        val totalPixels = (INPUT_WIDTH * INPUT_HEIGHT).toFloat()

        for (gy in 0 until gridSize) {
            for (gx in 0 until gridSize) {
                var sumR = 0f
                var sumG = 0f
                var sumB = 0f
                var sumY = 0f
                var sumCb = 0f
                var sumCr = 0f
                var cellSkin = 0f
                var lumSqSum = 0f

                val startY = gy * cellH
                val startX = gx * cellW

                for (py in startY until (startY + cellH)) {
                    val rowOffset = py * INPUT_WIDTH
                    for (px in startX until (startX + cellW)) {
                        val pixel = intValues[rowOffset + px]
                        val r = ((pixel shr 16) and 0xFF).toFloat()
                        val g = ((pixel shr 8) and 0xFF).toFloat()
                        val b = (pixel and 0xFF).toFloat()

                        // ITU-R BT.601 YCbCr conversion
                        val y = 0.299f * r + 0.587f * g + 0.114f * b
                        val cb = 128f - 0.168736f * r - 0.331264f * g + 0.5f * b
                        val cr = 128f + 0.5f * r - 0.418688f * g - 0.081312f * b

                        sumR += r / 255f
                        sumG += g / 255f
                        sumB += b / 255f
                        sumY += y / 255f
                        sumCb += cb / 255f
                        sumCr += cr / 255f
                        lumSqSum += (y / 255f) * (y / 255f)

                        // Human skin-tone cluster across diverse skin tones in YCbCr + RGB rules
                        val isSkin = (y > 55f) &&
                                (cb in 75f..130f) &&
                                (cr in 131f..176f) &&
                                (r > 85f && g > 35f && b > 18f) &&
                                (r > g && r > b) &&
                                (r - minOf(g, b) > 12f)

                        if (isSkin) {
                            cellSkin += 1f
                            totalSkinPixels++
                            if (gx in 1..6 && gy in 1..6) {
                                centerSkinPixels++
                            }
                        }
                    }
                }

                val meanY = sumY / pixelsPerCell
                val variance = (lumSqSum / pixelsPerCell - meanY * meanY).coerceAtLeast(0f)
                val stdDev = Math.sqrt(variance.toDouble()).toFloat()
                val cellSkinRatio = cellSkin / pixelsPerCell

                if (gx in 1..6 && gy in 1..6) {
                    if (cellSkinRatio >= 0.30f) {
                        highSkinCenterCells++
                        activeCenterRows[gy] = true
                        if (stdDev >= 0.06f) {
                            strapContrastCells++
                        }
                    }
                    if (cellSkinRatio >= 0.50f) {
                        veryHighSkinCenterCells++
                    }
                }

                val baseIdx = (gy * gridSize + gx) * 8
                embedding[baseIdx + 0] = sumR / pixelsPerCell
                embedding[baseIdx + 1] = sumG / pixelsPerCell
                embedding[baseIdx + 2] = sumB / pixelsPerCell
                embedding[baseIdx + 3] = meanY
                embedding[baseIdx + 4] = sumCb / pixelsPerCell
                embedding[baseIdx + 5] = sumCr / pixelsPerCell
                embedding[baseIdx + 6] = cellSkinRatio
                embedding[baseIdx + 7] = stdDev
            }
        }

        normalizeVectorInPlace(embedding)

        val overallSkinRatio = totalSkinPixels / totalPixels
        val centerTotal = (6 * 6 * cellW * cellH).toFloat()
        val centerSkinRatio = centerSkinPixels / centerTotal
        val skinActiveRows = activeCenterRows.count { it }

        // Distinguish small face/avatar (1-2 rows) from revealing body/bikini post (3+ vertical rows & 4+ high-skin cells)
        val torsoClusterBoost = if (skinActiveRows >= 3 && highSkinCenterCells >= 4) {
            0.22f + (highSkinCenterCells.coerceAtMost(16) * 0.025f) + (strapContrastCells.coerceAtMost(6) * 0.015f)
        } else {
            0f
        }

        val exposureScore = (overallSkinRatio * 0.35f + centerSkinRatio * 0.65f).coerceIn(0f, 1f)
        val sexyScore = (exposureScore * 1.35f + torsoClusterBoost).coerceIn(0f, 0.96f)
        val pornScore = if (veryHighSkinCenterCells >= 10 && skinActiveRows >= 4) {
            (0.75f + (veryHighSkinCenterCells - 10) * 0.02f).coerceIn(0.75f, 0.92f)
        } else {
            ((exposureScore - 0.15f).coerceAtLeast(0f) * 1.35f).coerceIn(0f, 0.88f)
        }
        val neutralScore = (1f - maxOf(sexyScore, pornScore)).coerceIn(0.04f, 1f)

        val zone = if (pornScore > THRESHOLD_HARD_BLOCK) {
            InferenceZone.HARD_BLOCK
        } else {
            // Route through AMBIGUOUS so k-NN Vector Memory & Social Feed Shield thresholds are always evaluated
            InferenceZone.AMBIGUOUS
        }
        val duration = SystemClock.elapsedRealtime() - startTime

        return ClassificationResult(
            neutral = neutralScore,
            sexy = sexyScore,
            porn = pornScore,
            hentai = 0f,
            drawings = 0f,
            embedding = embedding,
            zone = zone,
            inferenceTimeMs = duration
        )
    }

    override fun close() {
        interpreter?.close()
        interpreter = null
        gpuDelegate?.close()
        gpuDelegate = null
        nnApiDelegate?.close()
        nnApiDelegate = null
        scaledBitmapBuffer?.recycle()
        scaledBitmapBuffer = null
    }
}
