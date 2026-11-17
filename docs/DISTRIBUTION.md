# CapyGuard Android Distribution Guide & Evaluation

**Current Version:** `v0.12.3` (`versionCode = 28`, `applicationId = "com.sentinel.edge"`, `minSdk = 31`, `targetSdk = 34`)  
**License:** MIT (Zero trackers, zero analytics, zero GMS/Firebase SDKs)

This document evaluates CapyGuard's four Android distribution tracks and records the exact technical, policy, and CI/CD requirements for each.

---

## 1. Obtainium / GitHub Releases (Primary — Live)

Obtainium is the primary, zero-compromise distribution channel for CapyGuard.

- **One-Tap Deep Link:** `obtainium://add/https://github.com/tooooshi/Antidegen`
- **CI Build & Release Flow (`.github/workflows/build-apk.yml`):**
  - The `build` job (`.github/workflows/build-apk.yml:141-199`) runs `gradle detekt test --continue` (line `170`) and `gradle :app:assembleDebug --stacktrace` (line `174`).
  - It uploads `android/app/build/outputs/apk/debug/app-debug.apk` as a workflow artifact (line `180`) and publishes `CapyGuard-v${VERSION}.apk` to GitHub Releases on `push` / `workflow_dispatch` (lines `184-199`).
- **Keystore Continuity (`android/app/build.gradle.kts:28-40`):**
  - `signingConfigs.create("release")` (lines `28-35`) references the checked-in `android/app/capyguard.keystore` (`storePassword = "capyguard"`, `keyAlias = "capyguard"`).
  - Both `buildTypes.debug` (line `39`) and `buildTypes.release` (line `42`) use `signingConfigs.getByName("release")`.
  - Keeping this deterministic signing key ensures Obtainium users receive seamless in-place APK upgrades without Android `"Signing certificate mismatch"` errors.

---

## 2. IzzyOnDroid (Recommended Next — Ready)

IzzyOnDroid (`apt.izzysoft.de/fdroid/repo`) is the lowest-friction third-party F-Droid-compatible repository and is ready for submission.

### Readiness Checklist
- [x] **FOSS License & Zero Trackers:** MIT-licensed with zero proprietary analytics, ads, or GMS/Firebase dependencies (`android/app/build.gradle.kts:80-121`, `android/app/src/main/AndroidManifest.xml:19-20`).
- [x] **Permitted ML Assets:** IzzyOnDroid permits bundled `.tflite` models (`android/app/src/main/assets/mobilenet_v3_nsfw_quant.tflite`, `noCompress += "tflite"` at `android/app/build.gradle.kts:75-77`).
- [x] **GitHub Release APK Asset:** `.github/workflows/build-apk.yml:184-199` already attaches `CapyGuard-vX.Y.Z.apk` to GitHub Releases.
- [x] **Fastlane Metadata:** Populated under `fastlane/metadata/android/en-US/` (`title.txt`, `short_description.txt`, `full_description.txt`, `changelogs/28.txt`).

### Note on `assembleRelease` vs. `assembleDebug`
- `.github/workflows/build-apk.yml:174` currently publishes `app-debug.apk` (`gradle :app:assembleDebug`).
- IzzyOnDroid strongly prefers R8-minified/shrunk release builds (`assembleRelease`, configured at `android/app/build.gradle.kts:41-49`).
- **Upgrade Continuity Caveat:** If CI is switched to `assembleRelease` in the future, it must continue signing with `capyguard.keystore` (or accept a one-time uninstall/reinstall for existing Obtainium users if migrating to a private CI-secret keystore).

---

## 3. Official F-Droid (`fdroiddata` — Blocked / Future)

Submission to the official `fdroiddata` repository is **currently blocked** by two FOSS/reproducibility policies:

1. **Prebuilt 17 MB ML Binary Blob:**
   - `android/app/src/main/assets/mobilenet_v3_nsfw_quant.tflite` (~17 MB) is checked into git without an in-repo reproducible training/quantization/export script. Official F-Droid builds require all binary assets to be built from source or fetched from an approved reproducible source.
2. **Publicly Committed Keystore & Debug Release Artifact:**
   - `android/app/capyguard.keystore` is committed in git (`android/app/build.gradle.kts:28-35`) and `.github/workflows/build-apk.yml:174` builds `assembleDebug`. Official F-Droid either builds from source and signs with F-Droid's own key, or requires reproducible unsigned builds matching a privately-signed `assembleRelease` APK.

### Reference `com.sentinel.edge.yml` Template (For Future Use)
Once the `.tflite` model has a reproducible build/fetch step and `assembleRelease` is used:

```yaml
Categories:
  - Internet
  - Security
License: MIT
AuthorName: tooooshi
SourceCode: https://github.com/tooooshi/Antidegen
IssueTracker: https://github.com/tooooshi/Antidegen/issues
Changelog: https://github.com/tooooshi/Antidegen/blob/main/CHANGELOG.md

AutoName: CapyGuard
RepoType: git
Repo: https://github.com/tooooshi/Antidegen.git

Builds:
  - versionName: 0.12.3
    versionCode: 28
    commit: v0.12.3
    subdir: android/app
    gradle:
      - yes

AutoUpdateMode: Version
UpdateCheckMode: Tags
CurrentVersion: 0.12.3
CurrentVersionCode: 28
```

---

## 4. Google Play (`playLite` — Deferred)

Creating a `playLite` Gradle product flavor is **explicitly deferred** based on permission, architecture, and CI/CD trade-offs.

### Permission & Play-Sensitive API Audit
| Permission / Capability | Source Location | Play Store Risk |
| :--- | :--- | :--- |
| `BIND_ACCESSIBILITY_SERVICE` | `android/app/src/main/AndroidManifest.xml:6,69-82` | High — Play restricts Accessibility APIs to disability-assistance or strictly approved core use cases. |
| `canTakeScreenshot="true"` | `android/app/src/main/res/xml/accessibility_service_config.xml:8` (`SentinelAccessibilityService.kt:836`) | Very High — Real-time screen capture via Accessibility triggers heightened Play policy scrutiny. |
| `SYSTEM_ALERT_WINDOW` | `android/app/src/main/AndroidManifest.xml:8` | Medium — Overlay permission requires policy justification. |
| `QUERY_ALL_PACKAGES` | `android/app/src/main/AndroidManifest.xml:16-17` (`tools:ignore="QueryAllPackagesCondition"`) | High — Restricted broad package visibility declaration. |
| `BIND_DEVICE_ADMIN` | `android/app/src/main/AndroidManifest.xml:7,50-66` | Medium–High — Device Admin / anti-tamper policies require Play declaration. |
| `BIND_VPN_SERVICE` (`specialUse`) | `android/app/src/main/AndroidManifest.xml:13,85-96` | Medium–High — `VpnService` + `FOREGROUND_SERVICE_SPECIAL_USE` require Play VPN policy review. |

### Why `productFlavors` (`obtainiumFull` / `playLite`) Is Deferred
1. **Strips CapyGuard's Core Moat:** Removing `BIND_ACCESSIBILITY_SERVICE`, `canTakeScreenshot="true"`, and `SYSTEM_ALERT_WINDOW` disables 3-channel UI inspection, Social Feed Bikini Shield, Meta AI alt-text filtering, embedded WebView/Ad-SDK detection, MobileNetV3 TFLite visual scanning, k-NN vector memory, Incognito Guard, and Settings Self-Defense—reducing CapyGuard to a DNS-only VPN (`SentinelDnsVpnService`) + `DeviceAdmin`.
2. **Remaining Play Policy Friction & Net-New Code:** Even without Accessibility, `BIND_VPN_SERVICE` and `BIND_DEVICE_ADMIN` still face Play Console review, and `UsageStatsManager` (0 occurrences in `android/`) would need to be built from scratch to replace foreground app detection.
3. **CI / Output Path Breakage:** Adding `productFlavors` in `android/app/build.gradle.kts` changes AGP's output path from `android/app/build/outputs/apk/debug/app-debug.apk` to `android/app/build/outputs/apk/<flavor>/debug/app-<flavor>-debug.apk`, breaking `.github/workflows/build-apk.yml:180,192` and Obtainium release naming.

### Future `<queries>` Manifest Cleanup Note
- `BlockOverlayManager.kt:144,154` only calls `pm.queryIntentActivities(...)` with `Intent.CATEGORY_APP_BROWSER` and `Intent.CATEGORY_BROWSABLE` (`https://www.example.com`)—it never calls `getInstalledApplications` or `getInstalledPackages`.
- In a future manifest cleanup, `QUERY_ALL_PACKAGES` (`android/app/src/main/AndroidManifest.xml:16-17`) can be replaced with a scoped `<queries>` declaration for browser intents, reducing permission footprint even on Obtainium/IzzyOnDroid builds.
