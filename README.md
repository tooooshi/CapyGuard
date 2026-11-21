# CapyGuard (Antidegen) 🦫🛡️

**CapyGuard** is a privacy-first, on-device Android content blocker and accountability companion—paired with a Manifest V3 browser extension—designed to block NSFW content, suggestive social media feeds, and adult ad networks in real time without a single pixel or URL ever leaving your device.

---

## ✨ Features

- **100% On-Device AI & Vision**
  - Runs a quantized **MobileNetV2 NSFW TFLite** model (bundled as `android/app/src/main/assets/mobilenet_v3_nsfw_quant.tflite`) alongside a **512-dim spatial perceptual k-NN engine** (`Room` database) directly on your device.
  - **Context-Aware Semantic Inspection**: Evaluates URL bars, media alt-text (e.g., Instagram/Facebook AI accessibility descriptions), and page text separately to prevent false positives in normal chats.
- **Universal Browser, WebView & Ad Coverage**
  - Automatically detects installed browsers via `PackageManager` (Chrome, Brave, Firefox, Edge, Opera, Tor, Mull, Cromite, Via, DuckDuckGo, and more).
  - Inspects embedded in-app `WebView` containers (such as HTML emails) and mobile ad SDK views (`AdMob`, `AppLovin`, `UnityAds`, `IronSource`).
- **Local DNS Sinkhole VPN**
  - Routes DNS queries through Cloudflare Family (`1.1.1.3`) and blocks major adult sites and sketchy ad networks (`exoclick`, `juicyads`, `trafficjunky`, `popads`, `adsterra`, etc.) at the network layer.
- **Anti-Tamper & Accountability**
  - **Partner Passcode Lock**: Requires an accountability partner's PIN or offline unlock token to disarm protection or change rules.
  - **Incognito Guard & Smart Tab Redirect**: Automatically closes or redirects private/incognito browsing sessions.
  - **Settings Self-Defense & Optional Device Owner (`dpm`) Lockdown**: Prevents force-stopping, uninstalling, or disabling the Accessibility/VPN services.
- **Battery-Conscious 4-Stage Inverted Funnel**
  - Uses app-scoped filtering, adaptive static-screen backoff, 64-bit `dHash` frame-diff gating, and coarse skin/chroma pre-filtering so the neural network only runs when the screen meaningfully changes.

---

## 📂 Project Structure

This repository contains both the **native Android application** and the **MV3 Browser Extension**:

- **[`android/`](./android)** — Multi-module Kotlin / Jetpack Compose Android app:
  - `:app` — CapyGuard UI, Zen dashboard, self-test suite, and service orchestration
  - `:core-common` — Shared encrypted `SharedPreferences` storage (`EncryptedPrefsStore`)
  - `:core-interceptor` — Accessibility Service, Window/WebView/Ad-SDK inspector, and Local DNS VPN Service
  - `:core-ml` — TFLite NSFW CNN & 512-dim perceptual embedding extractor
  - `:core-learning` — On-device Room vector store & k-NN similarity search
  - `:core-decision` — Multi-signal risk fusion engine (URL, text, alt-text, visual CNN, k-NN)
  - `:core-policy` — Device Owner (`DevicePolicyManager`), Partner Passcode/Webhook, and anti-tamper enforcement
- **[`extension/`](./extension)** — Manifest V3 Browser Extension (Chromium & Firefox) with a shared TypeScript decision & vector-math core (`extension/src/core/`) verified for parity with Android `:core-decision`.

---

## 🚀 Getting Started

### 1. Android App

**Recommended (Consumer — Obtainium / Direct APK):**
1. **Automatic Updates via [Obtainium](https://obtainium.imranr.dev/):**
   - Tap the one-tap deep link `obtainium://add/https://github.com/tooooshi/Antidegen` on your Android phone, or add `https://github.com/tooooshi/Antidegen` inside Obtainium to automatically track and install `CapyGuard-vX.Y.Z.apk` updates.
2. **Direct APK Download:**
   - Download the latest `CapyGuard-vX.Y.Z.apk` from **[GitHub Releases](https://github.com/tooooshi/Antidegen/releases/latest)** and allow *"Install unknown apps"* when prompted.
3. **4-Step In-App Setup (No PC or USB cable required):**
   - Enable **CapyGuard Zen Shield** in `Settings > Accessibility`.
   - Grant **Unrestricted Battery** so the shield stays alive in the background.
   - Enable the **Local DNS Sinkhole VPN (`1.1.1.3`)**.
   - Set an **Accountability Partner PIN** to lock settings and prevent tampering.

**Build from Source (Developer / Optional ADB Device Owner):**
```bash
cd android
./gradlew assembleDebug
```
The compiled APK will be generated at `android/app/build/outputs/apk/debug/app-debug.apk`. For optional Device Owner anti-tamper lockdown via USB debugging:
```bash
adb shell dpm set-device-owner com.sentinel.edge/.policy.SentinelDeviceAdminReceiver
```

> **Note on the bundled TFLite model (`mobilenet_v3_nsfw_quant.tflite`):** The asset contains GantMan's quantized MobileNetV2 NSFW weights stored under the historical `mobilenet_v3_nsfw_quant.tflite` filename (`~17 MB`). This static binary is intentionally kept directly in git (rather than Git LFS or a runtime download) to guarantee zero-friction 100% offline builds, avoid GitHub Free LFS bandwidth caps in CI, and preserve immutable release tags for Obtainium without rewriting git history.

### 2. MV3 Browser Extension

Build, test, and run end-to-end verification for the Manifest V3 browser extension:

```bash
npm install
npm run build:extension
npm test
npm run test:e2e
```

To load the built extension locally, open `chrome://extensions` (or `about:debugging#/runtime/this-firefox` in Firefox), enable **Developer mode**, and load the unpacked `extension/dist/` directory.

---

## 🔒 Privacy

CapyGuard operates **100% offline and on-device**:
- **No cloud servers or telemetry**: Screen captures are downscaled in memory (`224x224` `HardwareBuffer`), evaluated in milliseconds, and immediately recycled.
- **No browsing history logs**: Text and URL checks happen strictly in volatile memory.

---

## 📄 License

[MIT](./LICENSE)
