# CapyGuard (Antidegen) 🦫🛡️

**CapyGuard** is a privacy-first, on-device Android content blocker and accountability companion designed to block NSFW content, suggestive social media feeds, and adult ad networks in real time—without a single pixel or URL ever leaving your phone.

---

## ✨ Features

- **100% On-Device AI & Vision**
  - Runs a quantized **MobileNetV2 NSFW TFLite** model alongside a **512-dim spatial perceptual k-NN engine** (`Room` database) directly on your device.
  - **Context-Aware Semantic Inspection**: Evaluates URL bars, media alt-text (e.g., Instagram/Facebook AI accessibility descriptions), and page text separately to prevent false positives in normal chats.
- **Universal Browser, WebView & Ad Coverage**
  - Automatically detects installed browsers via `PackageManager` (Chrome, Brave, Firefox, Edge, Opera, Tor, Mull, Cromite, Via, DuckDuckGo, and more).
  - Inspects embedded in-app `WebView` containers (such as HTML emails) and mobile ad SDK views (`AdMob`, `AppLovin`, `UnityAds`, `IronSource`).
- **Local DNS Sinkhole VPN**
  - Routes DNS queries through Cloudflare Family (`1.1.1.3`) and blocks major adult sites and sketchy ad networks (`exoclick`, `juicyads`, `trafficjunky`, `popads`, `adsterra`, etc.) at the network layer.
- **Anti-Tamper & Accountability**
  - **Partner Passcode Lock**: Requires an accountability partner's PIN to disarm protection or change rules.
  - **Incognito Guard & Smart Tab Redirect**: Automatically closes or redirects private/incognito browsing sessions.
  - **Settings Self-Defense & Optional Device Owner (`dpm`) Lockdown**: Prevents force-stopping, uninstalling, or disabling the Accessibility/VPN services.
- **Battery-Conscious 4-Stage Inverted Funnel**
  - Uses app-scoped filtering, adaptive static-screen backoff, 64-bit `dHash` frame-diff gating, and coarse skin/chroma pre-filtering so the neural network only runs when the screen meaningfully changes.

---

## 📂 Project Structure

This repository contains both the **native Android application** and an **interactive Web Simulator**:

- **[`android/`](./android)** — Multi-module Kotlin / Jetpack Compose Android app:
  - `:app` — CapyGuard UI, Zen dashboard, self-test suite, and service orchestration
  - `:core-interceptor` — Accessibility Service, Window/WebView/Ad-SDK inspector, and Local DNS VPN Service
  - `:core-ml` — TFLite NSFW CNN & 512-dim perceptual embedding extractor
  - `:core-learning` — On-device Room vector store & k-NN similarity search
  - `:core-decision` — Multi-signal risk fusion engine (URL, text, alt-text, visual CNN, k-NN)
  - `:core-policy` — Device Owner (`DevicePolicyManager`) & anti-tamper enforcement
- **[`src/`](./src)** — React + TypeScript + Tailwind CSS interactive simulator and architecture explorer.

---

## 🚀 Getting Started

### 1. Android App

**Download Prebuilt APK:**
Grab the latest `app-debug.apk` from the **GitHub Actions** workflow artifacts or the **Releases** page.

**Build from Source:**
```bash
cd android
./gradlew assembleDebug
```
The compiled APK will be generated at `android/app/build/outputs/apk/debug/app-debug.apk`.

### 2. Interactive Web Simulator

To run the browser-based simulator and architecture guide locally:

```bash
npm install
npm run dev
```
Then open `http://localhost:3000` in your browser.

---

## 🔒 Privacy

CapyGuard operates **100% offline and on-device**:
- **No cloud servers or telemetry**: Screen captures are downscaled in memory (`224x224` `HardwareBuffer`), evaluated in milliseconds, and immediately recycled.
- **No browsing history logs**: Text and URL checks happen strictly in volatile memory.

---

## 📄 License

MIT
