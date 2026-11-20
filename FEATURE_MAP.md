# CapyGuard (Antidegen) Feature Map

User-facing features mapped to exact source files, UI entrypoints, and verification commands so coding agents do not guess where behavior lives.

| Feature | Extension & Shared TS Core (`extension/`) | Android (`android/`) | Verification |
| :--- | :--- | :--- | :--- |
| **Multi-Layer Decision Pipeline** (Fast-Path Text, TFLite Hard Block, k-NN Vector Memory, Social Feed Shield) | `extension/src/core/simulatorEngine.ts`, `extension/src/engine.ts` | `android/core-decision/src/main/java/com/sentinel/edge/decision/DecisionEngine.kt` | `npm test` (`simulatorEngine.test.ts`, `decisionParity.test.ts`), `gradle test` (`DecisionEngineUnitTest.kt`) |
| **Vector Math & k-NN Memory Bank** | `extension/src/core/vectorMath.ts`, `extension/src/vectorStore.ts` | `android/core-learning/src/main/java/com/sentinel/edge/learning/VectorStoreRepository.kt`, `VectorMemoryDao.kt` | `npm test`, `gradle test` (`CosineSimilarityUnitTest.kt`) |
| **On-Device TFLite / Spatial Descriptor** | `extension/src/core/simulatorEngine.ts` (mock probabilities) | `android/core-ml/src/main/java/com/sentinel/edge/ml/TFLiteEmbeddingEngine.kt`, `ClassificationResult.kt` | `python3 scripts/tflite_pixel_benchmark.py` |
| **Live Block Overlay & Content Inspection** | `extension/src/content.ts`, `extension/src/blocked.ts` | `android/core-interceptor/.../SentinelAccessibilityService.kt`, `BlockOverlayManager.kt` | `npm run test:e2e` (`e2e/extension.spec.ts`) |
| **DNS / VPN Content Filtering** | — (Android-only) | `android/core-interceptor/.../SentinelDnsVpnService.kt` | `gradle :app:assembleDebug` |
| **Accountability Partner Passcode Lock** | `extension/src/options.ts` | `android/core-policy/.../AccountabilityPasscodeManager.kt`, `android/app/.../AccountabilityPasscodeDialog.kt` | `npm run test:e2e`, `gradle :app:connectedDebugAndroidTest` |
| **Device Owner & Anti-Tamper Policies** | — (Android-only) | `android/core-policy/.../PolicyEnforcementManager.kt`, `SentinelDeviceAdminReceiver.kt` | `gradle :app:connectedDebugAndroidTest` |
| **False-Positive / True-Positive Feedback** | `extension/src/blocked.ts` | `android/app/.../BlockedContentFeedbackDialog.kt` | `npm test`, `gradle :app:connectedDebugAndroidTest` |
| **Dashboard & Primary Navigation** | `extension/src/popup.ts`, `extension/src/options.ts` | `android/app/.../MainActivity.kt`, `SentinelDashboardScreen.kt` | `SentinelDashboardInstrumentedTest.kt` |
| **Offline Partner Unlock & Policy Export (P1.1)** | `extension/src/core/partnerToken.ts` | `android/core-policy/.../AccountabilityPasscodeManager.kt`, `android/core-decision/.../CustomFilterManager.kt`, `android/app/.../AccountabilityPasscodeDialog.kt` | `npm test` (`partnerTokenParity.test.ts`), `AccountabilityPasscodeManagerUnitTest.kt`, `CustomFilterPolicyUnitTest.kt` |
| **Opt-In Partner Webhook Alerts (P1.2)** | — (Android-only) | `android/core-policy/.../WebhookPayloadFormatter.kt`, `WebhookHttpDispatcher.kt`, `PartnerWebhookManager.kt`, `android/app/.../PartnerHeartbeatWorker.kt`, `SentinelAccessibilityService.kt` | `./gradlew :core-policy:testDebugUnitTest` (`WebhookPayloadAndDispatchTest.kt`) |
| **Community Blocklist Subscriptions (P1.3)** | — (Android-only) | `android/core-decision/.../CommunityBlocklist.kt`, `CustomFilterManager.kt`, `DecisionEngine.kt`, `SentinelDnsVpnService.kt`, `android/app/.../CommunityBlocklistWorker.kt` | `./gradlew :core-decision:testDebugUnitTest` (`CommunityBlocklistTest.kt`) |
| **Encrypted On-Device Storage (`:core-common`)** | `chrome.storage.local` | `android/core-common/src/main/java/com/sentinel/edge/common/EncryptedPrefsStore.kt` | `npm run check:guardrails`, `./gradlew :core-common:testDebugUnitTest` |
