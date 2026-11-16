# Changelog

All notable changes to **CapyGuard (SentinelEdge)** are documented in this file.
Versioning follows Semantic Versioning (`v0.X.Y`):
- **Minor (`0.X.0`)**: New features (`feat`)
- **Patch (`0.X.Y`)**: Bug fixes and performance updates (`fix`, `perf`)
- **Android `versionCode`**: Monotonically incremented integer on every release.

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
