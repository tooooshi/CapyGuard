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

/**
 * TFLiteEmbeddingEngine
 * 
 * Production-grade edge inference engine utilizing MobileNetV3 backbone configured with:
 * - Output 0: 5-class classification probabilities [Neutral, Sexy, Porn, Hentai, Drawings]
 * - Output 1: 512-dimension penultimate feature vector (embedding)
 * 
 * Features:
 * - Zero GC allocation hot path: reuses pre-allocated DirectByteBuffers.
 * - Hardware acceleration fallback chain: GPU Delegate -> NNAPI -> Multi-threaded CPU.
 * - Multi-class probability extraction and threshold zone segmentation.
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
        const val THRESHOLD_AMBIGUOUS_SEXY = 0.60f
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

    // Pre-allocated outputs for dual-tensor extraction
    private val logitsOutput = Array(1) { FloatArray(NUM_CLASSES) }
    private val embeddingsOutput = Array(1) { FloatArray(EMBEDDING_DIM) }
    private val outputMap = HashMap<Int, Any>()

    private val intValues = IntArray(INPUT_WIDTH * INPUT_HEIGHT)
    private var scaledBitmapBuffer: Bitmap? = null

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

        val options = Interpreter.Options().apply {
            setNumThreads(3)
        }

        // Attempt GPU acceleration, fallback to NNAPI, then CPU
        try {
            val gpu = GpuDelegate()
            options.addDelegate(gpu)
            gpuDelegate = gpu
            interpreter = Interpreter(modelBuffer, options)
            Log.i(TAG, "TFLite initialized with GPU acceleration.")
            return
        } catch (t: Throwable) {
            Log.w(TAG, "GPU Delegate failed; attempting NNAPI acceleration: ${t.message}")
            try { gpuDelegate?.close() } catch (_: Throwable) {}
            gpuDelegate = null
        }

        try {
            val nnApi = NnApiDelegate()
            val nnApiOptions = Interpreter.Options().apply {
                setNumThreads(3)
                addDelegate(nnApi)
            }
            nnApiDelegate = nnApi
            interpreter = Interpreter(modelBuffer, nnApiOptions)
            Log.i(TAG, "TFLite initialized with NNAPI acceleration.")
            return
        } catch (t: Throwable) {
            Log.w(TAG, "NNAPI Delegate failed; falling back to CPU: ${t.message}")
            try { nnApiDelegate?.close() } catch (_: Throwable) {}
            nnApiDelegate = null
        }

        // Standard CPU Interpreter
        try {
            val cpuOptions = Interpreter.Options().apply {
                setNumThreads(4)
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
     * Extracts CNN class probabilities + 512-dim spatial embedding.
     */
    @Synchronized
    fun classifyFrame(screenBitmap: Bitmap): ClassificationResult {
        val startTime = SystemClock.elapsedRealtime()

        // 1. Resize or reuse bitmap downscale buffer
        val resized = prepareScaledBitmap(screenBitmap)

        // 2. Preprocess pixels into normalized [0, 1] float input tensor
        preprocessBitmap(resized)

        // 3. Clear output arrays
        logitsOutput[0].fill(0f)
        embeddingsOutput[0].fill(0f)

        // 4. Run TFLite CNN inference (or fall back to 512-dim spatial perceptual descriptor)
        val tflite = interpreter ?: return computePerceptualClassification(resized, startTime)

        val neutral: Float
        val sexy: Float
        val porn: Float
        val hentai: Float
        val drawings: Float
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
                // Extract 512-dim spatial perceptual embedding in < 2ms for Room k-NN Vector Memory
                embeddingVector = computePerceptualClassification(resized, startTime).embedding
            }
        } catch (t: Throwable) {
            Log.e(TAG, "TFLite inference failed; falling back to 512-dim perceptual descriptor.", t)
            return computePerceptualClassification(resized, startTime)
        }

        val inferenceDuration = SystemClock.elapsedRealtime() - startTime

        // Determine decision zone
        val zone = evaluateThresholdZone(porn = porn, hentai = hentai, sexy = sexy)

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
     * Determines whether the frame is outright Safe, in the Ambiguous zone
     * requiring k-NN vector store evaluation, or an immediate Hard Block.
     */
    private fun evaluateThresholdZone(porn: Float, hentai: Float, sexy: Float): InferenceZone {
        // Automatic Hard Block: Porn or Hentai > 0.85
        if (porn > THRESHOLD_HARD_BLOCK || hentai > THRESHOLD_HARD_BLOCK) {
            return InferenceZone.HARD_BLOCK
        }

        // Ambiguous Zone: Sexy > 0.60 or Porn between 0.40 and 0.85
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

        val canvas = android.graphics.Canvas(buffer)
        val matrix = Matrix().apply {
            setScale(
                INPUT_WIDTH.toFloat() / src.width.toFloat(),
                INPUT_HEIGHT.toFloat() / src.height.toFloat()
            )
        }
        canvas.drawBitmap(src, matrix, null)
        return buffer
    }

    private fun preprocessBitmap(bitmap: Bitmap) {
        inputBuffer.rewind()
        bitmap.getPixels(intValues, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)

        var pixelIndex = 0
        for (i in 0 until INPUT_WIDTH) {
            for (j in 0 until INPUT_HEIGHT) {
                val pixel = intValues[pixelIndex++]
                // MobileNetV2 NSFW standard RGB normalization [0, 1]
                val r = ((pixel shr 16) and 0xFF) / 255.0f
                val g = ((pixel shr 8) and 0xFF) / 255.0f
                val b = (pixel and 0xFF) / 255.0f

                inputBuffer.putFloat(r)
                inputBuffer.putFloat(g)
                inputBuffer.putFloat(b)
            }
        }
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
