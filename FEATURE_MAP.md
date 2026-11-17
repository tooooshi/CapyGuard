# CapyGuard (Antidegen) Feature Map

User-facing features mapped to exact source files, UI entrypoints, and verification commands so coding agents do not guess where behavior lives.

| Feature | Web Simulator (`src/`) | Android (`android/`) | Verification |
| :--- | :--- | :--- | :--- |
| **Multi-Layer Decision Pipeline** (Fast-Path Text, TFLite Hard Block, k-NN Vector Memory, Social Feed Shield) | `src/services/simulatorEngine.ts` | `android/core-decision/src/main/java/com/sentinel/edge/decision/DecisionEngine.kt` | `npm test` (`simulatorEngine.test.ts`, `decisionParity.test.ts`), `gradle test` (`DecisionEngineUnitTest.kt`) |
| **Vector Math & k-NN Memory Bank** | `src/services/vectorMath.ts`, `src/components/VectorMemoryBank.tsx` | `android/core-learning/src/main/java/com/sentinel/edge/learning/VectorStoreRepository.kt`, `VectorMemoryDao.kt` | `npm test`, `gradle test` (`CosineSimilarityUnitTest.kt`) |
| **On-Device TFLite / Spatial Descriptor** | `src/services/simulatorEngine.ts` (mock probabilities) | `android/core-ml/src/main/java/com/sentinel/edge/ml/TFLiteEmbeddingEngine.kt`, `ClassificationResult.kt` | `python3 scripts/tflite_pixel_benchmark.py` |
| **Instagram Agent Feed Benchmark** | `src/services/instagramBenchmark.ts`, `src/components/PhoneSimulator.tsx` (`Agent Feed` mode) | `android/core-decision/.../DecisionEngine.kt` | `npm test` (`instagramBenchmark.test.ts`) |
| **Live Phone Simulator & Block Overlay** | `src/components/PhoneSimulator.tsx`, `src/components/PipelineInspector.tsx` | `android/core-interceptor/.../SentinelAccessibilityService.kt`, `BlockOverlayManager.kt` | `npm run test:e2e` (`e2e/simulator.spec.ts`) |
| **DNS / VPN Content Filtering** | `src/components/AntiTamperTerminal.tsx` | `android/core-interceptor/.../SentinelDnsVpnService.kt` | `gradle :app:assembleDebug` |
| **Accountability Partner Passcode Lock** | `src/components/AccountabilityLockoutModal.tsx` | `android/core-policy/.../AccountabilityPasscodeManager.kt`, `android/app/.../AccountabilityPasscodeDialog.kt` | `npm run test:e2e`, `gradle :app:connectedDebugAndroidTest` |
| **Device Owner & Anti-Tamper Policies** | `src/components/AntiTamperTerminal.tsx` | `android/core-policy/.../PolicyEnforcementManager.kt`, `SentinelDeviceAdminReceiver.kt` | `gradle :app:connectedDebugAndroidTest` |
| **False-Positive / True-Positive Feedback** | `src/components/FeedbackModal.tsx` | `android/app/.../BlockedContentFeedbackDialog.kt` | `npm test`, `gradle :app:connectedDebugAndroidTest` |
| **Dashboard & Primary Navigation** | `src/App.tsx` (6 tabs: `Live Simulator`, `Test on Physical Phone`, `Test & Optimization Lab`, `Vector Memory Bank`, `Anti-Tamper & ADB`, `Source Architecture`) | `android/app/.../MainActivity.kt`, `SentinelDashboardScreen.kt` | `npm run test:e2e`, `SentinelDashboardInstrumentedTest.kt` |
