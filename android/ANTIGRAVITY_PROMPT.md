# Anti-Gravity Project Manifest: CapyGuard (SentinelEdge)

**System Architecture:** Production-Grade Anti-Tamper On-Device ML Content Blocker
**Target Platform:** Android 12+ (API Level 31 to 34), Jetpack Compose, Kotlin Coroutines & Flow
**ML Inference:** On-Device TensorFlow Lite (MobileNetV3 Dual-Tensor: Logits + 512-dim Embedding)
**Memory Engine:** Room SQLite On-Device k-NN Vector Memory Store (ARM NEON SIMD Cosine Similarity)
**Network Policy:** Zero Network Egress (No `android.permission.INTERNET`)

---

## 1. Architectural Modules Overview

### `:core-policy` (Anti-Tamper & Administrative Lockdown)
- `SentinelDeviceAdminReceiver.kt`: Direct Boot aware DeviceAdminReceiver registered via ADB Device Owner.
- `PolicyEnforcementManager.kt`: Enforces `DISALLOW_UNINSTALL_APPS`, `DISALLOW_FACTORY_RESET`, `DISALLOW_SAFE_BOOT`, and lockouts.
- `AccountabilityPasscodeManager.kt`: Cryptographic salted PBKDF2 (`PBKDF2WithHmacSHA256`) passcode storage, 5-attempt rate limit, 15-minute lockout cooldown. Enables partner-only policy relaxation.

### `:core-interceptor` (OS Interception & Screen Capture)
- `SentinelAccessibilityService.kt`: Event-driven throttled screen capture (1.0–1.5 FPS ceiling) on `TYPE_WINDOW_CONTENT_CHANGED` and `TYPE_VIEW_SCROLLED`.
- `BlockOverlayManager.kt`: Immediate fullscreen `WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY` displaying the Capybara Zen Shield and feedback triggers.

### `:core-ml` (TFLite Inference & Feature Extraction)
- `TFLiteEmbeddingEngine.kt`: Direct native bytebuffer inference with dual output tensors:
  - Output 0: Softmax probabilities `[Neutral, Sexy, Porn, Hentai, Drawings]`.
  - Output 1: 512-dimensional penultimate visual embedding.
- `ClassificationResult.kt`: Decision zone categorizer (`SAFE`, `AMBIGUOUS`, `HARD_BLOCK`).

### `:core-learning` (Edge Vector Memory & k-NN Adaptive Loop)
- `VectorMemoryDatabase.kt` & `VectorMemoryDao.kt`: Room SQLite database storing 512-dim FloatArray embeddings as compact 2048-byte BLOBs.
- `VectorStoreRepository.kt`: On-device k-NN Cosine Similarity engine with 4-way unrolled ARM NEON SIMD dot-product math.
- Feedback calibration: "Not NSFW" removes false-positive vectors from database; "Definitely NSFW" ingests true-positive embeddings into local Room memory.

### `:core-decision` (Pipeline Coordinator)
- `DecisionEngine.kt`: Multi-tiered evaluation coordinator executing fast-path URL/regex checks before triggering hardware buffer capture and TFLite inference.

### `:app` (Jetpack Compose UI)
- `SentinelDashboardScreen.kt`: Administrative oversight, policy status toggles, vector memory inspector, and ADB provisioning console.
- `AccountabilityPasscodeDialog.kt`: Jetpack Compose modal for partner passcode challenge.
- `BlockedContentFeedbackDialog.kt`: Feedback dialog for false-positive purge and true-positive ingestion.

---

## 2. ADB Device Owner Provisioning Commands
```bash
# 1. Install debug or release APK with all runtime permissions granted
adb install -r -g app-debug.apk

# 2. Set Device Owner (Requires device with no active Google/user accounts)
adb shell dpm set-device-owner com.sentinel.edge/.policy.SentinelDeviceAdminReceiver

# 3. Verify active device policies and user restrictions
adb shell dumpsys device_policy | grep "com.sentinel.edge"
adb shell dumpsys user | grep -E "no_uninstall_apps|no_safe_boot|no_factory_reset"
```

## 3. Anti-Gravity Ingestion Instructions
1. Import all modules under `:core-policy`, `:core-interceptor`, `:core-ml`, `:core-learning`, `:core-decision`, and `:app`.
2. Ensure Android Gradle Plugin `>= 8.2.0` and Kotlin `>= 1.9.20`.
3. Model asset placement: copy quantized MobileNetV3 model to `android/app/src/main/assets/mobilenet_v3_nsfw_quant.tflite`.
4. Run `./gradlew test` to execute `CosineSimilarityUnitTest` and `DecisionEngineUnitTest`.
