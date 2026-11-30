# CapyGuard Android Distribution Guide & Evaluation

**Current Version:** `v0.20.0` (`versionCode = 58`, `applicationId = "com.capyguard.app"`, `minSdk = 31`, `targetSdk = 34`)  
**License:** MIT (Zero trackers, zero analytics, zero GMS/Firebase SDKs)  
**User Guide:** For consumer onboarding and step-by-step installation, see [`docs/INSTALLATION.md`](./INSTALLATION.md).

This document evaluates CapyGuard's four Android distribution tracks and records the exact technical, policy, and CI/CD requirements for each.

---

## 1. Obtainium / GitHub Releases (Primary — Live)

Obtainium is the primary, zero-compromise distribution channel for CapyGuard.

- **One-Tap Deep Link:** `obtainium://add/https://github.com/tooooshi/CapyGuard`
- **CI Build & Release Flow (`.github/workflows/build-apk.yml`):**
  - The `build` job runs `gradle detekt test --continue` and builds an R8-minified, resource-shrunk release APK (`gradle :app:assembleRelease --stacktrace`) using `android/app/proguard-rules.pro`.
  - When GitHub Actions signing secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) are configured on `main` / `workflow_dispatch`, CI decodes the keystore to `$RUNNER_TEMP/capyguard-release.keystore`, signs `android/app/build/outputs/apk/release/app-release.apk`, uploads it as `CapyGuard-Release-APK`, and deletes the temporary keystore in an `if: always()` cleanup step.
  - On PRs and forks without signing secrets, CI runs `gradle :app:assembleDebug :app:assembleRelease --stacktrace` (validating both debug APK assembly and R8 minification/shrinking) and uploads `app-debug.apk`.
  - The `release` job is gated on `[web-test, emulator-test, build]`, requires the signed `CapyGuard-Release-APK` artifact (failing explicitly rather than publishing an unsigned or debug APK), and publishes `CapyGuard-v${VERSION}.apk` to GitHub Releases.
- **Externalized Release Signing (`android/app/build.gradle.kts`):**
  - Release signing credentials are supplied exclusively via environment variables (`KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`). No keystore or password is committed to git (`*.keystore`, `*.jks`, and `keystore.properties` are gitignored).
  - `buildTypes.debug` uses Android's standard local debug keystore so local development, PRs, forks, and emulator tests work out of the box without release secrets.
- **One-Time Migration Note (Legacy `com.sentinel.edge` Beta Builds):**
  - Pre-public beta builds used `applicationId = "com.sentinel.edge"`. Public releases use `applicationId = "com.capyguard.app"`.
  - Existing beta users should perform a one-time migration:
    1. Open CapyGuard → **Partner Tab** → **Backup Rules** (export your custom rules/settings).
    2. Uninstall the old `com.sentinel.edge` beta APK.
    3. Install the new `CapyGuard-vX.Y.Z.apk` (`com.capyguard.app`) via Obtainium or GitHub Releases.
    4. Re-import your backed-up rules and re-enable Accessibility / DNS permissions.
  - All subsequent Obtainium updates signed with the externalized release keystore will upgrade seamlessly in place.

---

## 2. IzzyOnDroid (Recommended Next — Ready)

IzzyOnDroid (`apt.izzysoft.de/fdroid/repo`) is the lowest-friction third-party F-Droid-compatible repository and is ready for submission.

### Readiness Checklist
- [x] **FOSS License & Zero Trackers:** MIT-licensed with zero proprietary analytics, ads, or GMS/Firebase dependencies (`android/app/build.gradle.kts`, `android/app/src/main/AndroidManifest.xml`).
- [x] **Scoped `<queries>` Manifest:** `QUERY_ALL_PACKAGES` has been replaced with scoped `<queries>` intents for launcher apps and browsers.
- [x] **Permitted ML Assets:** IzzyOnDroid permits bundled `.tflite` models (`android/app/src/main/assets/mobilenet_v3_nsfw_quant.tflite`, `noCompress += "tflite"` in `android/app/build.gradle.kts`).
- [x] **Signed R8 Release APK Asset:** `.github/workflows/build-apk.yml` attaches a privately-signed, R8-minified `CapyGuard-vX.Y.Z.apk` (`assembleRelease` + `proguard-rules.pro`) to GitHub Releases.
- [x] **Fastlane Metadata:** Populated under `fastlane/metadata/android/en-US/` (`title.txt`, `short_description.txt`, `full_description.txt`, `changelogs/`).

---

## 3. Official F-Droid (`fdroiddata` — Blocked / Future)

Submission to the official `fdroiddata` repository is **currently blocked** by one FOSS/reproducibility policy:

1. **Prebuilt 17 MB ML Binary Blob:**
   - `android/app/src/main/assets/mobilenet_v3_nsfw_quant.tflite` (~17 MB) is checked into git without an in-repo reproducible training/quantization/export script. Official F-Droid builds require all binary assets to be built from source or fetched from an approved reproducible source.

*(Previously, a committed keystore and `assembleDebug` release artifacts were also blockers; both have been resolved by externalizing the signing keystore and publishing `assembleRelease` APKs.)*

### Reference `com.capyguard.app.yml` Template (For Future Use)
Once the `.tflite` model has a reproducible build/fetch step:

```yaml
Categories:
  - Internet
  - Security
License: MIT
AuthorName: tooooshi
SourceCode: https://github.com/tooooshi/CapyGuard
IssueTracker: https://github.com/tooooshi/CapyGuard/issues
Changelog: https://github.com/tooooshi/CapyGuard/blob/main/CHANGELOG.md

AutoName: CapyGuard
RepoType: git
Repo: https://github.com/tooooshi/CapyGuard.git

Builds:
  - versionName: 0.19.3
    versionCode: 53
    commit: v0.19.3
    subdir: android/app
    gradle:
      - yes

AutoUpdateMode: Version
UpdateCheckMode: Tags
CurrentVersion: 0.19.3
CurrentVersionCode: 53
```

---

## 4. Google Play (`playLite` — Deferred)

Creating a `playLite` Gradle product flavor is **explicitly deferred** based on permission, architecture, and CI/CD trade-offs.

### Permission & Play-Sensitive API Audit
| Permission / Capability | Source Location | Play Store Risk |
| :--- | :--- | :--- |
| `BIND_ACCESSIBILITY_SERVICE` | `android/app/src/main/AndroidManifest.xml` | High — Play restricts Accessibility APIs to disability-assistance or strictly approved core use cases. |
| `canTakeScreenshot="true"` | `android/app/src/main/res/xml/accessibility_service_config.xml` | Very High — Real-time screen capture via Accessibility triggers heightened Play policy scrutiny. |
| `SYSTEM_ALERT_WINDOW` | `android/app/src/main/AndroidManifest.xml` | Medium — Overlay permission requires policy justification. |
| `BIND_DEVICE_ADMIN` | `android/app/src/main/AndroidManifest.xml` | Medium–High — Device Admin / anti-tamper policies require Play declaration. |
| `BIND_VPN_SERVICE` (`specialUse`) | `android/app/src/main/AndroidManifest.xml` | Medium–High — `VpnService` + `FOREGROUND_SERVICE_SPECIAL_USE` require Play VPN policy review. |

### Why `productFlavors` (`obtainiumFull` / `playLite`) Is Deferred
1. **Strips CapyGuard's Core Moat:** Removing `BIND_ACCESSIBILITY_SERVICE`, `canTakeScreenshot="true"`, and `SYSTEM_ALERT_WINDOW` disables 3-channel UI inspection, Social Feed Bikini Shield, Meta AI alt-text filtering, embedded WebView/Ad-SDK detection, MobileNetV3 TFLite visual scanning, k-NN vector memory, Incognito Guard, and Settings Self-Defense—reducing CapyGuard to a DNS-only VPN (`SentinelDnsVpnService`) + `DeviceAdmin`.
2. **Remaining Play Policy Friction & Net-New Code:** Even without Accessibility, `BIND_VPN_SERVICE` and `BIND_DEVICE_ADMIN` still face Play Console review, and `UsageStatsManager` would need to be built from scratch to replace foreground app detection.
3. **CI / Output Path Breakage:** Adding `productFlavors` in `android/app/build.gradle.kts` changes AGP's output path from `android/app/build/outputs/apk/debug/app-debug.apk` to `android/app/build/outputs/apk/<flavor>/debug/app-<flavor>-debug.apk`, requiring updates to `.github/workflows/build-apk.yml` and Obtainium release naming.
