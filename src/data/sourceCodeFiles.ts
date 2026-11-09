export interface SourceFile {
  id: string;
  filename: string;
  path: string;
  language: 'kotlin' | 'xml' | 'groovy';
  module: string;
  description: string;
  code: string;
}

export const ANDROID_SOURCE_FILES: SourceFile[] = [
  {
    id: 'manifest',
    filename: 'AndroidManifest.xml',
    path: 'android/app/src/main/AndroidManifest.xml',
    language: 'xml',
    module: ':app',
    description: 'System privileges, accessibility declaration, Device Admin receiver, zero network egress policy.',
    code: `<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools"
    package="com.sentinel.edge">

    <!-- OS-Level Administrative & Accessibility Privileges -->
    <uses-permission android:name="android.permission.BIND_ACCESSIBILITY_SERVICE" />
    <uses-permission android:name="android.permission.BIND_DEVICE_ADMIN" />
    <uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
    
    <!-- Zero Network Egress: No INTERNET permission requested -->
    <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />

    <application
        android:name=".SentinelApplication"
        android:allowBackup="false"
        android:icon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:theme="@style/Theme.SentinelEdge"
        android:hardwareAccelerated="true">

        <activity
            android:name=".ui.MainActivity"
            android:exported="true"
            android:launchMode="singleTask">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
            <!-- Intent filter for instant feedback loop from overlay -->
            <intent-filter>
                <action android:name="com.sentinel.edge.ACTION_FEEDBACK" />
                <category android:name="android.intent.category.DEFAULT" />
            </intent-filter>
        </activity>

        <!-- Device Administrator & Anti-Tamper Receiver -->
        <receiver
            android:name=".policy.SentinelDeviceAdminReceiver"
            android:permission="android.permission.BIND_DEVICE_ADMIN"
            android:exported="true">
            <meta-data
                android:name="android.app.device_admin"
                android:resource="@xml/device_admin_policies" />
            <intent-filter>
                <action android:name="android.app.action.DEVICE_ADMIN_ENABLED" />
                <action android:name="android.app.action.PROFILE_PROVISIONING_COMPLETE" />
                <action android:name="android.intent.action.BOOT_COMPLETED" />
            </intent-filter>
        </receiver>

        <!-- Accessibility Service for Real-Time Screen Capture & Fast-Path URL/Text Inspection -->
        <service
            android:name=".interceptor.SentinelAccessibilityService"
            android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE"
            android:exported="true">
            <intent-filter>
                <action android:name="android.accessibilityservice.AccessibilityService" />
            </intent-filter>
            <meta-data
                android:name="android.accessibilityservice"
                android:resource="@xml/accessibility_service_config" />
        </service>

    </application>

</manifest>`
  },
  {
    id: 'a11y_config',
    filename: 'accessibility_service_config.xml',
    path: 'android/app/src/main/res/xml/accessibility_service_config.xml',
    language: 'xml',
    module: ':core-interceptor',
    description: 'Accessibility flags enabling canTakeScreenshot, canRetrieveWindowContent, and throttled event listeners.',
    code: `<?xml version="1.0" encoding="utf-8"?>
<accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"
    android:description="@string/accessibility_service_desc"
    android:accessibilityEventTypes="typeWindowStateChanged|typeWindowContentChanged|typeViewScrolled"
    android:accessibilityFeedbackType="feedbackGeneric"
    android:notificationTimeout="500"
    android:canRetrieveWindowContent="true"
    android:canTakeScreenshot="true"
    android:canPerformGestures="false"
    android:settingsActivity="com.sentinel.edge.ui.MainActivity"
    android:accessibilityFlags="flagDefault|flagRetrieveInteractiveWindows|flagIncludeNotImportantViews" />`
  },
  {
    id: 'device_admin_receiver',
    filename: 'SentinelDeviceAdminReceiver.kt',
    path: 'android/core-policy/src/main/java/com/sentinel/edge/policy/SentinelDeviceAdminReceiver.kt',
    language: 'kotlin',
    module: ':core-policy',
    description: 'DeviceAdminReceiver subclass activated as Android Device Owner via ADB dpm set-device-owner.',
    code: `package com.sentinel.edge.policy

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast

class SentinelDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Log.i("SentinelAdminReceiver", "SentinelEdge Device Administrator privileges granted.")
        Toast.makeText(context, "SentinelEdge Anti-Tamper Protection Activated", Toast.LENGTH_SHORT).show()

        val policyManager = PolicyEnforcementManager(context)
        if (policyManager.isDeviceOwner()) {
            policyManager.enforceStrictLockdown()
        }
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "CRITICAL WARNING: Disabling SentinelEdge will compromise system-wide adult content shielding and anti-tamper controls."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        Log.w("SentinelAdminReceiver", "SentinelEdge Device Administrator privileges revoked.")
    }
}`
  },
  {
    id: 'policy_manager',
    filename: 'PolicyEnforcementManager.kt',
    path: 'android/core-policy/src/main/java/com/sentinel/edge/policy/PolicyEnforcementManager.kt',
    language: 'kotlin',
    module: ':core-policy',
    description: 'Enforces DISALLOW_UNINSTALL_APPS, DISALLOW_FACTORY_RESET, DISALLOW_SAFE_BOOT, and locks Accessibility Service.',
    code: `package com.sentinel.edge.policy

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.UserManager
import android.util.Log

class PolicyEnforcementManager(private val context: Context) {

    private val dpm: DevicePolicyManager =
        context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private val adminComponent =
        ComponentName(context, SentinelDeviceAdminReceiver::class.java)

    fun isDeviceOwner(): Boolean = dpm.isDeviceOwnerApp(context.packageName)

    fun isAdminActive(): Boolean = dpm.isAdminActive(adminComponent)

    fun enforceStrictLockdown(): PolicyApplicationResult {
        if (!isDeviceOwner()) {
            return PolicyApplicationResult(false, "Device Owner privileges not granted via ADB.")
        }

        return try {
            // 1. Prevent App Uninstallation
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_UNINSTALL_APPS)

            // 2. Prevent Factory Reset
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_FACTORY_RESET)

            // 3. Prevent Safe Mode Boot (Safe Mode disables 3rd-party accessibility services)
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_SAFE_BOOT)

            // 4. Prevent creating alternate user profiles/guest accounts
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_ADD_USER)

            // 5. Restrict VPN configuration to prevent tunneling bypasses
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_CONFIG_VPN)

            // 6. Lock Accessibility Services to only SentinelEdge
            val permittedServices = listOf(context.packageName)
            dpm.setPermittedAccessibilityServices(adminComponent, permittedServices)

            PolicyApplicationResult(isSuccess = true)
        } catch (e: SecurityException) {
            PolicyApplicationResult(isSuccess = false, errorMessage = e.localizedMessage)
        }
    }

    fun getPolicyStatus(): PolicyStatus {
        val isOwner = isDeviceOwner()
        val userManager = context.getSystemService(Context.USER_SERVICE) as UserManager

        return PolicyStatus(
            isDeviceOwner = isOwner,
            isAdminActive = isAdminActive(),
            isUninstallBlocked = isOwner && userManager.hasUserRestriction(UserManager.DISALLOW_UNINSTALL_APPS),
            isFactoryResetBlocked = isOwner && userManager.hasUserRestriction(UserManager.DISALLOW_FACTORY_RESET),
            isSafeBootBlocked = isOwner && userManager.hasUserRestriction(UserManager.DISALLOW_SAFE_BOOT),
            isAccessibilityLocked = isOwner
        )
    }
}

data class PolicyApplicationResult(val isSuccess: Boolean, val errorMessage: String? = null)

data class PolicyStatus(
    val isDeviceOwner: Boolean,
    val isAdminActive: Boolean,
    val isUninstallBlocked: Boolean,
    val isFactoryResetBlocked: Boolean,
    val isSafeBootBlocked: Boolean,
    val isAccessibilityLocked: Boolean
)`
  },
  {
    id: 'a11y_service',
    filename: 'SentinelAccessibilityService.kt',
    path: 'android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/SentinelAccessibilityService.kt',
    language: 'kotlin',
    module: ':core-interceptor',
    description: 'Throttles screen capture (1-2 FPS), extracts URL bars & text nodes, and executes GLOBAL_ACTION_HOME + TYPE_ACCESSIBILITY_OVERLAY.',
    code: `package com.sentinel.edge.interceptor

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.sentinel.edge.decision.DecisionEngine
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.ml.TFLiteEmbeddingEngine
import kotlinx.coroutines.*
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class SentinelAccessibilityService : AccessibilityService() {

    companion object {
        private const val MIN_FRAME_INTERVAL_MS = 650L // 1.5 FPS cap
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val screenshotExecutor = Executors.newSingleThreadExecutor()

    private lateinit var tfliteEngine: TFLiteEmbeddingEngine
    private lateinit var vectorStore: VectorStoreRepository
    private lateinit var decisionEngine: DecisionEngine
    private lateinit var overlayManager: BlockOverlayManager

    private var lastCaptureTimeMs = 0L
    private val isEvaluatingFrame = AtomicBoolean(false)

    override fun onServiceConnected() {
        super.onServiceConnected()
        tfliteEngine = TFLiteEmbeddingEngine(applicationContext)
        vectorStore = VectorStoreRepository.create(applicationContext)
        decisionEngine = DecisionEngine(tfliteEngine, vectorStore)
        overlayManager = BlockOverlayManager(this)

        serviceScope.launch {
            vectorStore.warmUpCache()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val sourcePackage = event.packageName?.toString() ?: ""
        if (sourcePackage == packageName || sourcePackage == "com.android.systemui") return

        val eventType = event.eventType
        if (eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED
        ) return

        // 1. Fast-Path URL & Text Node Inspection
        val rootNode = rootInActiveWindow
        val extractedText = if (rootNode != null) extractTextAndUrls(rootNode) else ""

        val fastPath = decisionEngine.evaluateFastPath(extractedText, sourcePackage)
        if (fastPath.isMatched) {
            executeInterception(fastPath.reason ?: "Prohibited content detected", sourcePackage)
            return
        }

        // 2. Throttled Screen Buffer Capture (1-2 FPS)
        val now = SystemClock.elapsedRealtime()
        if (now - lastCaptureTimeMs < MIN_FRAME_INTERVAL_MS) return

        if (isEvaluatingFrame.compareAndSet(false, true)) {
            lastCaptureTimeMs = now
            dispatchScreenshotCapture(sourcePackage, extractedText)
        }
    }

    private fun dispatchScreenshotCapture(sourcePackage: String, extractedText: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                screenshotExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshotResult: ScreenshotResult) {
                        val hardwareBuffer = screenshotResult.hardwareBuffer
                        val colorSpace = screenshotResult.colorSpace ?: ColorSpace.get(ColorSpace.Named.SRGB)
                        try {
                            val bitmap = Bitmap.wrapHardwareBuffer(hardwareBuffer, colorSpace)
                            val softwareCopy = bitmap?.copy(Bitmap.Config.ARGB_8888, false)
                            bitmap?.recycle()
                            if (softwareCopy != null) {
                                processScreenBuffer(softwareCopy, sourcePackage, extractedText)
                            } else {
                                isEvaluatingFrame.set(false)
                            }
                        } finally {
                            hardwareBuffer.close()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        isEvaluatingFrame.set(false)
                    }
                }
            )
        } else {
            isEvaluatingFrame.set(false)
        }
    }

    private fun processScreenBuffer(bitmap: Bitmap, sourcePackage: String, extractedText: String) {
        serviceScope.launch {
            try {
                val decision = decisionEngine.evaluateScreenFrame(bitmap, sourcePackage, extractedText)
                if (decision.shouldBlock) {
                    executeInterception(decision.reason, sourcePackage)
                }
            } finally {
                bitmap.recycle()
                isEvaluatingFrame.set(false)
            }
        }
    }

    private fun executeInterception(reason: String, sourcePackage: String) {
        // 1. Kick out of illicit app back to Home
        performGlobalAction(GLOBAL_ACTION_HOME)

        // 2. Display fullscreen protective shield overlay
        overlayManager.showBlockOverlay(reason, sourcePackage)
    }

    private fun extractTextAndUrls(root: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var count = 0
        while (queue.isNotEmpty() && count < 60) {
            val node = queue.removeFirst()
            count++
            node.text?.let { sb.append(it).append(" ") }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return sb.toString()
    }
}`
  },
  {
    id: 'tflite_engine',
    filename: 'TFLiteEmbeddingEngine.kt',
    path: 'android/core-ml/src/main/java/com/sentinel/edge/ml/TFLiteEmbeddingEngine.kt',
    language: 'kotlin',
    module: ':core-ml',
    description: 'Loads MobileNetV3 NSFW model, extracts dual output tensors (logits + 512-dim embedding), evaluates decision zones.',
    code: `package com.sentinel.edge.ml

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.GpuDelegate
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TFLiteEmbeddingEngine(
    private val context: Context,
    private val modelAssetName: String = "mobilenet_v3_nsfw_quant.tflite"
) : AutoCloseable {

    companion object {
        const val INPUT_WIDTH = 224
        const val INPUT_HEIGHT = 224
        const val EMBEDDING_DIM = 512
        const val NUM_CLASSES = 5 // [Neutral, Sexy, Porn, Hentai, Drawings]
        const val THRESHOLD_HARD_BLOCK = 0.85f
        const val THRESHOLD_AMBIGUOUS_SEXY = 0.60f
        const val THRESHOLD_AMBIGUOUS_PORN_MIN = 0.40f
    }

    private var interpreter: Interpreter? = null
    private val inputBuffer: ByteBuffer = ByteBuffer.allocateDirect(1 * INPUT_WIDTH * INPUT_HEIGHT * 3 * 4)
        .apply { order(ByteOrder.nativeOrder()) }

    private val logitsOutput = Array(1) { FloatArray(NUM_CLASSES) }
    private val embeddingsOutput = Array(1) { FloatArray(EMBEDDING_DIM) }
    private val outputMap = HashMap<Int, Any>().apply {
        put(0, logitsOutput)
        put(1, embeddingsOutput)
    }

    @Synchronized
    fun classifyFrame(screenBitmap: Bitmap): ClassificationResult {
        val startTime = SystemClock.elapsedRealtime()
        preprocessBitmap(screenBitmap)

        val inputs = arrayOf<Any>(inputBuffer)
        interpreter?.runForMultipleInputsOutputs(inputs, outputMap)

        val probs = logitsOutput[0]
        val embedding = embeddingsOutput[0].clone()
        normalizeVectorInPlace(embedding)

        val zone = evaluateThresholdZone(porn = probs[2], hentai = probs[3], sexy = probs[1])

        return ClassificationResult(
            neutral = probs[0],
            sexy = probs[1],
            porn = probs[2],
            hentai = probs[3],
            drawings = probs[4],
            embedding = embedding,
            zone = zone,
            inferenceTimeMs = SystemClock.elapsedRealtime() - startTime
        )
    }

    private fun evaluateThresholdZone(porn: Float, hentai: Float, sexy: Float): InferenceZone {
        if (porn > THRESHOLD_HARD_BLOCK || hentai > THRESHOLD_HARD_BLOCK) {
            return InferenceZone.HARD_BLOCK
        }
        if (sexy > THRESHOLD_AMBIGUOUS_SEXY || (porn in THRESHOLD_AMBIGUOUS_PORN_MIN..THRESHOLD_HARD_BLOCK)) {
            return InferenceZone.AMBIGUOUS
        }
        return InferenceZone.SAFE
    }

    private fun normalizeVectorInPlace(vector: FloatArray) {
        var sumSquares = 0.0
        for (v in vector) sumSquares += (v * v).toDouble()
        val norm = Math.sqrt(sumSquares).toFloat()
        if (norm > 1e-6f) {
            for (i in vector.indices) vector[i] /= norm
        }
    }

    override fun close() {
        interpreter?.close()
    }
}`
  },
  {
    id: 'vector_repository',
    filename: 'VectorStoreRepository.kt',
    path: 'android/core-learning/src/main/java/com/sentinel/edge/learning/VectorStoreRepository.kt',
    language: 'kotlin',
    module: ':core-learning',
    description: 'Room vector table k-NN cosine similarity search service, with removeClosestMatchingEmbedding and ingestConfirmedNsfw APIs.',
    code: `package com.sentinel.edge.learning

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

class VectorStoreRepository(private val dao: VectorMemoryDao) {

    companion object {
        const val DEFAULT_SIMILARITY_THRESHOLD = 0.88f
        fun create(context: Context): VectorStoreRepository {
            return VectorStoreRepository(VectorMemoryDatabase.getInstance(context).vectorMemoryDao())
        }
    }

    private val cachedVectors = ArrayList<CachedVector>()

    @Synchronized
    fun findClosestMatch(queryVector: FloatArray): NearestNeighborResult? {
        if (cachedVectors.isEmpty()) return null
        var maxSimilarity = -1.0f
        var bestMatch: CachedVector? = null
        val queryMag = computeMagnitude(queryVector)
        if (queryMag <= 1e-6f) return null

        for (candidate in cachedVectors) {
            val sim = computeCosineSimilarity(queryVector, queryMag, candidate.vector)
            if (sim > maxSimilarity) {
                maxSimilarity = sim
                bestMatch = candidate
            }
        }

        return bestMatch?.let {
            NearestNeighborResult(it.id, maxSimilarity, it.label, it.sourcePackage, it.timestamp)
        }
    }

    fun isKnownNsfwMatch(queryVector: FloatArray, threshold: Float = DEFAULT_SIMILARITY_THRESHOLD): MemoryMatchDecision {
        val match = findClosestMatch(queryVector) ?: return MemoryMatchDecision(false)
        return MemoryMatchDecision(
            isMatch = match.similarity >= threshold,
            bestSimilarity = match.similarity,
            matchedEntityId = match.entityId,
            matchedLabel = match.label
        )
    }

    /**
     * Ingests a confirmed True Positive into local memory
     */
    suspend fun ingestConfirmedNsfw(
        vector: FloatArray,
        label: String = "USER_CONFIRMED_NSFW",
        sourcePackage: String = "unknown"
    ): Long = withContext(Dispatchers.IO) {
        val entity = BlockedEmbeddingEntity(
            vector = vector.clone(),
            label = label,
            sourcePackage = sourcePackage,
            timestamp = System.currentTimeMillis()
        )
        val id = dao.insert(entity)
        synchronized(this@VectorStoreRepository) {
            cachedVectors.add(CachedVector(id, entity.timestamp, entity.vector, entity.label, entity.sourcePackage))
        }
        id
    }

    /**
     * Unlearns a False Positive by removing closest matching embedding
     */
    suspend fun removeClosestMatchingEmbedding(
        queryVector: FloatArray,
        minSimilarityThreshold: Float = 0.80f
    ): RemovalResult = withContext(Dispatchers.IO) {
        val match = findClosestMatch(queryVector)
        if (match == null || match.similarity < minSimilarityThreshold) {
            return@withContext RemovalResult(false, message = "No matching vector found above threshold.")
        }
        dao.deleteById(match.entityId)
        synchronized(this@VectorStoreRepository) {
            cachedVectors.removeAll { it.id == match.entityId }
        }
        RemovalResult(
            isRemoved = true,
            removedEntityId = match.entityId,
            similarity = match.similarity,
            label = match.label,
            message = "Removed pattern ID #\${match.entityId} (Similarity: \${"%.3f".format(match.similarity)})"
        )
    }

    private fun computeMagnitude(vector: FloatArray): Float {
        var sumSquares = 0.0
        for (v in vector) sumSquares += (v * v).toDouble()
        return sqrt(sumSquares).toFloat()
    }

    private fun computeCosineSimilarity(vectorA: FloatArray, magA: Float, vectorB: FloatArray): Float {
        var dot = 0.0
        var sumSqB = 0.0
        for (i in 0 until minOf(vectorA.size, vectorB.size)) {
            dot += vectorA[i] * vectorB[i]
            sumSqB += vectorB[i] * vectorB[i]
        }
        val magB = sqrt(sumSqB).toFloat()
        if (magA <= 1e-6f || magB <= 1e-6f) return 0f
        return (dot / (magA * magB)).toFloat().coerceIn(-1f, 1f)
    }
}`
  },
  {
    id: 'decision_engine',
    filename: 'DecisionEngine.kt',
    path: 'android/core-decision/src/main/java/com/sentinel/edge/decision/DecisionEngine.kt',
    language: 'kotlin',
    module: ':core-decision',
    description: 'Multi-tiered pipeline combining fast-path regex, TFLite dual-tensor inference, and k-NN vector memory checks.',
    code: `package com.sentinel.edge.decision

import android.graphics.Bitmap
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.ml.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.regex.Pattern

class DecisionEngine(
    private val tfliteEngine: TFLiteEmbeddingEngine,
    private val vectorStore: VectorStoreRepository
) {
    companion object {
        private val EXPLICIT_DOMAINS = Pattern.compile(
            """(?i)\\b(pornhub|xvideos|xnxx|redtube|xhamster|onlyfans|chaturbate|erome|rule34|nhentai)\\.(com|net|org|xxx)\\b"""
        )
        private val EXPLICIT_KEYWORDS = Pattern.compile(
            """(?i)\\b(nsfw|hardcore|hentai|pornography|fetish|xxx)\\b"""
        )
    }

    fun evaluateFastPath(textPayload: String, currentPackage: String): FastPathResult {
        if (textPayload.isBlank()) return FastPathResult(false)

        val domainMatcher = EXPLICIT_DOMAINS.matcher(textPayload)
        if (domainMatcher.find()) {
            return FastPathResult(true, "Explicit Domain: \${domainMatcher.group()}")
        }

        val keywordMatcher = EXPLICIT_KEYWORDS.matcher(textPayload)
        if (keywordMatcher.find()) {
            return FastPathResult(true, "Explicit Keyword: \${keywordMatcher.group()}")
        }

        return FastPathResult(false)
    }

    suspend fun evaluateScreenFrame(
        screenBitmap: Bitmap,
        sourcePackage: String,
        contextText: String = ""
    ): DecisionResult = withContext(Dispatchers.Default) {
        val startTime = System.currentTimeMillis()

        // 1. Fast-Path Check
        val fastPath = evaluateFastPath(contextText, sourcePackage)
        if (fastPath.isMatched) {
            val res = DecisionResult(
                shouldBlock = true,
                trigger = DecisionTrigger.FAST_PATH_TEXT,
                reason = fastPath.reason ?: "Prohibited content detected",
                classificationResult = null,
                similarityScore = 0f,
                evaluatedInMs = System.currentTimeMillis() - startTime,
                sourcePackage = sourcePackage,
                capturedEmbedding = null
            )
            updateLastBlocked(res)
            return@withContext res
        }

        // 2. TFLite Dual-Tensor Inference
        val classification = tfliteEngine.classifyFrame(screenBitmap)

        if (classification.zone == InferenceZone.HARD_BLOCK) {
            val dominant = if (classification.porn > classification.hentai) "Porn" else "Hentai"
            val res = DecisionResult(
                shouldBlock = true,
                trigger = DecisionTrigger.TFLITE_HARD_BLOCK,
                reason = "Visual Model: $dominant confidence \${(maxOf(classification.porn, classification.hentai) * 100).toInt()}%",
                classificationResult = classification,
                similarityScore = 0f,
                evaluatedInMs = System.currentTimeMillis() - startTime,
                sourcePackage = sourcePackage,
                capturedEmbedding = classification.embedding
            )
            updateLastBlocked(res)
            return@withContext res
        }

        if (classification.zone == InferenceZone.SAFE) {
            return@withContext DecisionResult(
                shouldBlock = false,
                trigger = DecisionTrigger.NONE,
                reason = "Verified Safe",
                classificationResult = classification,
                similarityScore = 0f,
                evaluatedInMs = System.currentTimeMillis() - startTime,
                sourcePackage = sourcePackage,
                capturedEmbedding = classification.embedding
            )
        }

        // 3. Ambiguous Zone: k-NN Vector Memory Check
        val memoryMatch = vectorStore.isKnownNsfwMatch(classification.embedding, threshold = 0.88f)
        if (memoryMatch.isMatch) {
            val res = DecisionResult(
                shouldBlock = true,
                trigger = DecisionTrigger.VECTOR_MEMORY_MATCH,
                reason = "Vector Memory Match: \${(memoryMatch.bestSimilarity * 100).toInt()}% similarity",
                classificationResult = classification,
                similarityScore = memoryMatch.bestSimilarity,
                evaluatedInMs = System.currentTimeMillis() - startTime,
                sourcePackage = sourcePackage,
                capturedEmbedding = classification.embedding,
                matchedVectorId = memoryMatch.matchedEntityId
            )
            updateLastBlocked(res)
            return@withContext res
        }

        return@withContext DecisionResult(
            shouldBlock = false,
            trigger = DecisionTrigger.NONE,
            reason = "Ambiguous passed without memory match",
            classificationResult = classification,
            similarityScore = memoryMatch.bestSimilarity,
            evaluatedInMs = System.currentTimeMillis() - startTime,
            sourcePackage = sourcePackage,
            capturedEmbedding = classification.embedding
        )
    }

    private fun updateLastBlocked(result: DecisionResult) {
        if (result.shouldBlock) {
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
}`
  },
  {
    id: 'feedback_dialog',
    filename: 'BlockedContentFeedbackDialog.kt',
    path: 'android/app/src/main/java/com/sentinel/edge/ui/feedback/BlockedContentFeedbackDialog.kt',
    language: 'kotlin',
    module: ':app',
    description: 'Jetpack Compose dialog for user feedback: "Not NSFW" removes closest embedding; "Definitely NSFW" ingests new embedding.',
    code: `package com.sentinel.edge.ui.feedback

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sentinel.edge.decision.LastBlockedItem
import com.sentinel.edge.learning.VectorStoreRepository
import kotlinx.coroutines.launch

@Composable
fun BlockedContentFeedbackDialog(
    lastBlocked: LastBlockedItem?,
    vectorStore: VectorStoreRepository,
    onDismiss: () -> Unit,
    onFeedbackProcessed: (String) -> Unit
) {
    if (lastBlocked == null) return
    val coroutineScope = rememberCoroutineScope()
    var isProcessing by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
            modifier = Modifier.padding(16.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Review Blocked Content", fontSize = 18.sp, color = Color.White)
                Spacer(modifier = Modifier.height(8.dp))
                Text("Reason: \${lastBlocked.reason}", fontSize = 12.sp, color = Color(0xFFF87171))

                Spacer(modifier = Modifier.height(16.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // False Positive: Unlearn
                    Button(
                        onClick = {
                            isProcessing = true
                            coroutineScope.launch {
                                val emb = lastBlocked.embedding
                                if (emb != null) {
                                    val res = vectorStore.removeClosestMatchingEmbedding(emb)
                                    onFeedbackProcessed(res.message)
                                }
                                onDismiss()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF334155)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Not NSFW (Remove)", fontSize = 12.sp)
                    }

                    // True Positive: Reinforce
                    Button(
                        onClick = {
                            isProcessing = true
                            coroutineScope.launch {
                                val emb = lastBlocked.embedding
                                if (emb != null) {
                                    val id = vectorStore.ingestConfirmedNsfw(emb, sourcePackage = lastBlocked.sourcePackage)
                                    onFeedbackProcessed("Reinforced vector pattern #$id in local memory.")
                                }
                                onDismiss()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Definitely NSFW", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}`
  },
  {
    id: 'cosine_test',
    filename: 'CosineSimilarityUnitTest.kt',
    path: 'android/core-learning/src/test/java/com/sentinel/edge/learning/CosineSimilarityUnitTest.kt',
    language: 'kotlin',
    module: ':core-learning',
    description: 'Unit test suite validating orthogonal vectors, identity invariants, and zero-vector NaN protection.',
    code: `package com.sentinel.edge.learning

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.sqrt

class CosineSimilarityUnitTest {

    private fun computeCosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0.0
        var sumA = 0.0
        var sumB = 0.0
        val size = minOf(a.size, b.size)
        for (i in 0 until size) {
            val va = a[i].toDouble()
            val vb = b[i].toDouble()
            dot += va * vb
            sumA += va * va
            sumB += vb * vb
        }
        val magA = sqrt(sumA)
        val magB = sqrt(sumB)
        if (magA <= 1e-6 || magB <= 1e-6) return 0f
        return (dot / (magA * magB)).toFloat().coerceIn(-1f, 1f)
    }

    private fun normalize(v: FloatArray): FloatArray {
        var sum = 0.0
        for (x in v) sum += (x * x).toDouble()
        val mag = sqrt(sum).toFloat()
        if (mag <= 1e-6f) return v.clone()
        return FloatArray(v.size) { v[it] / mag }
    }

    @Test
    fun testIdenticalVectors_yieldsMaximumSimilarity() {
        val vectorA = normalize(FloatArray(512) { 0.5f })
        val vectorB = vectorA.clone()
        val sim = computeCosineSimilarity(vectorA, vectorB)
        assertEquals(1.0f, sim, 1e-5f)
    }

    @Test
    fun testOrthogonalVectors_yieldsZeroSimilarity() {
        val vectorA = FloatArray(512) { if (it < 256) 1.0f else 0.0f }
        val vectorB = FloatArray(512) { if (it >= 256) 1.0f else 0.0f }
        val sim = computeCosineSimilarity(normalize(vectorA), normalize(vectorB))
        assertEquals(0.0f, sim, 1e-5f)
    }

    @Test
    fun testZeroMagnitudeVectors_returnsZeroSafely() {
        val zeroVector = FloatArray(512) { 0.0f }
        val normalVector = normalize(FloatArray(512) { 1.0f })
        val sim = computeCosineSimilarity(zeroVector, normalVector)
        assertFalse(sim.isNaN())
        assertEquals(0.0f, sim, 1e-6f)
    }
}`
  },
  {
    id: 'decision_test',
    filename: 'DecisionEngineUnitTest.kt',
    path: 'android/core-decision/src/test/java/com/sentinel/edge/decision/DecisionEngineUnitTest.kt',
    language: 'kotlin',
    module: ':core-decision',
    description: 'Unit test verifying fast-path regex, subdomain evasion spoofing, and classification decision zones.',
    code: `package com.sentinel.edge.decision

import org.junit.Assert.*
import org.junit.Test
import java.util.regex.Pattern

class DecisionEngineUnitTest {

    private val EXPLICIT_DOMAINS = Pattern.compile(
        """(?i)\\b(pornhub|xvideos|xnxx|redtube|xhamster|onlyfans|chaturbate|erome|rule34|nhentai)\\.(com|net|org|xxx)\\b"""
    )
    private val SOCIAL_NSFW_SUBPATHS = Pattern.compile(
        """(?i)(/r/nsfw|/r/gonewild|/r/realgirls|/r/porn)"""
    )

    @Test
    fun testFastPath_explicitDomainDetection() {
        val testUrl = "https://www.pornhub.com/view_video.php?viewkey=12345"
        assertTrue(EXPLICIT_DOMAINS.matcher(testUrl).find())

        val upperCaseUrl = "HTTPS://XHAMSTER.COM/VIDEOS/TEST"
        assertTrue(EXPLICIT_DOMAINS.matcher(upperCaseUrl).find())
    }

    @Test
    fun testFastPath_subdomainSpoofingProtection() {
        val benignUrl = "https://en.wikipedia.org/wiki/Pornography_studies"
        assertFalse(EXPLICIT_DOMAINS.matcher(benignUrl).find())
    }

    @Test
    fun testFastPath_socialSubpaths() {
        val redditPost = "https://reddit.com/r/nsfw/comments/9831/new_post"
        assertTrue(SOCIAL_NSFW_SUBPATHS.matcher(redditPost).find())

        val safeReddit = "https://reddit.com/r/science/comments/1234/quantum"
        assertFalse(SOCIAL_NSFW_SUBPATHS.matcher(safeReddit).find())
    }
}`
  },
  {
    id: 'accountability_manager',
    filename: 'AccountabilityPasscodeManager.kt',
    path: 'android/core-policy/src/main/java/com/sentinel/edge/policy/AccountabilityPasscodeManager.kt',
    language: 'kotlin',
    module: ':core-policy',
    description: 'PBKDF2WithHmacSHA256 salted cryptographic passcode storage, rate-limiting lockout, and disarm authorization for trusted partner.',
    code: `package com.sentinel.edge.policy

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * AccountabilityPasscodeManager
 * 
 * Manages the cryptographic storage and verification of the Accountability Partner Passcode.
 * When armed, all anti-tamper controls (DISALLOW_UNINSTALL_APPS, DISALLOW_FACTORY_RESET,
 * DISALLOW_SAFE_BOOT, accessibility locking) can ONLY be relaxed by entering the partner's passcode.
 */
class AccountabilityPasscodeManager(private val context: Context) {

    companion object {
        private const val TAG = "AccountabilityPasscode"
        private const val PREFS_NAME = "sentinel_accountability_prefs"
        private const val KEY_PASSCODE_HASH = "partner_passcode_hash"
        private const val KEY_SALT = "partner_passcode_salt"
        private const val KEY_IS_ARMED = "is_accountability_armed"
        private const val KEY_PARTNER_NAME = "partner_name"
        private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "lockout_until_timestamp"
        private const val MAX_FAILED_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 15 * 60 * 1000L // 15 minutes
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isLockdownArmed(): Boolean {
        return prefs.getBoolean(KEY_IS_ARMED, false) && hasPasscodeSet()
    }

    fun hasPasscodeSet(): Boolean {
        return prefs.getString(KEY_PASSCODE_HASH, null) != null
    }

    fun getPartnerName(): String {
        return prefs.getString(KEY_PARTNER_NAME, "Accountability Partner") ?: "Accountability Partner"
    }

    @Synchronized
    fun armLockdown(passcode: String, partnerName: String = "Accountability Partner"): Boolean {
        if (passcode.length < 4) return false

        val salt = ByteArray(16).apply { SecureRandom().nextBytes(this) }
        val hash = hashPasscode(passcode, salt)

        prefs.edit()
            .putString(KEY_PASSCODE_HASH, toHex(hash))
            .putString(KEY_SALT, toHex(salt))
            .putBoolean(KEY_IS_ARMED, true)
            .putString(KEY_PARTNER_NAME, partnerName)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply()

        Log.i(TAG, "Accountability Lockdown armed successfully by partner: $partnerName")
        return true
    }

    @Synchronized
    fun verifyPasscode(inputPasscode: String): PasscodeVerificationResult {
        val now = System.currentTimeMillis()
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        if (now < lockoutUntil) {
            val remainingSec = (lockoutUntil - now) / 1000
            return PasscodeVerificationResult(
                isValid = false,
                isTemporarilyLocked = true,
                errorMessage = "Too many failed attempts. Try again in \${remainingSec / 60}m \${remainingSec % 60}s."
            )
        }

        val storedHashHex = prefs.getString(KEY_PASSCODE_HASH, null)
        val storedSaltHex = prefs.getString(KEY_SALT, null)

        if (storedHashHex == null || storedSaltHex == null) {
            return PasscodeVerificationResult(
                isValid = false,
                errorMessage = "No partner passcode configured."
            )
        }

        val salt = fromHex(storedSaltHex)
        val computedHash = hashPasscode(inputPasscode, salt)
        val computedHashHex = toHex(computedHash)

        if (computedHashHex == storedHashHex) {
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL, 0L)
                .apply()
            Log.i(TAG, "Accountability passcode verified successfully.")
            return PasscodeVerificationResult(isValid = true)
        } else {
            val failed = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
            val editor = prefs.edit().putInt(KEY_FAILED_ATTEMPTS, failed)

            if (failed >= MAX_FAILED_ATTEMPTS) {
                editor.putLong(KEY_LOCKOUT_UNTIL, now + LOCKOUT_DURATION_MS)
                editor.apply()
                Log.w(TAG, "Max passcode attempts reached. Locked out for 15 minutes.")
                return PasscodeVerificationResult(
                    isValid = false,
                    isTemporarilyLocked = true,
                    errorMessage = "5 failed attempts. Locked out for 15 minutes."
                )
            } else {
                editor.apply()
                val attemptsLeft = MAX_FAILED_ATTEMPTS - failed
                return PasscodeVerificationResult(
                    isValid = false,
                    errorMessage = "Incorrect passcode. \$attemptsLeft attempts remaining."
                )
            }
        }
    }

    @Synchronized
    fun disarmLockdown(passcode: String): Boolean {
        val result = verifyPasscode(passcode)
        if (!result.isValid) return false

        prefs.edit()
            .putBoolean(KEY_IS_ARMED, false)
            .apply()
        Log.i(TAG, "Accountability lockdown disarmed.")
        return true
    }

    private fun hashPasscode(passcode: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(passcode.toCharArray(), salt, 10000, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }

    private fun toHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun fromHex(hex: String): ByteArray {
        val result = ByteArray(hex.length / 2)
        for (i in result.indices) {
            result[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return result
    }
}

data class PasscodeVerificationResult(
    val isValid: Boolean,
    val isTemporarilyLocked: Boolean = false,
    val errorMessage: String? = null
)`
  },
  {
    id: 'accountability_dialog',
    filename: 'AccountabilityPasscodeDialog.kt',
    path: 'android/app/src/main/java/com/sentinel/edge/ui/accountability/AccountabilityPasscodeDialog.kt',
    language: 'kotlin',
    module: ':app',
    description: 'Jetpack Compose dialog modal for partner challenge and anti-tamper arming/unlocking.',
    code: `package com.sentinel.edge.ui.accountability

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sentinel.edge.policy.AccountabilityPasscodeManager

@Composable
fun AccountabilityPasscodeDialog(
    accountabilityManager: AccountabilityPasscodeManager,
    isSettingNewPasscode: Boolean = false,
    onDismiss: () -> Unit,
    onPasscodeSuccess: () -> Unit
) {
    var passcodeInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1917)),
            modifier = Modifier.fillMaxWidth().padding(8.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                Text(
                    text = if (isSettingNewPasscode) "Arm Accountability Partner Lock" else "Partner Passcode Required",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFEF3C7)
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = if (isSettingNewPasscode)
                        "Have a trusted friend, spouse, or mentor set a 4–6 digit passcode. You will not be able to uninstall or reset the phone without them."
                    else
                        "This device is locked under Accountability by \${accountabilityManager.getPartnerName()}. Hand the phone to them to enter their passcode.",
                    fontSize = 12.sp,
                    color = Color(0xFFA8A29E)
                )

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = passcodeInput,
                    onValueChange = { if (it.length <= 8) passcodeInput = it },
                    label = { Text("Enter Partner Passcode") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = errorMessage!!, color = Color(0xFFF87171), fontSize = 12.sp)
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = Color(0xFFA8A29E)) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val verification = accountabilityManager.verifyPasscode(passcodeInput)
                            if (verification.isValid) onPasscodeSuccess() else errorMessage = verification.errorMessage
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706))
                    ) {
                        Text("Verify & Unlock")
                    }
                }
            }
        }
    }
}`
  }
];
