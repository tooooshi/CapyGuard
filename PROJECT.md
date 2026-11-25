# Project: CapyGuard Issue #19 Whitelist/Unlearn Fix, Browser Search-Bar Tightening, Bot Repair & v0.19.2 Release

## Architecture
CapyGuard (`com.sentinel.edge`) enforces on-device digital wellbeing and accountability across Android and browser extension.
This release resolves Issue #19 (whitelisting safe domains containing explicit domain text in body), tightens mid-typing browser search interception, repairs the GitHub Actions automated issue bug fixer bot, and delivers the `v0.19.2` (`versionCode = 52`) release.

### Component Flow
1. **Decision & Persistence Layer (`:core-decision` & `extension/src/core/`)**:
   - `DecisionPatterns.kt`: Add standalone `\bporn\b` to `EXPLICIT_KEYWORDS`. Prevent `extractWhitelistDomainCandidate` from suggesting explicit adult domains.
   - `DecisionEngine.kt`: Split explicit domain matching into URL bar (`matchedUrlExplicitDomain`) vs Body Text (`matchedBodyExplicitDomain`). Pre-calculate `isWhitelistedDomain`. Body text explicit domains are allowed ONLY when the URL host is explicitly whitelisted. URL bar explicit domains are unconditionally blocked.
   - `CustomFilterManager.kt`: Use `.commit()` in `addWhitelistedDomain` and `removeWhitelistedDomain` for synchronous persistence.
   - `simulatorEngine.ts`: Mirror Kotlin logic in TypeScript core for full parity.
2. **UI & Feedback Layer (`:app`)**:
   - `BlockedContentFeedbackDialog.kt`: On "Not NSFW (Unlearn)" for fast-path blocks, safely whitelist valid non-explicit domain candidates and notify user.
3. **Interception & Throttle Layer (`:core-interceptor`)**:
   - `accessibility_service_config.xml`: Add `typeViewTextChanged`.
   - `SentinelAccessibilityService.kt`: Support `TYPE_VIEW_TEXT_CHANGED` strictly scoped to browser packages (`isBrowserPkg`).
   - `InspectionThrottleController.kt`: Debounce `TYPE_VIEW_TEXT_CHANGED` and schedule trailing browser inspection.
4. **CI & Repo Hygiene (`.github/` & `.gitignore`)**:
   - `.gitignore`: Add `.gemini/` and `android/local.properties`.
   - `issue-bug-fixer.yml`: Add `gh auth login`, write `android/local.properties`, clean temp files before rescue commit, bump maxSessionTurns to 35 and timeout to 25m.
   - Cleanup: Close stale PR #20 and delete branch `fix/issue-19`.
5. **Release & CI Gate**:
   - Version bump `v0.19.2` (`versionCode = 52`) across `build.gradle.kts`, `package.json`, `manifest.json`, `CHANGELOG.md`.
   - Pre-Release Android CI Gate via PR to `main` referencing `Fixes #19`.

## Feature Inventory
| # | Feature | Description | Milestone | Source |
|---|---------|-------------|-----------|--------|
| 1 | Decision Engine Whitelist & Keyword Tightening | Explicit domain body-text whitelist bypass, standalone `\bporn\b`, non-explicit domain candidate extraction in Kotlin + TS | M1 | implementation_plan §1 |
| 2 | Feedback Dialog Safe Unlearn-to-Whitelist | Safe domain whitelisting on "Not NSFW" fast-path blocks in `BlockedContentFeedbackDialog.kt` | M1 | implementation_plan §2 |
| 3 | Browser Search-Bar Mid-Typing Interception | `typeViewTextChanged` in service config, scoped to browser packages in service & throttle controller | M1 | implementation_plan §3 |
| 4 | GitHub Bot Workflow Hardening & Cleanup | `issue-bug-fixer.yml` auth login & local.properties, `.gitignore`, close PR #20 and delete `fix/issue-19` | M1 | implementation_plan §4 |
| 5 | Version Release & Pre-Release Android CI Gate | Bump to `v0.19.2` (vc 52), run local checks, push branch, PR to `main`, wait for CI checks, merge & tag | M2 | implementation_plan §5 |

## Milestones
| # | Name | Scope | Dependencies | Status |
|---|------|-------|-------------|--------|
| 1 | Core Fixes, Parity & Tests | Implement Features 1-4, unit tests in Android and TS, repo cleanup | None | DONE |
| 2 | Release Bump & CI Gate | Feature 5: Version bump, local verification, PR creation, CI pass, merge & tag | M1 | IN_PROGRESS |

### Milestone 1 Key Outputs
- Modified Files:
  - `android/core-decision/src/main/java/com/sentinel/edge/decision/DecisionPatterns.kt`
  - `android/core-decision/src/main/java/com/sentinel/edge/decision/DecisionEngine.kt`
  - `android/core-decision/src/main/java/com/sentinel/edge/decision/CustomFilterManager.kt`
  - `android/core-decision/src/test/java/com/sentinel/edge/decision/DecisionEngineUnitTest.kt`
  - `android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/SentinelAccessibilityService.kt`
  - `android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/InspectionThrottleController.kt`
  - `android/core-interceptor/src/test/java/com/sentinel/edge/interceptor/InspectionThrottleControllerTest.kt`
  - `android/app/src/main/res/xml/accessibility_service_config.xml`
  - `android/app/src/main/java/com/sentinel/edge/ui/feedback/BlockedContentFeedbackDialog.kt`
  - `extension/src/core/simulatorEngine.ts`
  - `extension/src/core/__tests__/simulatorEngine.test.ts`
  - `.gitignore`
  - `.github/workflows/issue-bug-fixer.yml`
- PR & Branch Cleanup:
  - PR #20 closed: "Superseded by comprehensive v0.19.2 fix for Issue #19, browser search-bar tightening, and workflow hardening."
  - Remote branch `fix/issue-19` deleted.
- Test & Verification Results:
  - Unit/parity tests: 114/114 passed (`npm test`), 78 Gradle tasks passed.
  - Architectural guardrails: 100% compliant (`npm run check:guardrails`).
  - Linters & version sync: 100% clean (`npm run lint`).
  - Extension build & E2E: 100% passed (`npm run build && npm run test:e2e`).
  - Gate verdicts: Reviewer 1 (APPROVE), Reviewer 2 (APPROVE), Challenger 1 (APPROVE), Challenger 2 (APPROVE), Auditor 1 (CLEAN).

## Interface Contracts
### `:core-decision` (`DecisionPatterns` & `DecisionEngine`)
- `EXPLICIT_KEYWORDS`: regex includes `\bporn\b`
- `extractWhitelistDomainCandidate(urlOrDomain: String?, reason: String): String?` (returns null if matched against explicit domain set)
- `evaluateFastPathCore(...)`: body text explicit domain check guarded by `!isWhitelistedDomain`

### `:core-interceptor` (`SentinelAccessibilityService` & `InspectionThrottleController`)
- `isSupportedEventType(eventType: Int)`: includes `TYPE_VIEW_TEXT_CHANGED`
- Browser-scoped early return for `TYPE_VIEW_TEXT_CHANGED`
- `shouldDebounceTreeInspection(eventType: Int, isBrowser: Boolean)`: debounces and schedules trailing inspection for text changes in browser

## Code Layout
- `android/core-decision/src/main/java/com/sentinel/edge/decision/DecisionPatterns.kt`
- `android/core-decision/src/main/java/com/sentinel/edge/decision/DecisionEngine.kt`
- `android/core-decision/src/main/java/com/sentinel/edge/decision/CustomFilterManager.kt`
- `android/core-decision/src/test/java/com/sentinel/edge/decision/DecisionEngineUnitTest.kt`
- `android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/SentinelAccessibilityService.kt`
- `android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/InspectionThrottleController.kt`
- `android/core-interceptor/src/test/java/com/sentinel/edge/interceptor/InspectionThrottleControllerTest.kt`
- `android/app/src/main/res/xml/accessibility_service_config.xml`
- `android/app/src/main/java/com/sentinel/edge/ui/feedback/BlockedContentFeedbackDialog.kt`
- `extension/src/core/simulatorEngine.ts`
- `extension/src/core/__tests__/simulatorEngine.test.ts`
- `.gitignore`
- `.github/workflows/issue-bug-fixer.yml`
- `android/app/build.gradle.kts`
- `package.json`
- `extension/manifest.json`
- `CHANGELOG.md`
