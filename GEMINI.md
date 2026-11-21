# CapyGuard (Antidegen / SentinelEdge) — AI Agent & STT Bug-Fix Guide

CapyGuard (`com.sentinel.edge`, root project `SentinelEdge`) is a 100% on-device Android content blocker and accountability companion with a Manifest V3 Browser Extension (`extension/`).

---

## 1. Speech-to-Text (STT) Dictation Interpreter Protocol

Incoming bug reports from testers are frequently **raw, unedited mobile voice-to-text dictations** containing filler words, run-on sentences, missing punctuation, spoken self-corrections (e.g., *"wait no it wasn't Chrome it was Instagram"*), and phonetic transcription errors.

### Step-by-Step Triage Before Touching Code
1. **Check Open PRs First (Duplicate Guard):**
   - Run `gh pr list --state open --json number,title,body,url` to see if an open Pull Request already addresses the same issue or bug.
   - If a matching open PR exists, comment its link on the issue and **exit immediately** without modifying any files.
2. **Normalize Spoken Dictation:**
   - Strip conversational filler (*"uh"*, *"um"*, *"like"*, *"hey so I was testing"*).
   - Resolve spoken self-corrections (*"wait no"*, *"I mean"*, *"actually scratch that"*) so only the tester's **final stated intent** is used.
   - Map phonetic STT transcriptions to real CapyGuard classes, UI screens, toggles, and permissions using the dictionary below.
3. **Post Understanding Summary Comment:**
   - If the bug report is actionable, post a single friendly comment on the issue before editing code:
     > **Got it—here is what I understood: [1-sentence summary] — [Target screen/service]. Working on a fix now!**
4. **Clarify When Unintelligible:**
   - If the dictation is unintelligible or missing which screen, app, or action broke, post **one** simple, plain-English follow-up question on the issue and **exit early** without touching code.

### Phonetic STT & Non-Technical Term Mapping Dictionary

| Spoken / STT Phrase | Actual CapyGuard Concept | Target Module & Source File(s) |
| :--- | :--- | :--- |
| *"cappy guard"*, *"copy guard"*, *"capybara app"*, *"sentinel edge"*, *"anti degen"* | **CapyGuard (`SentinelEdge`)** app | `android/app/src/main/java/com/sentinel/edge/` |
| *"home screen"*, *"main screen"*, *"zen dashboard"*, *"streak counter"*, *"zen shield screen"* | **Zen Shield Dashboard** (`SentinelDashboardScreen`) | `android/app/src/main/java/com/sentinel/edge/ui/SentinelDashboardScreen.kt`, `MainActivity.kt` |
| *"accessibility surface"*, *"accessibility service"*, *"screen reader"*, *"screen shield"*, *"tree scanner"*, *"a11y"* | **Accessibility Service** (`SentinelAccessibilityService`, `BIND_ACCESSIBILITY_SERVICE`) | `android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/SentinelAccessibilityService.kt`, `android/app/src/main/res/xml/accessibility_service_config.xml` |
| *"overlay widget"*, *"pop up blocker"*, *"capybara popup"*, *"block screen"*, *"zen guardian screen"*, *"allow button"*, *"redirect tab"* | **Fullscreen Block Overlay & Browser Tab Redirector** (`BlockOverlayManager`, `TYPE_ACCESSIBILITY_OVERLAY`) | `android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/BlockOverlayManager.kt` |
| *"dns shield"*, *"vpn blocker"*, *"sinkhole"*, *"one dot one dot one dot three"*, *"cloudflare"*, *"network blocker"* | **Local DNS Sinkhole VPN** (`SentinelDnsVpnService`, `BIND_VPN_SERVICE`, `1.1.1.3`) | `android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/SentinelDnsVpnService.kt` |
| *"partner pin"*, *"accountability lock"*, *"friend passcode"*, *"locked out for 15 minutes"*, *"pin dialog"* | **Accountability Partner Passcode Lock** (`AccountabilityPasscodeManager`, `AccountabilityPasscodeDialog`) | `android/core-policy/src/main/java/com/sentinel/edge/policy/AccountabilityPasscodeManager.kt`, `android/app/src/main/java/com/sentinel/edge/ui/accountability/AccountabilityPasscodeDialog.kt` |
| *"settings lock"*, *"self defense"*, *"can't uninstall"*, *"blocked my settings"*, *"force stop protection"* | **No-ADB Settings Self-Defense** (in `SentinelAccessibilityService` + `BlockOverlayManager`) | `android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/SentinelAccessibilityService.kt`, `BlockOverlayManager.kt` |
| *"adb lock"*, *"device owner"*, *"device admin"*, *"dpm"* | **Device Owner / Admin Anti-Tamper** (`PolicyEnforcementManager`, `SentinelDeviceAdminReceiver`) | `android/core-policy/src/main/java/com/sentinel/edge/policy/PolicyEnforcementManager.kt`, `SentinelDeviceAdminReceiver.kt` |
| *"incognito guard"*, *"private tab"*, *"three dot menu"*, *"secret mode"*, *"inprivate"* | **Incognito / Private Browsing Guard** (`isActiveIncognitoNode`, `isIncognitoLaunchClick`) | `android/core-decision/src/main/java/com/sentinel/edge/decision/DecisionEngine.kt`, `SentinelAccessibilityService.kt` |
| *"bikini shield"*, *"social feed shield"*, *"instagram explore"*, *"reels"*, *"tiktok"*, *"thirst trap"*, *"alt text"* | **Social Feed Bikini Shield & Meta AI Alt-Text Filter** (`META_AI_REVEALING_ALT_TEXT`, `SOCIAL_REVEALING_TRIGGERS`) | `android/core-decision/src/main/java/com/sentinel/edge/decision/DecisionEngine.kt` |
| *"night owl"*, *"night watch"*, *"late night mode"*, *"after 11pm"* | **Night Owl Zen Mode** (stricter thresholds 23:00–06:00) | `android/core-decision/src/main/java/com/sentinel/edge/decision/CustomFilterManager.kt`, `DecisionEngine.kt` |
| *"custom blocklist"*, *"whitelist"*, *"safe site"*, *"blocked word"*, *"custom filter"* | **Custom Blocklist & Whitelist Manager** (`CustomFilterManager`) | `android/core-decision/src/main/java/com/sentinel/edge/decision/CustomFilterManager.kt`, `SentinelDashboardScreen.kt` |
| *"false positive"*, *"not nsfw"*, *"feedback button"*, *"vector memory"*, *"knn"*, *"cosine similarity"* | **Feedback Calibration & k-NN Vector Memory** (`BlockedContentFeedbackDialog`, `VectorStoreRepository`) | `android/app/src/main/java/com/sentinel/edge/ui/feedback/BlockedContentFeedbackDialog.kt`, `android/core-learning/src/main/java/com/sentinel/edge/learning/VectorStoreRepository.kt` |
| *"ai model"*, *"tflite"*, *"mobile net"*, *"image scanner"*, *"screenshot"*, *"skin filter"*, *"dhash"* | **On-Device TFLite CNN & 4-Stage Visual Funnel** (`TFLiteEmbeddingEngine`) | `android/core-ml/src/main/java/com/sentinel/edge/ml/TFLiteEmbeddingEngine.kt`, `ClassificationResult.kt` |

---

## 2. Repository & Module Architecture

### Android Multi-Module Project (`android/`, JDK 17, Gradle 8.4, Min SDK 31, Target/Compile SDK 34)
- **`:app`** (`com.sentinel.edge`)
  - `SentinelApplication.kt` — App initialization.
  - `ui/MainActivity.kt` — Single-task launcher & `ACTION_FEEDBACK` deep-link handler.
  - `ui/SentinelDashboardScreen.kt` — Jetpack Compose Zen Shield dashboard (status badges, Zen streak, Accessibility & Battery setup, Partner Passcode Lock, Smart Zen Guard toggles, Custom Blocklist/Whitelist, Feedback Calibration, 6-Point Self-Test, Collapsible ADB Device Owner section).
  - `ui/accountability/AccountabilityPasscodeDialog.kt` — Partner PIN setup & verification modal.
  - `ui/feedback/BlockedContentFeedbackDialog.kt` — False-positive / true-positive vector calibration modal.
- **`:core-common`** (`com.sentinel.edge.common`)
  - `EncryptedPrefsStore.kt` — Shared encrypted `SharedPreferences` helper used across `:core-decision` and `:core-policy`.
- **`:core-interceptor`** (`com.sentinel.edge.interceptor`)
  - `SentinelAccessibilityService.kt` — Real-time `AccessibilityNodeInfo` 3-channel semantic inspector (URL bar, media alt-text, body text), structural WebView/Ad-SDK detector, 4-stage visual screenshot funnel (`takeScreenshot` API 31+), Incognito Guard, and Settings Self-Defense.
  - `BlockOverlayManager.kt` — Injects fullscreen `TYPE_ACCESSIBILITY_OVERLAY` Capybara Zen Guardian view, performs smart browser tab redirection (`Browser.EXTRA_APPLICATION_ID` to `https://www.google.com`), and handles in-overlay feedback & Partner PIN unlock.
  - `SentinelDnsVpnService.kt` — Split-tunnel `VpnService` routing only `10.111.222.2/32` DNS queries locally, returning instant `NXDOMAIN` for adult/ad-network/custom-blocked domains and forwarding allowed queries to Cloudflare Family (`1.1.1.3:53`).
- **`:core-decision`** (`com.sentinel.edge.decision`)
  - `DecisionEngine.kt` — Multi-layer risk fusion: Fast-Path URL/Text/Alt-Text heuristics (<1ms), TFLite visual inference, and k-NN vector cosine similarity (>0.88).
  - `CustomFilterManager.kt` — SharedPreferences persistence with in-memory `@Volatile` caches for custom blocked terms, whitelisted domains, Zen guard toggles, and streak counters.
- **`:core-ml`** (`com.sentinel.edge.ml`)
  - `TFLiteEmbeddingEngine.kt` — TFLite interpreter running GantMan's quantized MobileNetV2 NSFW weights (bundled under the filename `mobilenet_v3_nsfw_quant.tflite`, 2-thread XNNPACK CPU) outputting 5-class probabilities (`[Neutral, Sexy, Porn, Hentai, Drawings]`) + 512-dim L2-normalized embedding vector, with pre-allocated `DirectByteBuffer` and 64-bit `dHash` frame-diff gating.
  - `ClassificationResult.kt` — `InferenceZone` (`SAFE`, `AMBIGUOUS`, `HARD_BLOCK`) and classification data types.
- **`:core-learning`** (`com.sentinel.edge.learning`)
  - `VectorStoreRepository.kt`, `VectorMemoryDao.kt`, `VectorMemoryDatabase.kt`, `BlockedEmbeddingEntity.kt` — Room database & k-NN cosine similarity search for on-device learning.
- **`:core-policy`** (`com.sentinel.edge.policy`)
  - `AccountabilityPasscodeManager.kt` — PBKDF2-HMAC-SHA256 salted passcode storage with 5-attempt / 15-minute brute-force lockout.
  - `PolicyEnforcementManager.kt`, `SentinelDeviceAdminReceiver.kt` — Optional ADB Device Owner (`DevicePolicyManager`) lockdown controls.

### MV3 Browser Extension & Shared TS Core (`extension/src/core/`)
- `extension/src/core/simulatorEngine.ts` — TypeScript mirror of `DecisionEngine.kt` (must stay in behavioral parity with Android fast-path rules).
- `extension/src/core/vectorMath.ts` — Cosine similarity & k-NN math mirror.
- `extension/src/core/partnerToken.ts` — Offline partner unlock token generator/verifier (parity with `AccountabilityPasscodeManager.kt`).
- `extension/src/core/sentinel.ts` — Shared types, defaults, and constants for the MV3 extension.

---

## 3. Build, Lint & Test Commands

### Android Commands (run from `android/` directory)
```bash
# Run unit tests across all modules and assemble the debug APK
./gradlew testDebugUnitTest :app:assembleDebug --stacktrace

# Run Detekt static analysis and all unit tests
./gradlew detekt test --continue
```
- **Output Debug APK Path:** `android/app/build/outputs/apk/debug/app-debug.apk`

### Extension & Guardrail Commands (run from repository root)
```bash
# Check architectural guardrails (core-* module isolation, no GlobalScope, no TS escape hatches)
npm run check:guardrails

# Full MV3 extension & shared core unit test suite (run if extension/ or shared decision rules were modified)
npm test
```

---

## 4. Strict Engineering & Safety Guardrails

1. **Minimal Diffs:** Modify only the files directly required to fix the reported bug and add/update a unit test covering the fix.
2. **Core Module Isolation (`scripts/check-guardrails.mjs`):**
   - `core-*` modules (`:core-common`, `:core-decision`, `:core-interceptor`, `:core-learning`, `:core-ml`, `:core-policy`) must **never** depend on `:app` or import `androidx.compose.*`.
   - Never use `GlobalScope` in Kotlin; always use structured `CoroutineScope` (`serviceScope`, `overlayScope`, etc.).
3. **Android Lifecycle & Memory Safety:**
   - Always recycle temporary `Bitmap` and close `HardwareBuffer` / `ParcelFileDescriptor` instances in `finally` blocks.
   - Always guard `AccessibilityNodeInfo` traversal against nulls and exceptions.
   - Ensure `WindowManager` overlay views (`BlockOverlayManager`) are added/removed on the main thread (`mainHandler.post`) and guarded by `isOverlayShowing`.
4. **Never Push Directly to `main`:**
   - Always create a dedicated fix branch (e.g., `fix/issue-<number>`), verify compilation and unit tests, and open a Pull Request referencing `Fixes #<issue_number>`.
   - Do **not** bump `versionCode`, `versionName`, `package.json`, `extension/manifest.json`, or `CHANGELOG.md` inside automated bug-fix PRs unless explicitly instructed.
