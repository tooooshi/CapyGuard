# Antidegen (CapyGuard) Agent Instructions

## 0. Mandatory Start-of-Session Check: Single Change vs. Multi-Change Batch
At the **start of any coding task or session** (before making changes or pushing), **always ask the user** whether this is:
- **A Single-Change Session:** Bump the version, tag, and push to GitHub immediately once the change is complete (triggering the GitHub Actions APK build for Obtainium).
- **A Multi-Change Batch Session:** Make and verify each change locally without bumping the version or pushing after every step, and wait until the user says the batch is complete before doing **one single** version bump, `CHANGELOG.md` entry, annotated git tag, and push.

## Mandatory Release & Versioning Convention
Whenever a release is ready to be committed and pushed to GitHub (either immediately in a single-change session, or at the end of a multi-change batch session), **always** keep version tracking in sync:

1. **Semantic Version Bump (`0.X.Y`):**
   - **Minor bump (`0.X.0`)** for new features (`feat`).
   - **Patch bump (`0.X.Y`)** for bug fixes or performance updates (`fix`, `perf`).
2. **Android `versionCode` & `versionName`:**
   - Update [`android/app/build.gradle.kts`](android/app/build.gradle.kts): increment `versionCode` by at least `1` (strictly monotonic so Android allows in-place APK upgrades) and set `versionName = "X.Y.Z"`.
3. **Package & MV3 Extension Manifest (`package.json` & `extension/manifest.json`):**
   - Update `"version": "X.Y.Z"` in [`package.json`](package.json) and [`extension/manifest.json`](extension/manifest.json) to match `versionName`.
4. **Changelog:**
   - Prepend a dated entry for `[X.Y.Z]` (`versionCode = N`) in [`CHANGELOG.md`](CHANGELOG.md).
5. **Annotated Git Tags & Push:**
   - Create an annotated git tag `git tag -a vX.Y.Z -m "vX.Y.Z: <summary>"` on the release commit and push with `git push origin main --follow-tags`.
6. **Post-Push CI & Release Verification Gate (Mandatory):**
   - Never declare a release ready for Obtainium immediately after `git push`.
   - Verify via `gh run list --limit 5 --json databaseId,workflowName,status,headSha,url` that a `Build Android APK` workflow run matching the pushed `HEAD` SHA starts and reaches `in_progress` with active jobs.
   - If no run appears or the run stays stuck in `queued` with `0` jobs for more than 90 seconds, automatically trigger a fallback run with `gh workflow run build-apk.yml --ref main`.
   - Watch the active run with `gh run watch <run-id> --exit-status` and confirm `gh release view vX.Y.Z` exists before reporting the release as live.

## Verification & Feature Map
- Consult [`FEATURE_MAP.md`](FEATURE_MAP.md) to locate MV3 Browser Extension (`extension/`) and Android source files before editing.
- Before committing or releasing, run `npm run lint && npm test && npm run test:e2e && npm run build` (enforces strict TypeScript, Biome, architectural guardrails, version sync, unit/parity/property tests, and Playwright E2E).
- **Pre-Release Android CI Gate:** Whenever `android/` files are modified:
  - Run `./gradlew detekt testDebugUnitTest :app:assembleDebug` locally from `android/` if the Android SDK & Gradle are available.
  - If local Gradle execution is unavailable (e.g., sandboxed cloud VM without Android SDK), **never push an annotated release tag directly to `main`**. Instead, push to a branch, open a PR to `main`, wait for the `Build Android APK` GitHub Actions check (`gh pr checks --watch`) to pass `detekt`, Android unit tests, and APK assembly, and only then merge and push the `vX.Y.Z` tag.
