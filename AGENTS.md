# Antidegen (CapyGuard) Agent Instructions

## Mandatory Release & Versioning Convention
Whenever code changes are made to this repository (in any chat, new or old), **always** keep version tracking in sync before committing and pushing:

1. **Semantic Version Bump (`0.X.Y`):**
   - **Minor bump (`0.X.0`)** for new features (`feat`).
   - **Patch bump (`0.X.Y`)** for bug fixes or performance updates (`fix`, `perf`).
2. **Android `versionCode` & `versionName`:**
   - Update [`android/app/build.gradle.kts`](android/app/build.gradle.kts): increment `versionCode` by at least `1` (strictly monotonic so Android allows in-place APK upgrades) and set `versionName = "X.Y.Z"`.
3. **Web Simulator `package.json`:**
   - Update `"version": "X.Y.Z"` in [`package.json`](package.json) to match `versionName`.
4. **Changelog:**
   - Prepend a dated entry for `[X.Y.Z]` (`versionCode = N`) in [`CHANGELOG.md`](CHANGELOG.md).
5. **Annotated Git Tags & Push:**
   - Create an annotated git tag `git tag -a vX.Y.Z -m "vX.Y.Z: <summary>"` on the release commit and push with `git push origin main --follow-tags`.
