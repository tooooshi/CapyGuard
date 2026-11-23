# Project: CapyGuard (Antidegen) — Issue #15 Features & Workflow Hardening

## Architecture
- **CI / Automation**: `.github/workflows/issue-bug-fixer.yml` automates bug fixing using Gemini CLI, unit testing, APK build, and PR creation.
- **Decision Engine & Policy (`:core-decision`, `:core-policy`)**: `ScriptureGateManager.kt`, `CustomFilterManager.kt`, `DecisionEngine.kt`, and `BibleRepository.kt` manage app gate timers, active usage budgets, custom blocked domains/terms, Bible reading positions, and comprehension challenge generation.
- **Interceptor & Network (`:core-interceptor`)**: `SentinelAccessibilityService.kt`, `AccessibilityTreeInspector.kt`, `BlockOverlayManager.kt`, and `SentinelDnsVpnService.kt` intercept foreground apps, inspect browser omnibox URLs, enforce website blocking overlays, and route DNS sinkholing.
- **UI (`:app`)**: `ScriptureReaderDialog.kt` provides Jetpack Compose UI for Bible reading, chapter selection, navigation arrows, comprehension quiz, and unlock trigger.

## Feature Inventory
| # | Feature | Description | Milestone | Source |
|---|---------|-------------|-----------|--------|
| 1 | Workflow Turn Limit & Artifacts | Increase Gemini CLI turn budget from 12 to 25 and enable session artifact logging | M1 | Survey (Explorer 1) |
| 2 | Workflow Audit & Rescue Step | Always-run step verifying commit/PR/comment status, pushing partial branches, creating PRs, or alerting issue on budget exhaustion | M1 | Survey (Explorer 1) |
| 3 | App Gate Active Usage Timer | Replace absolute wall-clock deadline with foreground usage countdown and background pause hooks | M2 | Survey (Explorer 2) |
| 4 | Website Domain Blocking Normalization | Normalize custom blocked domains (strip schemes, www, slashes) and match against parsed urlHosts in DecisionEngine and DNS sinkhole | M2 | Survey (Explorer 2) |
| 5 | Scripture Reader Chapter Selection | Chapter selection dialog/dropdown allowing users to choose any chapter (1..N) of a Bible book | M3 | Survey (Explorer 3) |
| 6 | Scripture Question Verse Randomization | Randomize comprehension question verse across all eligible verses in passage rather than defaulting to verse 1 | M3 | Survey (Explorer 3) |
| 7 | Chapter/Section Navigation Arrows | Bidirectional navigation arrows (◀ / ▶) to browse chapters/sections without prematurely granting unlock passes | M3 | Survey (Explorer 3) |
| 8 | Reading Progress Persistence Per Book | Save chapter and verse progress per book so switching books and returning preserves reading position | M3 | Survey (Explorer 3) |
| 9 | Multi-Change Verification & CI Gate | Full test suite verification (`npm run lint && npm test && npm run test:e2e && npm run build` + CI checks) | M4 | AGENTS.md & GEMINI.md |

## Milestones
| # | Name | Scope | Dependencies | Status |
|---|------|-------|-------------|--------|
| M1 | Workflow Hardening | `.github/workflows/issue-bug-fixer.yml` audit, rescue, and turn budget | none | DONE |
| M2 | App Gate Timer & Website Blocking | `:core-decision` and `:core-interceptor` (ScriptureGateManager, CustomFilterManager, DecisionEngine, SentinelAccessibilityService, SentinelDnsVpnService) | none | DONE |
| M3 | Scripture Reader Enhancements | `:core-decision` and `:app` (BibleRepository, ScriptureGateManager, ScriptureReaderDialog, and unit tests) | M2 | DONE |
| M4 | Final Integration & E2E / CI Gate | Run guardrail checks, tests, create PR and verify CI workflow | M1, M2, M3 | IN_PROGRESS |

## Interface Contracts
### `ScriptureGateManager` (M2 ↔ M3)
- `grantUnlockPass(packageName: String, nowMs: Long)`: grants active usage budget (e.g. 15 minutes active).
- `onPackageForegrounded(packageName: String, nowMs: Long)` / `onPackageBackgrounded(packageName: String, nowMs: Long)`: manages active countdown vs pause.
- `setReadingPosition(bookIndex: Int, chapterIndex: Int, verseOffset: Int)` / `switchToBook(bookIndex: Int)`: updates and retrieves per-book reading position.
- `KEY_BOOK_PROGRESS_JSON`: JSON map storing `bookIndex -> {chapterIndex, verseOffset}`.

### `BibleRepository` (M3)
- `buildComprehensionChallenge(passage: ScripturePassage, random: Random = Random.Default): ComprehensionChallenge?`: randomly picks from all candidate verses in the passage.

### `CustomFilterManager` & `DecisionEngine` (M2)
- Normalized domain host rules: domain matches against extracted `urlHosts` (`host == domain || host.endsWith(".$domain")`).

## Code Layout
- Workflow: `.github/workflows/issue-bug-fixer.yml`
- Core Decision:
  - `android/core-decision/src/main/java/com/sentinel/edge/decision/ScriptureGateManager.kt`
  - `android/core-decision/src/main/java/com/sentinel/edge/decision/BibleRepository.kt`
  - `android/core-decision/src/main/java/com/sentinel/edge/decision/CustomFilterManager.kt`
  - `android/core-decision/src/main/java/com/sentinel/edge/decision/DecisionEngine.kt`
  - `android/core-decision/src/test/java/com/sentinel/edge/decision/ScriptureGateUnitTest.kt`
  - `android/core-decision/src/test/java/com/sentinel/edge/decision/DecisionEngineUnitTest.kt`
- Core Interceptor:
  - `android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/SentinelAccessibilityService.kt`
  - `android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/SentinelDnsVpnService.kt`
- App UI:
  - `android/app/src/main/java/com/sentinel/edge/ui/scripture/ScriptureReaderDialog.kt`
