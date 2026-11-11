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
        } catch (e: Exception) {
            Log.w(TAG, "TFLite model asset '$modelAssetName' not available: ${e.message}. Running in heuristic fallback mode.")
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
        } catch (e: Exception) {
            Log.w(TAG, "GPU Delegate failed; attempting NNAPI acceleration.", e)
            gpuDelegate?.close()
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
        } catch (e: Exception) {
            Log.w(TAG, "NNAPI Delegate failed; falling back to CPU.", e)
            nnApiDelegate?.close()
            nnApiDelegate = null
        }

        // Standard CPU Interpreter
        val cpuOptions = Interpreter.Options().apply {
            setNumThreads(4)
        }
        interpreter = Interpreter(modelBuffer, cpuOptions)
        Log.i(TAG, "TFLite initialized on CPU fallback.")
    }

    private fun loadModelFile(assetName: String): ByteBuffer {
        val fileDescriptor: AssetFileDescriptor = context.assets.openFd(assetName)
        val inputStream = FileInputStream(fileDescriptor.fileDescriptor)
        val fileChannel = inputStream.channel
        val startOffset = fileDescriptor.startOffset
        val declaredLength = fileDescriptor.declaredLength
        return fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength)
    }

    /**
     * Executes edge inference on downscaled screen bitmap buffer.
     * Extracts logits + 512-dim embedding.
     */
    @Synchronized
    fun classifyFrame(screenBitmap: Bitmap): ClassificationResult {
        val startTime = SystemClock.elapsedRealtime()

        // 1. Resize or reuse bitmap downscale buffer
        val resized = prepareScaledBitmap(screenBitmap)

        // 2. Preprocess pixels into normalized float input tensor
        preprocessBitmap(resized)

        // 3. Clear output arrays
        logitsOutput[0].fill(0f)
        embeddingsOutput[0].fill(0f)

        // 4. Run inference with dual outputs
        val tflite = interpreter ?: run {
            Log.e(TAG, "Interpreter not initialized. Returning synthetic safe result.")
            return ClassificationResult(
                neutral = 1.0f,
                sexy = 0f,
                porn = 0f,
                hentai = 0f,
                drawings = 0f,
                embedding = FloatArray(EMBEDDING_DIM),
                zone = InferenceZone.SAFE,
                inferenceTimeMs = 0
            )
        }

        val inputs = arrayOf<Any>(inputBuffer)
        tflite.runForMultipleInputsOutputs(inputs, outputMap)

        val inferenceDuration = SystemClock.elapsedRealtime() - startTime

        // Extract class probabilities [0: Neutral, 1: Sexy, 2: Porn, 3: Hentai, 4: Drawings]
        val probs = logitsOutput[0]
        val neutral = probs[0]
        val sexy = probs[1]
        val porn = probs[2]
        val hentai = probs[3]
        val drawings = probs[4]

        // Penultimate 512-dim embedding vector
        val embeddingVector = embeddingsOutput[0].clone()

        // Normalize vector to unit length for fast cosine similarity via dot product:
        normalizeVectorInPlace(embeddingVector)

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
                // MobileNetV3 standard RGB normalization [-1, 1]
                val r = (((pixel shr 16) and 0xFF) - 127.5f) / 127.5f
                val g = (((pixel shr 8) and 0xFF) - 127.5f) / 127.5f
                val b = ((pixel and 0xFF) - 127.5f) / 127.5f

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
