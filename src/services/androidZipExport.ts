import JSZip from 'jszip';
import { ANDROID_SOURCE_FILES } from '../data/sourceCodeFiles';

export interface AndroidZipExportOptions {
  filename?: string;
}

export async function downloadAndroidStudioZip(
  options: AndroidZipExportOptions = {},
): Promise<void> {
  const { filename = 'CapyGuard-SentinelEdge-Android.zip' } = options;
  const zip = new JSZip();

  for (const file of ANDROID_SOURCE_FILES) {
    zip.file(file.path, file.code);
  }

  zip.file(
    'android/settings.gradle.kts',
    `pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "SentinelEdge"
include(":app")
include(":core-policy")
include(":core-interceptor")
include(":core-ml")
include(":core-learning")
include(":core-decision")
`,
  );

  zip.file(
    'android/build.gradle.kts',
    `// Top-level build file for CapyGuard (SentinelEdge) Android project
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.ksp) apply false
}
`,
  );

  zip.file(
    'android/gradle.properties',
    `org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
android.enableJetifier=true
kotlin.code.style=official
android.nonTransitiveRClass=true
`,
  );

  zip.file(
    'android/ANTIGRAVITY_PROMPT.md',
    `# Anti-Gravity Project Manifest: CapyGuard (SentinelEdge)

**System Architecture:** Production-Grade Anti-Tamper On-Device ML Content Blocker
**Target Platform:** Android 12+ (API Level 31 to 34), Jetpack Compose, Kotlin Coroutines & Flow
**ML Inference:** On-Device TensorFlow Lite (MobileNetV3 Dual-Tensor: Logits + 512-dim Embedding)
**Memory Engine:** Room SQLite On-Device k-NN Vector Memory Store (ARM NEON SIMD Cosine Similarity)
**Network Policy:** Zero Network Egress (No android.permission.INTERNET)

## Modules
- :core-policy (DPM, Device Owner, AccountabilityPasscodeManager)
- :core-interceptor (AccessibilityService, 1.5 FPS throttled capture)
- :core-ml (TFLite MobileNetV3 dual output)
- :core-learning (Room Vector Store with SIMD Cosine Similarity)
- :core-decision (Pipeline Coordinator)
- :app (Compose UI & Feedback Loop)

## Device Owner Setup
adb install -r -g app-release.apk
adb shell dpm set-device-owner com.sentinel.edge/.policy.SentinelDeviceAdminReceiver
`,
  );

  zip.file(
    'android/README.md',
    `# CapyGuard (SentinelEdge Engine)
Production-grade, anti-tamper on-device adult content blocker for Android 12+ (API 31+).

## Quick Build & Run
1. Open this directory in Android Studio (Iguana, Koala, Ladybug, or newer).
2. Build Debug APK: Build > Build Bundle(s) / APK(s) > Build APK(s) or run:
   ./gradlew assembleDebug
3. Install onto phone:
   adb install -r -g app/build/outputs/apk/debug/app-debug.apk
4. Provision Device Owner via ADB:
   adb shell dpm set-device-owner com.sentinel.edge/.policy.SentinelDeviceAdminReceiver
5. Enable Accessibility Service in phone Settings > Accessibility > CapyGuard Zen Shield.

## Modules
- \`:app\`: Main activity, Jetpack Compose dashboard, feedback UI dialogs
- \`:core-policy\`: DeviceAdminReceiver & DevicePolicyManager lockdown, AccountabilityPasscodeManager
- \`:core-interceptor\`: Throttled AccessibilityService & screenshot capture
- \`:core-ml\`: MobileNetV3 dual-output TFLite backbone (logits + 512-dim embedding)
- \`:core-learning\`: Room SQLite VectorMemoryDatabase with k-NN Cosine Similarity
- \`:core-decision\`: Multi-tiered pipeline coordinator
`,
  );

  const content = await zip.generateAsync({ type: 'blob' });
  const url = URL.createObjectURL(content);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  link.click();
  URL.revokeObjectURL(url);
}
