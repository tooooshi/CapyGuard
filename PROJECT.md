# Project: CapyGuard Scripture App Gate Website Selection

## Architecture
CapyGuard (`com.sentinel.edge`) enforces on-device digital wellbeing and accountability across Android and browser extension.
This feature extends the Scripture App Gate (which currently intercepts distraction app launches until a scripture passage is read) to support selecting distraction websites (e.g., `reddit.com`, `x.com`, `youtube.com`, `instagram.com`).

### Component Flow
1. **Decision & Persistence Layer (`:core-decision`)**:
   - `ScriptureGateManager` manages storage of `scripture_gated_websites`, domain normalization, matching rules (`host == domain || host.endsWith(".$domain")`), suggested distraction websites, and website unlock passes with expiration tracking (`scripture_website_unlock_expirations_json`).
2. **Interception & Overlay Layer (`:core-interceptor`)**:
   - `SentinelAccessibilityService` inspects the foreground browser's URL omnibox/search node via `AccessibilityTreeInspector` and `InspectionThrottleController`.
   - When a foreground URL matches a gated website, `SentinelAccessibilityService` invokes `BlockOverlayManager.showScriptureGateOverlay(sourcePackage, targetWebsite = domain)`.
   - `BlockOverlayManager` renders the scripture gate overlay, displaying the website domain. If the user dismisses / returns home, `redirectBrowserTabToSafePage` redirects the tab to `https://www.google.com` to prevent re-interception loops.
   - When the user taps "Read Scripture to Unlock", an intent is sent to `MainActivity` with `extra_gated_website`.
3. **UI & Accountability Layer (`:app`)**:
   - `ScriptureGateCard.kt` adds a segmented sub-tab selector (`Apps` vs `Websites`), suggested distraction website chips, custom website input with domain normalization, and custom website chips.
   - `ScriptureGateUiController.kt` exposes `gatedWebsites` and guards website un-gating with Partner PIN verification (`requirePartnerUnlockOrRun`).
   - `MainActivity.kt` and `ScriptureReaderDialog.kt` handle `extra_gated_website`. Upon successful reading, `ScriptureGateManager.grantWebsiteUnlockPass(domain)` unlocks the site, and the browser is re-launched to the target website.

## Feature Inventory
| # | Feature | Description | Milestone | Source |
|---|---------|-------------|-----------|--------|
| 1 | Website Persistence & Pass Lifecycle | Storage, normalization, matching, passes in `ScriptureGateManager` | M1 | Survey 1, 3 |
| 2 | Browser URL Interception & Safe Overlay | Omnibox detection, overlay display, safe redirect on return home | M1 | Survey 1, 3 |
| 3 | Compose UI & Partner PIN Protection | Segmented tabs, chips, domain input, partner lock in `ScriptureGateCard` & `UiController` | M1 | Survey 2 |
| 4 | Reader Dialog Unlock & Browser Resumption | Target website display, granting unlock pass, redirecting to browser | M1 | Survey 1, 2, 3 |
| 5 | Unit Tests & Architectural Guardrails | Comprehensive tests in `:core-decision`, `:core-interceptor`, `:app`, detekt & guardrails | M1 | Survey 1, 2, 3 |

## Milestones
| # | Name | Scope | Dependencies | Status |
|---|------|-------|-------------|--------|
| 1 | Scripture Gate Website Selection | Full end-to-end integration across core-decision, core-interceptor, app UI, and tests | None | DONE |

### Milestone 1 Key Outputs
- Modified Files:
  - `android/core-decision/src/main/java/com/sentinel/edge/decision/ScriptureGateManager.kt`
  - `android/core-decision/src/test/java/com/sentinel/edge/decision/ScriptureGateUnitTest.kt`
  - `android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/SentinelAccessibilityService.kt`
  - `android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/BlockOverlayManager.kt`
  - `android/app/src/main/java/com/sentinel/edge/ui/screens/ScriptureGateCard.kt`
  - `android/app/src/main/java/com/sentinel/edge/ui/screens/ShieldTab.kt`
  - `android/app/src/main/java/com/sentinel/edge/ui/SentinelDashboardScreen.kt`
  - `android/app/src/main/java/com/sentinel/edge/ui/ScriptureGateUiController.kt`
  - `android/app/src/main/java/com/sentinel/edge/ui/MainActivity.kt`
  - `android/app/src/main/java/com/sentinel/edge/ui/scripture/ScriptureReaderDialog.kt`
- Test & Verification Results:
  - Unit tests: 28/28 passed (`./gradlew testDebugUnitTest`)
  - Detekt static analysis: 0 code smells, 0 violations (`./gradlew detekt`)
  - Architectural guardrails: 100% compliant (`npm run check:guardrails`)
  - Debug APK built: `android/app/build/outputs/apk/debug/app-debug.apk`
  - Gate verdicts: Reviewer 1 (APPROVE), Reviewer 2 (APPROVE), Challenger 1 (APPROVE), Challenger 2 (APPROVE), Auditor 1 (CLEAN).

## Interface Contracts
### `:core-decision` (`ScriptureGateManager`)
- `getGatedWebsites(): Set<String>`
- `addGatedWebsite(domain: String)`
- `removeGatedWebsite(domain: String)`
- `isWebsiteGated(domain: String): Boolean`
- `findMatchingGatedWebsite(urlOrHost: String): String?`
- `shouldGateWebsite(urlOrHost: String, nowMs: Long = System.currentTimeMillis()): Boolean`
- `grantWebsiteUnlockPass(domain: String, nowMs: Long = System.currentTimeMillis())`
- `isWebsiteCurrentlyUnlocked(domain: String, nowMs: Long = System.currentTimeMillis()): Boolean`
- `getRemainingWebsiteUnlockSeconds(domain: String, nowMs: Long = System.currentTimeMillis()): Long`
- `SUGGESTED_DISTRACTION_WEBSITES: List<SuggestedDistractionWebsite>`

### `:core-interceptor` (`BlockOverlayManager`)
- `showScriptureGateOverlay(sourcePackage: String, passDurationMinutes: Int, minReadSeconds: Int, targetWebsite: String? = null, onBeforeTransition: () -> Unit)`

### `:app` (`ScriptureGateUiController` & UI)
- `gatedWebsites: Set<String>`
- `toggleGatedWebsite(domain: String, wantGated: Boolean)` (enforces partner PIN unlock on remove)
- `EXTRA_GATED_WEBSITE = "extra_gated_website"` in `MainActivity` and `ScriptureReaderDialog`

## Code Layout
- `android/core-decision/src/main/java/com/sentinel/edge/decision/ScriptureGateManager.kt`
- `android/core-decision/src/test/java/com/sentinel/edge/decision/ScriptureGateUnitTest.kt`
- `android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/SentinelAccessibilityService.kt`
- `android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/BlockOverlayManager.kt`
- `android/app/src/main/java/com/sentinel/edge/ui/screens/ScriptureGateCard.kt`
- `android/app/src/main/java/com/sentinel/edge/ui/screens/ShieldTab.kt`
- `android/app/src/main/java/com/sentinel/edge/ui/SentinelDashboardScreen.kt`
- `android/app/src/main/java/com/sentinel/edge/ui/ScriptureGateUiController.kt`
- `android/app/src/main/java/com/sentinel/edge/ui/MainActivity.kt`
- `android/app/src/main/java/com/sentinel/edge/ui/scripture/ScriptureReaderDialog.kt`
