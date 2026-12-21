# Changelog

All notable changes to **CapyGuard (SentinelEdge)** are documented in this file.
Versioning follows Semantic Versioning (`v0.X.Y`):
- **Minor (`0.X.0`)**: New features (`feat`)
- **Patch (`0.X.Y`)**: Bug fixes and performance updates (`fix`, `perf`)
- **Android `versionCode`**: Monotonically incremented integer on every release.

## [0.20.10] - 2026-12-21 (`versionCode = 68`)
### Fixed
- fix: block explicit anatomical terms like breast/boobs in suggestive search (Fixes #47) (#48)

## [0.20.9] - 2026-12-13 (`versionCode = 67`)
### Fixed
- **Accessibility Service Detekt Cleanup (Unblocking `v0.20.8` Obtainium Release after #39):** Extracted broadcast receiver lifecycle handling into `ServiceBroadcastReceiverManager` and simplified initialization checks in `SentinelAccessibilityService` to resolve Detekt `LargeClass` and `CollapsibleIfStatements` violations.
- **Visual Picture Guarding Across All Messaging Apps (Fixes #41):** Added `MessagingPackageRegistry` (plus `MESSAGING_APP_PACKAGES` and segment-aware matching in `DecisionPatterns` / `simulatorEngine.ts`), expanded `AccessibilityTreeInspector` media-node detection and node traversal budgets for Compose/RecyclerView messaging threads, enabled messaging multi-region cropping and small-avatar grid fallback in `ElementCoverLayout` / `ScreenshotCapturePipeline`, and scheduled visual media pulses for async chat image loads.

## [0.20.8] - 2026-12-12 (`versionCode = 66`)
### Fixed
- fix: ensure accessibility service initializes and persists after phone update (Fixes #39) (#40)

## [0.20.7] - 2026-12-09 (`versionCode = 65`)
### Fixed
- fix: ensure scripture gate timer countdown and lockout enforcement (Fixes #37) (#38)

## [0.20.6] - 2026-12-07 (`versionCode = 64`)
### Fixed
- **Visual False-Positive Mitigation on YouTube Shorts, Vertical Video & Playable Game Ads (`:core-decision`, `:core-interceptor`, `extension/`)**:
  - Replaced non-uniform `~1.7x` portrait squashing in `ScreenshotCapturePipeline.extractSingleFrameBitmap` with uniform aspect-preserving scaling + viewport cropping via `ElementCoverLayout.computeAspectPreservingViewportPlan`.
  - Decoupled non-social embedded Ad-SDK / WebView containers (`hasEmbeddedWebOrAd`) from `0.55` social photo-feed thresholds in `DecisionPatterns.isSocialMediaContext` / `simulatorEngine.ts`, added Twitch to video-streaming contexts, disabled `2x2` quadrant slicing on dynamic video/playable-ad surfaces, and added a cartoon/3D playable-ad `hentai` guard (`> 0.94`) in `DecisionEngine.evaluateScreenFrameCore`.
  - Added scoped 2-frame visual confirmation (`InspectionThrottleController.evaluateDynamicVisualBlockConfirmation`, `650ms` pulse re-probe bypassing `dHash` cache) for dynamic video and non-primary playable-ad surfaces while keeping instant 1-frame blocking on static images, browsers, and photo feeds.
  - Routed fullscreen vertical pagers and dynamic video/ad surfaces away from non-touchable element covers to the fullscreen Zen Shield overlay, unlocked the 15s **"Not NSFW (Allow)"** escape hatch on probabilistic ML visual blocks, and preserved 5-class ML scores in `LastInspectionContext`.
- **"Not NSFW" False-Positive Safe-Pattern Training & Shared Vector Memory Cache (`:core-learning`, `:core-ml`, `:core-decision`, `:core-interceptor`, `:app`)**:
  - Converted `VectorStoreRepository.create(context)` into a process-wide singleton with lazy `ensureCacheWarmedUp()` so UI training and `SentinelAccessibilityService` share a single synchronized in-memory cache.
  - Added `learnFalsePositiveSafe()` and `isKnownSafeMatch()` (`USER_CONFIRMED_SAFE` embeddings) so pressing **"Not NSFW"** clears conflicting NSFW patterns, saves a normalized safe pattern, updates the training counter immediately, and automatically allows matching visual patterns in `DecisionEngine.evaluateScreenFrameCore`.

## [0.20.5] - 2026-12-06 (`versionCode = 63`)
### Fixed
- fix: add GitHub bug reporting button and options dialog on Advanced tab (Fixes #35) (#36)

## [0.20.4] - 2026-12-06 (`versionCode = 62`)
### Fixed
- fix: handle system UI dialogs in settings tamper detector (Fixes #33) (#34)

## [0.20.3] - 2026-12-02 (`versionCode = 61`)
### Fixed
- **Pause Background Media on Blockers & Prevent YouTube PiP Glitches (`:core-interceptor`)**:
  - Added [`MediaPlaybackController`](android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/MediaPlaybackController.kt) to request `AUDIOFOCUS_GAIN` and dispatch `KEYCODE_MEDIA_PAUSE` whenever the Scripture Gate, Zen Shield, or Settings Tamper Shield overlay appears, stopping background video/audio playback and preventing YouTube from entering Picture-in-Picture (PiP) when returning home or opening the Scripture reader.
  - Added [`PipWindowDetector`](android/core-interceptor/src/main/java/com/sentinel/edge/interceptor/PipWindowDetector.kt) and `PipDismissTracker` to keep gated PiP videos paused without popping fullscreen overlays over the Home screen, and to suppress trailing PiP dismissal events from re-triggering blockers on Home.

## [0.20.2] - 2026-12-01 (`versionCode = 60`)
### Fixed
- fix(decision,extension): gate Firefox Compose private mode toggles on isSelected (Issue #27) (#32)

## [0.20.1] - 2026-11-30 (`versionCode = 59`)
### Fixed
- fix(decision,extension): gate Firefox 'Private browsing' toggle on isSelected (Issue #27) (#31)

## [0.20.0] - 2026-11-30 (`versionCode = 58`)
### Changed
- **Public Launch CapyGuard Rebrand (`com.capyguard.app`)**:
  - Migrated Android `applicationId` from `com.sentinel.edge` to `com.capyguard.app`, renamed Gradle `rootProject` to `CapyGuard`, updated internal deep-link/VPN intent actions to `com.capyguard.app.*`, and added `com.capyguard.app` to `ScriptureGateManager` and `SettingsTamperDetector` self-protection lists.
  - Updated Firefox Gecko extension ID to `capyguard@capyguard.app` and CI APK artifact names to `CapyGuard-Release-APK` / `CapyGuard-Debug-APK`.
  - Updated `README.md`, `docs/INSTALLATION.md`, and `docs/DISTRIBUTION.md` for public release with `tooooshi/CapyGuard` links, Zen Cover & Scripture Gate screenshots, and legacy `com.sentinel.edge` migration instructions.
- **Permission Minimization (`AndroidManifest.xml`)**:
  - Replaced broad `QUERY_ALL_PACKAGES` permission with a scoped `<queries>` declaration covering only launcher apps (Scripture App Gate picker) and installed browsers (safe tab redirection).

### Added
- **Trust & Security Documentation**: Added standalone `PRIVACY.md` (permission-by-permission privacy breakdown & narrow `INTERNET` usage) and `SECURITY.md` (responsible disclosure & security hardening).
- **Automated Release Notes & Fastlane Polish**:
  - Added `scripts/extract-release-notes.mjs` and wired `.github/workflows/build-apk.yml` to automatically populate GitHub Release / Obtainium "What's New" notes from `CHANGELOG.md`.
  - Updated Fastlane `full_description.txt`, added `phoneScreenshots/` (`1_zen_cover.png`, `2_scripture_gate.png`), and added `changelogs/58.txt` for IzzyOnDroid readiness.

## [0.19.7] - 2026-11-29 (`versionCode = 57`)
### Fixed
- fix: remove private tab standalone triggers (Fixes #27) (#28)

## [0.19.6] - 2026-11-28 (`versionCode = 56`)
### Fixed
- **Accountability Partner Lock Cooldown & Format Validation (`:core-policy`)**:
  - Reset `failed_attempts` to `0` automatically once a 15-minute brute-force lockout (`lockout_until_timestamp`) expires so waiting out a cooldown grants 5 fresh attempts instead of re-locking on the first wrong guess.
  - Stopped penalizing malformed PINs, `< 8`-digit offline tokens, or malformed/expired `CG1-` challenges against the 5-attempt lockout counter; only genuine wrong PINs or cryptographic `token_mismatch` guesses count.
  - Enforced strict 4–8 digit numeric PIN validation in `AccountabilityPasscodeManager` and switched state mutations to synchronous `.commit()`.
- **Partner PIN Setup Safeguards & Offline Token Helper (`:app`)**:
  - Added digit-only filtering (`0–9`), a mandatory **Confirm 4–6 Digit PIN** field, and a **Show / Hide** toggle in `AccountabilityPasscodeDialog`.
  - Added auto-copy on Remote Secret generation, a dedicated **Copy** button, and a confirmation checkbox before arming with a Remote Secret (removing stale "Partner Portal" text).
  - Added an offline **Generate Offline Token for a Friend** helper dialog on `PartnerTab` so an accountability partner can compute 8-digit unlock tokens from a shared `CAPY-...` secret and `CG1-...` challenge completely offline.

## [0.19.5] - 2026-11-25 (`versionCode = 55`)
### Fixed
- fix: resolve devotional downloads HTTP error (Fixes #22) (#25)

## [0.19.4] - 2026-11-25 (`versionCode = 54`)
### Fixed
- ci: fix gh auth login --with-token in issue-bug-fixer workflow (#23)

## [0.19.3] - 2026-11-25 (`versionCode = 53`)
### Fixed
- fix: resolve Issue #19 whitelist unlearn, search-bar tightening & bot repair (Fixes #19) (#21)

## [0.19.2] - 2026-11-25 (`versionCode = 52`)
### Fixed
- **Issue #19 Safe Whitelist & Body-Text Explicit Domain Handling (`:core-decision`, `:app`, `extension/src/core/`)**:
  - Differentiated URL-bar explicit domain navigation from body-text mentions in `DecisionEngine` and `simulatorEngine.ts`. When the active URL host is whitelisted (e.g., safe AI chat or developer tool), explicit domains in page body text are allowed while URL-bar navigation to explicit domains remains strictly blocked.
  - Added safe "Unlearn" domain candidate extraction (`extractWhitelistDomainCandidate`) in `BlockedContentFeedbackDialog.kt`: when unlearning a fast-path block, safe non-explicit host domains are whitelisted with user notification, while explicit adult domains are rejected.
  - Enforced synchronous `.commit()` persistence in `CustomFilterManager` for `addWhitelistedDomain` and `removeWhitelistedDomain` to eliminate asynchronous SharedPreferences write races.
- **Browser Search-Bar Tightening (`:core-decision`, `:core-interceptor`, `extension/src/core/`)**:
  - Added standalone `\bporn\b` to `EXPLICIT_KEYWORDS` regex in both Android and TypeScript cores to immediately intercept omnibox search queries while typing.
  - Subscribed to `typeViewTextChanged` in `accessibility_service_config.xml` and `SentinelAccessibilityService.kt`, strictly scoped to browser packages (`isBrowserPkg`) to ensure zero overhead in messaging/notes apps.
  - Added debounced trailing inspection in `InspectionThrottleController` for mid-typing text changes so rapid keystrokes never drop the final search term.
- **GitHub Automated Issue Bug-Fixer Workflow & Repo Hygiene (`.github/`, `.gitignore`)**:
  - Hardened `.github/workflows/issue-bug-fixer.yml` with `gh auth login --with-token`, automated `android/local.properties` SDK path initialization, bumped turn budget to 35 (25m timeout), and guaranteed clean rescue commits.
  - Added `.gemini/` and `android/local.properties` to `.gitignore`.

## [0.19.1] - 2026-11-24 (`versionCode = 51`)
### Added
- **Comprehensive Beta Tester Onboarding & Installation Manual (`docs/INSTALLATION.md`)**:
  - Created a friend-facing beta testing guide covering 2-minute sideloading and Obtainium installation with auto-updates.
  - Documented the "Big 3" permission setup (Accessibility Service, Unrestricted Battery, and Local DNS VPN).
  - Added dedicated step-by-step instructions for bypassing Android 13/14/15's "Restricted setting" dialog on sideloaded accessibility apps.
  - Added testing checklists for Scripture App & Website Gating, Social Feed Bikini Shield, in-overlay false-positive training, and 6-Point Self-Tests.
- **Revamped README.md**:
  - Restyled project overview with quick-install cards, Obtainium deep links, feature breakdowns, and friendly bug reporting guidelines.

### Fixed
- **E2E Playwright Browser Test Harness (`e2e/extension.spec.ts`)**:
  - Enhanced Playwright browser launch to prioritize bundled Chromium when available before falling back to system binaries, resolving headless MV3 extension service-worker connection timeouts.

## [0.19.0] - 2026-11-24 (`versionCode = 50`)
### Added
- **Scripture Gate Website Selection (`:core-decision`, `:core-interceptor`, `:app`)**:
  - Added support for selecting and gating distracting websites in addition to apps (`ScriptureGateManager`), with suggested presets (Reddit, X/Twitter, Instagram, YouTube, TikTok, Facebook, Twitch, etc.) and custom domain entry.
  - Implemented domain normalization, subdomain matching, search query bypass protection, and independent time-boxed website unlock passes.
  - Integrated browser omnibox inspection in `SentinelAccessibilityService` and safe redirection (`https://www.google.com`) in `BlockOverlayManager` to prevent re-interception loops.
  - Added segmented `Apps` / `Websites` UI in `ScriptureGateCard`, Accountability Partner PIN lock protection for modifying or un-gating protected websites, and deep-link browser return upon completing the scripture challenge.

## [0.18.3] - 2026-11-23 (`versionCode = 49`)
### Fixed
- **Scripture Gate Immediate Re-Block Loop**:
  - Converted `ScriptureGateManager` to a process-wide singleton (`getInstance(context)`) so `SentinelAccessibilityService` and Compose UI share state instead of maintaining separate, stale in-memory pass caches.
  - Switched pass persistence to synchronous commit (`commit()`) and added a 15-second unlock grace window (`UNLOCK_GRACE_WINDOW_MS`) in `isAppCurrentlyUnlocked` immediately upon challenge completion.
  - Added automatic disk reload fallback (`reloadPassesFromDisk`) in `shouldGatePackage` before triggering an interception overlay.
  - Cleanly finished the host activity (`(context as? Activity)?.finish()`) after launching the target application from `ScriptureReaderDialog`.

## [0.18.2] - 2026-11-23 (`versionCode = 48`)
### Fixed
- fix: scripture app gate timer, website blocking & scripture reader enhancements (#15) (#16)

## [0.18.1] - 2026-11-21 (`versionCode = 47`)
### Fixed
- **Scripture Reader Launch Crash & Asset Loading**:
  - Replaced `bible_bbe.json.gz` (4.5 MB `org.json.JSONArray` allocation) with streaming line-based `bible_bbe.tsv.gz` (`BibleRepository.parseBibleTsvStream`) and added `"gz"` to `androidResources.noCompress` so opening the Scripture Reader is instant and low-memory.
  - Converted `ScriptureReaderDialog` from a `Dialog` window to a full-screen `Surface` overlay with `BackHandler` inside `SentinelDashboardScreen`, and added `try/catch` guards around asset parsing, `LaunchedEffect` passage loading, and `startActivity` calls in `BlockOverlayManager` and `ScriptureReaderDialog`.
  - Added `openScriptureReaderFromDashboardLoadsProverbs` Android Emulator instrumentation test in `SentinelDashboardInstrumentedTest.kt`.

## [0.18.0] - 2026-11-21 (`versionCode = 46`)
### Added
- **Scripture-Gated App Blocker (`:core-decision`, `:core-interceptor`, `:app`)**:
  - Added `ScriptureGateManager` and `SentinelAccessibilityService` + `BlockOverlayManager.showScriptureGateOverlay` interception for user-selected distraction apps, granting time-boxed passes (5–60 min) after completing an offline Bible reading timer and 1-tap comprehension check (`ScriptureReaderDialog`, `ScriptureGateCard`, `ScriptureGateUiController`).
  - Bundled the 66-book Bible in Basic English (`bible_bbe.json.gz`) and added downloadable public-domain offline translations (**BSB, WEB, KJV, ASV**) plus optional **ESV (Bring-Your-Own-Key)** in `BibleRepository` and `ScriptureTranslations`.
  - Added downloadable public-domain devotional packs (*Morning and Evening*, *Faith's Checkbook*, *Daily Light on the Daily Path*, 1925 *Streams in the Desert*) and a custom HTTPS JSON/URL devotional importer (`DevotionalRepository`, `ScriptureLibrarySection`).
  - Added JUnit unit tests in `ScriptureGateUnitTest.kt` and `DevotionalRepositoryUnitTest.kt`.

### Changed
- **Recent Block Calibration & UI Cleanup**:
  - Enriched `LastBlockedItem` and `BlockedContentFeedbackDialog` with blocked URL/domain, matched keyword/snippet, app label, ML scores, and a **Whitelist Domain** button for fast-path blocks.
  - Deduplicated **Review & Calibrate** (kept on `ShieldTab`, removed from `AdvancedTab`), consolidated duplicate Accessibility & Battery setup buttons on `ShieldTab`, and removed the Device Owner USB ADB setup UI from `AdvancedTab` while keeping Partner Lock intact.

### Removed
- **Redundant Community Blocklists**:
  - Removed `CommunityBlocklist.kt`, `CommunityBlocklistWorker.kt`, `CommunityBlocklistTest.kt`, and Community Blocklist UI/sync hooks in favor of Network & DNS Protection (`SentinelDnsVpnService`).

## [0.17.0] - 2026-11-21 (`versionCode = 45`)
### Added
- **MV3 Extension 512-dim YCbCr Perceptual Embeddings & Offscreen Visual Inference**:
  - Ported the `224x224` 512-dimensional L2-normalized YCbCr spatial perceptual descriptor and skin-cluster estimator to `extension/src/core/perceptualEmbedding.ts` (`perceptualEmbedding.test.ts`).
  - Added an MV3 `offscreen` document (`extension/src/offscreen.ts`, `extension/static/offscreen.html`) and wired `background.ts` / `content.ts` to decode cross-origin page images without CORS canvas tainting when same-origin sampling is blocked.
- **Accessibility Window-Tree JVM Test Harness**:
  - Added the pure-Kotlin `InspectableNode` adapter in `AccessibilityTreeInspector.kt` and `AccessibilityTreeInspectorTest.kt` covering Chrome channel separation, WebView node-budget prioritization, Incognito Guard isolation, social media candidate filtering, embedded `WebView` detection, and Settings Self-Defense.

### Performance
- **Fast-Path `O(1)` Domain `HashSet` Lookup & Allocation Reduction**:
  - Added pre-computed `EXPLICIT_DOMAIN_SET` (91 root×TLD domains) with `O(1)` label-walking lookup helpers in `DecisionPatterns.kt` and single-pass payload lowercasing / host extraction in `DecisionEngine.kt` (`DecisionEngineUnitTest.kt`).

### Documentation
- **KDoc Alignment**:
  - Updated KDoc and inline comments in `TFLiteEmbeddingEngine.kt`, `ClassificationResult.kt`, and `DecisionEngine.kt` to accurately document the single-tensor MobileNetV2 NSFW model (`mobilenet_v3_nsfw_quant.tflite`) paired with the lazy 512-dim YCbCr spatial perceptual descriptor.

## [0.16.4] - 2026-11-21 (`versionCode = 44`)
### Fixed
- **Chrome / Instagram Close-up Visual Detection & Intermittent Triggering**:
  - Added browser URL TTL resolution (`resolveBrowserUrl`, 120s TTL) and passive content re-probing (`recordPassiveContentChange`, 1800ms) in `InspectionThrottleController` and `SentinelAccessibilityService`.
  - Prepended `full_viewport` evaluation in `ScreenshotCapturePipeline`, added full-width horizontal bands in `ElementCoverLayout.generateBrowserGridRegions`, updated `TFLiteEmbeddingEngine.prepareScaledBitmap` to aspect-preserving center-crop, tightened `SafeDHashRingBuffer` Hamming distance to `1`, and bypassed dHash caching for multi-region crops.
- **YouTube Shorts False Positives**:
  - Separated `VIDEO_STREAMING_PACKAGES` and `VIDEO_STREAMING_WEB_DOMAINS` (`isVideoStreamingContext`) across `DecisionPatterns`, `DecisionEngine`, `simulatorEngine.ts`, and `decision-parity.json` (`0.68` revealing threshold, skipping `SOCIAL_REVEALING_TRIGGERS` on video titles/comments while keeping explicit porn/hentai `> 0.85` hard-blocks active).

## [0.16.3] - 2026-11-21 (`versionCode = 43`)
### Fixed
- fix: allow local network bypass and exclude Android Auto from DNS VPN (Fixes #9) (#10)

## [0.16.2] - 2026-11-21 (`versionCode = 42`)
### Fixed
- fix(ci): trigger Issue Voice-to-Fix Agent on open issue follow-up comments (v0.16.1) (#8)

## [0.16.1] - 2026-11-20 (`versionCode = 41`)
### Fixed
- **Issue Voice-to-Fix Agent Follow-Up Comment Trigger**:
  - Updated `.github/workflows/issue-bug-fixer.yml` so owner and trusted-tester comments on open issues automatically resume the agent without requiring `@agent fix`, and instructed the agent to load the full comment thread (`gh issue view --comments`) when triggered by a follow-up reply.

## [0.16.0] - 2026-11-20 (`versionCode = 40`)
### Security
- **Externalized Android Release Signing & R8 Release APKs**:
  - Removed the committed `android/app/capyguard.keystore` and hardcoded signing credentials from `android/app/build.gradle.kts`, added `android/app/proguard-rules.pro` (TFLite, Room, WorkManager keep rules), and updated `.github/workflows/build-apk.yml` to build and publish signed R8 `app-release.apk` (`CapyGuard-vX.Y.Z.apk`) via GitHub Actions Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`). *(Note: existing Obtainium/sideloaded installs require a one-time reinstall due to the rotated signing key.)*
- **Strict HTTPS Partner Webhooks & Workflow Hardening**:
  - Enforced `https://`-only URLs in `WebhookHttpDispatcher.kt` and `PartnerWebhookManager.kt`.
  - Narrowed top-level permissions in `.github/workflows/build-apk.yml` to `contents: read`, gated the `release` job on `[web-test, emulator-test, build]`, removed placeholder usernames from `.github/workflows/issue-bug-fixer.yml`, and tuned `.github/workflows/pr-bug-hunter.yml` timeout and diff scope.

### Changed
- **Android Monolith Decomposition & Expanded Detekt Ruleset**:
  - Split `SentinelAccessibilityService.kt`, `BlockOverlayManager.kt`, and `SentinelDashboardScreen.kt` into 12 focused collaborators with new JVM unit tests (`InspectionThrottleControllerTest`, `BrowserPackageRegistryTest`).
  - Expanded `android/config/detekt/detekt.yml` from 11 to 43 calibrated rules across 7 rule groups with `@Composable`/`@Preview` exemptions.
- **Docs, Version Sync & Repository Hygiene**:
  - Enforced `extension/manifest.json` version parity in `scripts/check-version-sync.mjs`, `scripts/build-extension.mjs`, and `.github/workflows/auto-bump-on-fix.yml`.
  - Updated `README.md`, `GEMINI.md`, `AGENTS.md`, `FEATURE_MAP.md`, and `docs/DISTRIBUTION.md`, renamed `package.json` to `"capyguard"`, added root MIT `LICENSE`, and removed/ignored `scripts/__pycache__/`.

## [0.15.4] - 2026-11-20 (`versionCode = 39`)
### Fixed
- fix(interceptor): make targeted covers opaque and evict video pager overlays on scroll (Fixes #5) (#6)

## [0.15.3] - 2026-11-20 (`versionCode = 38`)
### Fixed
- fix: permit PackageInstaller app updates while blocking uninstallation (Fixes #2) (#3)

## [0.15.2] - 2026-11-19 (`versionCode = 37`)
### Changed
- **Repository & Architecture Simplification**:
  - Removed the React/Vite Web Simulator UI (`src/components/`, `src/data/sourceCodeFiles.ts`, `androidZipExport.ts`, `instagramBenchmark.ts`, `e2e/simulator.spec.ts`) and GitHub Pages deployment job from `.github/workflows/build-apk.yml`.
  - Consolidated the shared TypeScript core modules (`simulatorEngine.ts`, `vectorMath.ts`, `partnerToken.ts`, `sentinel.ts`) and parity tests into `extension/src/core/` and removed the top-level `src/` directory.
  - Pruned 17 unused React/Vite/Tailwind/JSZip/Motion/Testing-Library packages from `package.json` (81 packages removed from `node_modules`).
  - Extracted `:core-common` (`android/core-common/`) to deduplicate `EncryptedPrefsStore.kt` across `:core-policy` and `:core-decision`.
  - Split `DecisionEngine.kt` by extracting `DecisionPatterns.kt` and `DecisionModels.kt`, and extracted `AccessibilityTreeInspector.kt` from `SentinelAccessibilityService.kt`.

## [0.15.1] - 2026-11-19 (`versionCode = 36`)
### Fixed
- **Android Unit Test Bounds (`ElementCoverLayoutTest.kt`)**:
  - Adjusted `incoming` test coordinates in `planElementCoverMerge_evictsOldestCoversBeyondMaxEight` to stay within `screenHeight = 2400` so the 4th item is not clamped below `minSizePx` (`144px`).

## [0.15.0] - 2026-11-19 (`versionCode = 35`)
### Added
- **Targeted Per-Image/Element Capybara Overlay (`BlockOverlayManager.kt`, `SentinelAccessibilityService.kt`, `ElementCoverLayout.kt`)**:
  - Added multi-region screenshot cropping + `AccessibilityNodeInfo.getBoundsInScreen` extraction (with 2×2 / 2×3 browser grid fallback) so offending thumbnails in social feeds and image searches are classified individually rather than diluted by whole-screen downscaling.
  - Added non-touchable `TYPE_ACCESSIBILITY_OVERLAY` (`FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE`) Capybara guardian covers (`showElementCovers`, `syncElementCoversOnScroll`, `dismissAllElementCovers`) rendered directly over flagged `Rect`s so users can keep scrolling without leaving the feed, while preserving fullscreen blocks for explicit domains, Incognito Guard, and Settings Self-Defense.
- **Multi-Region `dHash` Ring Buffer (`TFLiteEmbeddingEngine.kt`)**:
  - Added a 32-entry `SafeDHashRingBuffer` for multi-region crop caching without thrashing a single-slot frame cache.
- **YouTube & Search-Engine Scroll-Time Guard (`DecisionEngine.kt`, `simulatorEngine.ts`)**:
  - Added YouTube (`com.google.android.youtube`, `youtube.com`, `m.youtube.com`, `youtu.be`) to social media scroll-time monitoring.
  - Fixed the `/search` whitelist bypass on whitelisted search engines (`google.com`, `bing.com`, etc.) and added suggestive image-search query detection (`sexy`, `bikini`, etc. with Images/SafeSearch Off signals).
- **Targeted Capybara Cover Toggle & Web Simulator Parity (`SentinelDashboardScreen.kt`, `ShieldTab.kt`, `CapybaraElementCover.tsx`)**:
  - Added the Partner PIN-protected **Targeted Capybara Cover** toggle (default `true`) to the Android Shield tab and Web Simulator, plus `<CapybaraElementCover />` (`touch-pan-y`), Google Images, and YouTube Feed scenarios.

## [0.14.1] - 2026-11-18 (`versionCode = 34`)
### Fixed
- **Android Compose Build Fix (`FiltersTab.kt`)**:
  - Fixed `dnsBlockedCount` parameter type mismatch (`Long` -> `Int`) in `FiltersTab` to match `SentinelDnsVpnService.getBlockedDnsCount()`.

## [0.14.0] - 2026-11-18 (`versionCode = 33`)
### Added
- **Staggered Social Media Linger Pulse (`SentinelAccessibilityService.kt`)**:
  - Scheduled two lightweight follow-up evaluations (`+1.2s` and `+2.8s`) after scrolling or navigating in social media contexts (`isSocialMediaContext`) so playing video reels/shorts are evaluated right as playback settles instead of waiting 10–15s in static backoff sleep.
- **DNS SafeSearch VIP Enforcement (`SentinelDnsVpnService.kt`, `DnsSafeSearchTest.kt`)**:
  - Enforced Google (`216.239.38.120`), Bing (`204.79.197.220`), and DuckDuckGo (`52.142.124.215`) SafeSearch VIPs at the local DNS sinkhole layer, returning `NODATA` for `AAAA`/non-`A` queries on SafeSearch domains so search engines remain filtered even inside Incognito tabs.
- **Hardened Incognito & Reddit NSFW Defense (`DecisionEngine.kt`, `simulatorEngine.ts`)**:
  - Added `REDDIT_NSFW_PATTERNS` blocking adult subreddit paths (`/r/*nsfw*`, `/r/*gonewild*`, etc.), `include_over_18=1` / `over18=1` / `nsfw=1` query params, and Reddit 18+ interstitial prompts.
  - Added `isIncognitoContext` fast-path tightening (blocking revealing search terms in Incognito URL bars and lowering body explicit-keyword density from `3` to `2` when `FLAG_SECURE` blocks visual AI).
- **Dashboard Incognito Transparency Notice (`SentinelDashboardScreen.kt` / `FiltersTab.kt`)**:
  - Added an amber status notice when **Block Incognito & Private Tabs** is switched OFF, clarifying `FLAG_SECURE` visual limitations alongside active DNS, SafeSearch, and Hardened URL/Text protections.
- **Android Compose UI Theme & 4-Tab Navigation Refactor (`ui/theme/CapyGuardTheme.kt`, `ui/screens/*`, `MainActivity.kt`, `BlockOverlayManager.kt`)**:
  - Introduced `CapyGuardTheme` (`darkColorScheme`, `Typography`, `CapyGuardColors`) and refactored `SentinelDashboardScreen.kt` into a 4-tab `NavigationBar` (`Shield`, `Filters`, `Partner`, `Advanced`) with `SnackbarHost`, plain-English copy, scrollable dialogs, and `>=48dp` touch targets.
- **Web Simulator UI Unification & Responsive Navigation (`src/App.tsx`, `src/components/simulator/*`, `src/services/androidZipExport.ts`)**:
  - Added `<768px` mobile navigation drawer, unified all components onto the `stone/amber` Zen palette, decomposed `PhoneSimulator.tsx` into 8 focused subviews, extracted shared `androidZipExport.ts`, and improved keyboard/ARIA accessibility.

## [0.13.3] - 2026-11-17 (`versionCode = 32`)
### Fixed
- **Browser Social-Feed AI Thirst-Trap Detection (`DecisionEngine.kt`, `SentinelAccessibilityService.kt`, `DecisionEngineUnitTest.kt`)**:
  - Recognized social web domains (`instagram.com`, `tiktok.com`, etc.) in `BROWSER_PACKAGES` via host-extracted `urlBarText` (`isSocialMediaContext`) so Chrome on `instagram.com` activates Social Feed Shield thresholds (`0.55f`) and `SOCIAL_REVEALING_TRIGGERS` without false-positiving on search queries or spoofed hostnames.
  - Prevented `InferenceZone.SAFE` from short-circuiting before Social Feed Shield and Night Owl rules evaluate.
  - Cropped top 15% + bottom 10% browser/social chrome on portrait frames before `224×224` TFLite scaling, passed `urlBarText` and `hasEmbeddedWebOrAd` to `evaluateScreenFrame`, reset `consecutiveSafeFrames` on `TYPE_VIEW_SCROLLED`, and raised browser DOM inspection limit to `500` nodes.

## [0.13.2] - 2026-11-17 (`versionCode = 31`)
### Fixed
- **EncryptedPrefsStore Unit Tests (`DecisionEncryptedPrefsStoreTest.kt`, `EncryptedPrefsStoreTest.kt`)**:
  - Bound `generateTestAesKey()` to a local `SecretKey` variable outside the `AesGcmValueCipher` `keyProvider` lambda so encryption and decryption in migration unit tests use the same key.

## [0.13.1] - 2026-11-17 (`versionCode = 30`)
### Fixed
- **Android CI Unit Tests & Unicode NFD Tamper Matching (`SettingsTamperDetector.kt`, `DecisionEncryptedPrefsStoreTest.kt`, `WebhookPayloadAndDispatchTest.kt`)**:
  - Normalized `MULTI_LOCALE_TAMPER_VERBS` with `normalizeForMatching` so Hangul Jamo, Devanagari, and Arabic diacritics match symmetrically after NFD normalization.
  - Replaced `emptySet()` with `mutableSetOf()` in `DecisionEncryptedPrefsStoreTest.kt` to match `SharedPreferences.getStringSet` signature.
  - Replaced `com.sun.net.httpserver.HttpServer` with `java.net.ServerSocket` in `WebhookPayloadAndDispatchTest.kt` for Android unit-test classpath compatibility.
- **GitHub Pages CI Gate (`.github/workflows/build-apk.yml`)**:
  - Gated `deploy-pages` on `vars.ENABLE_PAGES == 'true'` so private repositories without GitHub Pages enabled do not fail the `Build Android APK` workflow.

## [0.13.0] - 2026-11-17 (`versionCode = 29`)
### Added
- **Manifest V3 Browser Extension (`extension/`, `scripts/build-extension.mjs`)**:
  - Full-featured MV3 browser extension sharing the core `simulatorEngine`, `vectorMath`, and `partnerToken` modules with the Web Simulator and Android app.
  - Multi-layer declarativeNetRequest (DNR) network blocking, content script semantic inspection, popup controls, and offline Partner Lock gating.
- **Offline Signed QR/TOTP Partner Unlock & Policy Sync (`AccountabilityPasscodeManager.kt`, `partnerToken.ts`, `PartnerPortal.tsx`)**:
  - Time-bucketed HMAC-SHA256 challenge-response protocol for offline 8-digit unlock codes without third-party servers.
  - Versioned JSON policy import/export (`capyguard-policy-v1`) with full Web Simulator, extension, and Android parity.
- **Opt-in Partner Webhook Alerts (`PartnerWebhookManager.kt`)**:
  - Optional user-configured webhooks (ntfy.sh, Discord, Slack, generic JSON) for tamper attempts and daily heartbeats with zero URLs, screen text, or PII.
- **Dynamic Community Blocklist Subscriptions (`CommunityBlocklist.kt`, `CommunityBlocklistWorker.kt`)**:
  - Background streaming fetcher for popular ad/malware/adult hosts and AdBlock-syntax lists with local memory-efficient O(1) label lookup.
- **Encrypted Upstream DNS & VPN Coexistence (`DnsUpstreamClient.kt`, `UpstreamDnsConfig.kt`)**:
  - Support for DoH (RFC 8484) and DoT (RFC 7858) upstreams (Cloudflare Family, Quad9, AdGuard, NextDNS).
  - PIN-gated VPN coexistence toggle allowing third-party VPNs (WireGuard, Tailscale, Mullvad) alongside CapyGuard's accessibility and visual shields.
- **Hardware-Backed AES-256-GCM Storage & Locale-Independent Self-Defense (`EncryptedPrefsStore.kt`, `SettingsTamperDetector.kt`)**:
  - `AndroidKeyStore`-backed authenticated encryption for passcodes, webhooks, and custom policies.
  - Multi-OEM structural and multi-lingual verb detection defending against unauthorized force-stop and uninstall attempts.
- **GitHub Pages Web Simulator & Consumer Obtainium Onboarding**:
  - Automated deployment of the Web Simulator to GitHub Pages on main pushes.
  - Streamlined Obtainium one-tap install links and direct APK downloads.
  - Retains permanent reproducible keystore signing (`capyguard.keystore`) for seamless, error-free Obtainium in-place updates.

## [0.12.3] - 2026-11-17 (`versionCode = 28`)
### Fixed
- **Hybrid 5-Layer Incognito Detection & Parity Architecture (`SentinelAccessibilityService.kt`, `DecisionEngine.kt`, `BlockOverlayManager.kt`, `PolicyEnforcementManager.kt`, Web Simulator)**:
  - **WebView vs. Browser Chrome Isolation**: Separated web-content subtrees (`WebView` / `GeckoView`) from native browser chrome using a two-queue BFS (`chromeQueue` before `webViewQueue`), `roots` deduplication, and `inWebView` gating so webpage text never triggers incognito rules.
  - **Always-Private Browser Handling**: Added package-level handling for always-private browsers (`Focus`, `Klar`, `DuckDuckGo`, `Tor`) using `GLOBAL_ACTION_HOME` remediation instead of tab redirection.
  - **Chrome-Scoped Rules & Exclusions**: Generalized non-Chrome selected tab-switcher detection (`private_*`, `inprivate_*`, `secret_*`), added Brave/Edge private-tab indicators, fixed `[1-9]\d*` tab-count matching, and expanded WebAuthn/passkey/biometric/autofill/DRM exclusions.
  - **Race & `FLAG_SECURE` Fixes**: Added `com.android.systemui`/`android` event guards, `activeRootPkg == sourcePackage` validation, cooldown-respecting decoupled `FLAG_SECURE` probing, `@Volatile` state, and single-point remediation serialization in `executeInterception`.
  - **Device Owner Policy**: Applied Chrome `IncognitoModeAvailability = 1` managed restriction when Device Owner is active.
  - **Web Simulator & Cross-Platform Parity**: Mirrored `INCOGNITO_GUARD` logic in `simulatorEngine.ts`, added 15 `incognitoCases` to `fixtures/decision-parity.json`, and added Chrome 3-dot menu / Incognito tab UI + E2E coverage.

## [0.12.2] - 2026-11-16 (`versionCode = 27`)
### Fixed
- **Permanent APK Signing Keystore for Obtainium Updates (`android/app/build.gradle.kts`, `capyguard.keystore`)**: Checked in a permanent 28-year RSA signing keystore (`capyguard.keystore`) and configured `signingConfigs.release` for both `debug` and `release` builds. This ensures GitHub Actions and local builds produce identical, reproducible certificate fingerprints across all releases, eliminating Obtainium's `"Signing certificate mismatch"` dialog and enabling seamless in-place APK updates without requiring an uninstall.
- **Notification Drawer & System UI Incognito Lock-Out (`DecisionEngine.kt`, `SentinelAccessibilityService.kt`, `DecisionEngineUnitTest.kt`, `SentinelDashboardScreen.kt`)**:
  - Excluded incognito dismiss/close actions (`"Close all incognito tabs"`, `"Close all private tabs"`, `"Switch or close incognito tabs"`, `"Leave incognito"`) from `ACTIVE_INCOGNITO_INDICATORS` and added `INCOGNITO_DISMISS_ACTIONS` exclusion in `isActiveIncognitoNode` and `isIncognitoLaunchClick`.
  - Added strict system UI guardrails in `SentinelAccessibilityService.kt`: ignored events and roots from `com.android.systemui` and `android` so pulling down the notification shade or interacting with status bar notifications never triggers CapyGuard blocks.
  - In `collectWindowInspection`, strictly filtered for `win.type == AccessibilityWindowInfo.TYPE_APPLICATION` and matching browser package so system windows and notification drawer views are never inspected as webpage content.
  - On incognito tab interception, automatically dispatches `GLOBAL_ACTION_BACK` before the safe page redirect to cleanly close/back out of newly opened incognito tabs.
  - Updated unit and dashboard self-tests to ensure closing/dismissing incognito tabs is always permitted.

## [0.12.1] - 2026-11-16 (`versionCode = 26`)
### Fixed
- **Zero-Warning Biome & Config Migration (`biome.json`, `src/main.tsx`, `src/services/__tests__/simulatorEngine.test.ts`, `package.json`)**: Migrated `biome.json` to `"preset": "recommended"`, replaced all 6 `!` non-null assertions with explicit null checks/helpers, promoted `noNonNullAssertion` to `"error"`, and enforced `biome lint --error-on-warnings` across `src/`, `scripts/`, `e2e/`, and `playwright.config.ts`.
- **Unconditional Playwright E2E Assertions & Route Stubbing (`e2e/simulator.spec.ts`, `PhoneSimulator.tsx`, `AccountabilityLockoutModal.tsx`, `useEscapeKey.ts`)**: Added `useEscapeKey` hook for clean modal dismissal, deterministic `data-testid` attributes on preset scenario selectors and the block overlay, `page.route()` stubbing for external HTTP/HTTPS requests, strict zero-console-error assertions, and unconditional `03-block-overlay.png` verification.
- **Android Cross-Surface Parity & Detekt Static Analysis (`fixtures/decision-parity.json`, `DecisionEngine.kt`, `DecisionEngineUnitTest.kt`, `android/build.gradle.kts`, `.github/workflows/build-apk.yml`)**: Wired `DecisionEngineUnitTest.kt` to parse `fixtures/decision-parity.json` and assert identical `shouldBlock`/`zone`/`trigger` outcomes across Web and Android, and integrated Detekt (`1.23.5`) into the Android Gradle build and CI workflow.

## [0.12.0] - 2026-11-16 (`versionCode = 25`)
### Added
- **Executable Guardrails & Strict Static Checks (`biome.json`, `tsconfig.json`, `scripts/check-guardrails.mjs`, `scripts/check-version-sync.mjs`)**: Enabled TypeScript `strict` + unused-symbol checks, Biome linting with unidirectional import boundaries, component `useEffect` bans (extracted to `src/hooks/useInterval.ts`), `@ts-ignore`/`as any` bans, Kotlin `core-*` UI/GlobalScope guardrails, and automated `package.json`/`build.gradle.kts`/`CHANGELOG.md` version-sync verification.
- **Feature Map & Playwright E2E Verification (`FEATURE_MAP.md`, `e2e/simulator.spec.ts`, `.github/workflows/build-apk.yml`)**: Added a canonical feature-to-file map and headless Chromium E2E smoke tests with screenshot artifacts uploaded in CI.
- **Cross-Surface Parity & Property-Based Tests (`fixtures/decision-parity.json`, `decisionParity.test.ts`, `properties.test.ts`)**: Added shared canonical decision-pipeline fixtures and `fast-check` property-based invariants for `vectorMath` and `simulatorEngine`.

## [0.11.1] - 2026-11-16 (`versionCode = 24`)
### Fixed
- **Incognito Tab-Switcher Unit Test (`DecisionEngine`)**: Scoped `isActiveIncognitoNode` switcher exclusion to `incognito_switcher` instead of generic `switcher`, preserving `"1 incognito tab"` detection on Chrome's main `tab_switcher_button`.

## [0.11.0] - 2026-11-16 (`versionCode = 23`)
### Added
- **Automated Instagram Agent Feed Benchmark (`instagramBenchmark.ts` & `instagramBenchmark.test.ts`)**: Added a 24-post synthetic Instagram feed benchmark covering safe lifestyle edge cases (portraits, desert dunes, filter discussions, non-explicit art) and all trigger layers (Meta AI alt-text, social triggers, TFLite hard block, k-NN vector memory, and Social Feed Shield).
- **Web Simulator Agent Auto-Scroll (`PhoneSimulator.tsx`)**: Added an interactive `"Agent Feed"` auto-scroll mode with Play/Pause/Step controls and a live accuracy/FP scorecard.
- **Real `.tflite` Pixel Benchmark (`scripts/tflite_pixel_benchmark.py`)**: Added a Python `ai-edge-litert` benchmark script running actual `224x224` pixel frames through `mobilenet_v3_nsfw_quant.tflite`, Gate 3B, and the 512-dim YCbCr spatial descriptor.

### Fixed
- **Social Feed Shield UI-Chrome Dilution (`TFLiteEmbeddingEngine` & `DecisionEngine`)**: Lowered `THRESHOLD_AMBIGUOUS_SEXY` (`0.60f` -> `0.54f`) and social-app `revealingThreshold` (`0.62f` -> `0.55f`) based on empirical `.tflite` testing showing Instagram UI bars dilute visual `Sexy` scores.
- **Accountability Hardening (`BlockOverlayManager`)**: Hid the `"Not NSFW (Allow)"` bypass button on high-confidence blocks (explicit domains, Incognito tabs, custom block rules, and TFLite `HARD_BLOCK` > 0.85) so it only appears on borderline/ambiguous catches.
- **Standard New Tab Incognito False Positive (`DecisionEngine`)**: Tightened `isActiveIncognitoNode` to ignore unselected Chrome tab-switcher/toolbar buttons containing `"incognito"` in their view ID (`incognito_tabs_button`, `tab_switcher_incognito_button`, etc.) and restricted resource-ID matching to active Incognito containers.

## [0.10.4] - 2026-11-16 (`versionCode = 22`)
### Fixed
- **Incognito Tab Detection (`DecisionEngine` & `SentinelAccessibilityService`)**:
  - Fixed a false-positive in `isBrowserOverflowMenu` where Chrome's Incognito New Tab Page prose (*"However, downloads, bookmarks and reading list items will be saved... Your browsing history"*) matched 3 menu keywords (`downloads`, `bookmarks`, `history`) and suppressed Incognito Guard on every Chrome Incognito New Tab Page.
  - Added immediate `TYPE_VIEW_CLICKED` interception (`isIncognitoLaunchClick`) when tapping `"New incognito tab"` / `"New private tab"`.
  - Added trailing settled-window inspection on throttled `TYPE_WINDOW_CONTENT_CHANGED` events, lowered XML `notificationTimeout` to `80ms`, and enabled `flagIncludeNotImportantViews` + `flagRetrieveInteractiveWindows`.
  - Added OS-level `FLAG_SECURE` (`ERROR_TAKE_SCREENSHOT_SECURE_WINDOW`) browser window detection so Incognito/Private tabs are caught even after navigating away from the New Tab Page.

## [0.10.3] - 2026-11-16 (`versionCode = 21`)
### Fixed
- **Android Emulator UI Tests (`SentinelDashboardInstrumentedTest`)**: Replaced `performScrollTo()` with `hasScrollToNodeAction().performScrollToNode(...)` so off-screen `LazyColumn` dashboard buttons and expanded self-test rows are scrolled into composition before assertions.

## [0.10.2] - 2026-11-16 (`versionCode = 20`)
### Fixed
- **Web Simulator CI Dependency Resolution**: Updated `esbuild` devDependency to `^0.28.0` and synced `package-lock.json` to resolve the `npm ci` `ERESOLVE` conflict with `vite@8.3.8`.

## [0.10.1] - 2026-11-15 (`versionCode = 19`)
### Fixed
- **Incognito Tab Detection in Chrome**: Normalized Unicode curly apostrophes (`You’ve gone Incognito`), added Chrome tab-switcher active count detection (`1 incognito tab`), added `incognito_ntp` / `new_tab_incognito` view IDs, increased browser node inspection cap to `120`, and lowered post-window-transition debounce to `80ms` so newly opened Incognito tabs are caught immediately without waiting for typing.

## [0.10.0] - 2026-11-15 (`versionCode = 18`)
### Added
- **Automated Web Simulator Test Suite (`vitest`)**: Unit tests for `vectorMath` and `simulatorEngine` plus React Testing Library smoke tests for `App.tsx`.
- **Android Compose UI & Instrumentation Tests**: Added `SentinelDashboardInstrumentedTest` covering the 7-Point Self-Test and Simulated IG Bikini Block flows, plus expanded `DecisionEngineUnitTest`.
- **GitHub Actions CI**: Added `web-test` and `emulator-test` (`reactivecircus/android-emulator-runner` API 34) jobs to `.github/workflows/build-apk.yml`.

## [0.9.1] - 2026-11-15 (`versionCode = 17`)
### Added
- Automated GitHub Release APK publishing (`CapyGuard-vX.Y.Z.apk`) in GitHub Actions for direct **Obtainium** integration and over-the-air APK updates.

## [0.9.0] - 2026-11-14 (`versionCode = 16`)
### Added
- Dynamic `PackageManager` alternative browser discovery (Via, Cromite, Bromite, Tor, Fennec, Mull, UC, Phoenix, Aloha, Yandex, Opera GX, Dolphin, Puffin, and newly installed browsers).
- Structural WebView & Ad-SDK Sentinel for opened HTML emails, in-app browsers, and mobile ad containers (`AdView`, `admob`, `applovin`, `unityads`, `ironsource`).
- Adult/sketchy ad-network DNS sinkhole rules (`exoclick`, `juicyads`, `trafficjunky`, `popads`, `adsterra`, `crakrevenue`, etc.).

## [0.8.2] - 2026-11-14 (`versionCode = 12`)
### Changed
- **4-Stage Inverted Funnel Battery Optimization**: App-scoped filtering, `flagReportViewIds` IPC optimization, adaptive static-screen backoff, direct `224x224` HardwareBuffer downscaling, 64-bit dHash frame-diff gate, coarse skin/chroma pre-filter, 2-thread XNNPACK CPU inference, lazy 512-dim embedding extraction, and in-memory/LRU caching for `CustomFilterManager` and `SentinelDnsVpnService`.
- **Context-Aware Text & Incognito Filtering**: 3-channel semantic node separation (`urlBarText`, `mediaAltText`, `extractedText`), Chrome 3-dot overflow menu immunity for `"New incognito tab"`, and conversational/meta-filter immunity for `"NSFW"` in chats.

## [0.8.1] - 2026-11-13 (`versionCode = 11`)
### Fixed
- Caught `Throwable` in `TFLiteEmbeddingEngine` and `SentinelAccessibilityService` to prevent service malfunction crashes.

## [0.8.0] - 2026-11-13 (`versionCode = 10`)
### Added
- Bundled GantMan MobileNetV2 NSFW TFLite CNN, local DNS Sinkhole VPN (`1.1.1.3`), and one-tap battery optimization exemption.

## [0.7.0] - 2026-11-12 (`versionCode = 9`)
### Added
- Social Feed Bikini Shield (Instagram/Facebook AI alt-text + torso skin clusters) and 6-point on-device self-test simulator.

## [0.6.0] - 2026-11-12 (`versionCode = 8`)
### Added
- Incognito Guard, Settings Self-Defense, Night Owl Zen Mode, and 512-dim spatial perceptual descriptor.

## [0.5.1] - 2026-11-12 (`versionCode = 7`)
### Fixed
- Verified partner passcode before `disarmLockdown` in `AccountabilityPasscodeDialog`.

## [0.5.0] - 2026-11-12 (`versionCode = 6`)
### Added
- CapyGuard Zen theme, smart browser tab redirect, custom block/whitelist filters, and Zen streak stats.

## [0.4.1] - 2026-11-11 (`versionCode = 5`)
### Fixed
- Removed `@Synchronized` on `suspend fun warmUpCache` and cleaned up `AndroidManifest.xml`.

## [0.4.0] - 2026-11-11 (`versionCode = 4`)
### Added
- Multi-module Gradle build (`:core-policy`, `:core-interceptor`, `:core-ml`, `:core-learning`, `:core-decision`, `:app`), Accessibility mode, and GitHub Actions APK pipeline.

## [0.3.0] - 2026-11-10 (`versionCode = 3`)
### Added
- Rebranded to CapyGuard and added Accountability Partner Passcode Lock.

## [0.2.0] - 2026-11-09 (`versionCode = 2`)
### Added
- Phone testing guide and app navigation simulator.

## [0.1.0] - 2026-11-07 (`versionCode = 1`)
### Added
- Initial SentinelEdge project scaffold, Vite/React simulator, and Android module structure.
