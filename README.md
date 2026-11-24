# CapyGuard (Antidegen) 🦫🛡️

[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](./LICENSE)
[![GitHub Release](https://img.shields.io/github/v/release/tooooshi/Antidegen?include_prereleases&label=Latest%20Release)](https://github.com/tooooshi/Antidegen/releases/latest)
[![Android Min SDK](https://img.shields.io/badge/Android-12%2B%20(API%2031%2B)-green.svg)](android/)
[![100% On-Device](https://img.shields.io/badge/Privacy-100%25%20On--Device-success.svg)](#-privacy-guarantee)
[![Zero Trackers](https://img.shields.io/badge/Trackers-0-brightgreen.svg)](#-privacy-guarantee)

**CapyGuard** is a 100% on-device, privacy-first Android content blocker and accountability companion—paired with a Manifest V3 browser extension. It blocks adult content, suggestive social media feeds, and adult ad networks in real time, and helps replace compulsive app doomscrolling with mindful reflection—**without a single pixel, URL, or keystroke ever leaving your phone**.

> 💡 **Ready to beta test?** Check out the [Quick Start for Beta Testers](#-quick-start-for-beta-testers) or read the complete [Beta Tester & Installation Manual](./docs/INSTALLATION.md).

---

## 🚀 Quick Start for Beta Testers

Testing CapyGuard takes only **2–3 minutes** to install and configure. No root, computer, or USB cable is required.

### 1. Download & Install

| Method | Instructions | Best For |
| :--- | :--- | :--- |
| **Obtainium** *(Recommended)* | Tap the one-tap link: **[`obtainium://add/https://github.com/tooooshi/Antidegen`](obtainium://add/https://github.com/tooooshi/Antidegen)**<br>*(or add `https://github.com/tooooshi/Antidegen` inside [Obtainium](https://github.com/ImranR98/Obtainium))* | **Automatic updates** whenever new beta releases are published. |
| **Direct APK** | Download `CapyGuard-vX.Y.Z.apk` from **[GitHub Releases](https://github.com/tooooshi/Antidegen/releases/latest)**.<br>Tap **Download anyway** → tap the downloaded file → tap **Install**. | Quickest 1-minute manual install. |

### 2. The "Big 3" Permissions Checklist

When you launch CapyGuard, activate these 3 permissions on the **Zen Shield Dashboard**:

1. **🛡️ CapyGuard Zen Shield (`Settings > Accessibility > Downloaded apps > CapyGuard Zen Shield`)**:
   - Inspects URLs, social media captions, and distraction apps in real time.
   - *Android 13/14/15 Note:* If Android greys out the switch saying *"Restricted setting"*, go to `Settings > Apps > CapyGuard > 3 dots (⋮) > Allow restricted settings`, enter your phone PIN, and turn it ON.
2. **⚡ Unrestricted Battery (`Settings > Apps > CapyGuard > Battery > Unrestricted`)**:
   - Prevents your phone's battery manager from killing the shield in the background.
3. **🌐 Local DNS Sinkhole VPN (Tap "Start DNS Shield" in the app)**:
   - Accept Android's system VPN prompt to block adult domains and ad networks at the network layer via Cloudflare Family (`1.1.1.3`).
4. **🤝 Set an Accountability Partner PIN (Optional / Recommended)**:
   - Have a trusted friend, spouse, or mentor set a 4-digit PIN so you cannot impulsively turn off protection.

👉 **Need step-by-step screenshots or manufacturer-specific instructions?** See the full [**Installation Manual (`docs/INSTALLATION.md`)**](./docs/INSTALLATION.md).

---

## ✨ Features

- **🧠 100% On-Device AI & Vision**
  - Runs a quantized **MobileNetV2 NSFW TFLite** model (`android/app/src/main/assets/mobilenet_v3_nsfw_quant.tflite`) paired with a **512-dim perceptual k-NN vector memory** (`Room` database) strictly on your processor.
  - **Context-Aware Semantic Inspection**: Separately evaluates URL bars, media alt-text (Instagram / Facebook AI accessibility descriptions), and page text to prevent false positives in normal conversations.
- **📖 Scripture App & Website Gate (Distraction Blocker)**
  - Select distracting apps (e.g. YouTube, Instagram, Reddit) or websites (`x.com`, `reddit.com`) to gate behind an offline Bible reading timer and reflection challenge.
  - Grants time-boxed unlock passes (5–60 min) so you can get what you need without getting sucked in.
- **👙 Social Feed Bikini Shield & AI Alt-Text Filter**
  - Intercepts suggestive feeds, thirst traps, and revealing imagery on Instagram Explore, Reels, and TikTok before you get distracted.
- **🌐 Local DNS Sinkhole VPN**
  - Routes DNS queries through Cloudflare Family (`1.1.1.3`) and blocks major adult sites and shady ad networks (`exoclick`, `juicyads`, `trafficjunky`, `popads`, `adsterra`, etc.) system-wide.
- **🔒 Anti-Tamper & Accountability Partner Lock**
  - **Partner Passcode Lock**: Protects settings, filters, and service disarms with a partner PIN or offline unlock token.
  - **Incognito Guard & Smart Tab Redirect**: Closes or redirects private/incognito tabs automatically.
  - **Settings Self-Defense & Optional Device Owner (`dpm`) Lockdown**: Prevents force-stopping or uninstalling the app without partner authorization.
- **🔋 Battery-Conscious 4-Stage Inverted Funnel**
  - Uses app-scoped filtering, adaptive static-screen backoff, 64-bit `dHash` frame-diff gating, and skin/chroma pre-filtering so the neural network only runs when visual content changes (<1–2% battery/day).

---

## 🧪 How to Beta Test & Give Feedback

We welcome all feedback—from casual bug reports and UX friction points to new feature requests!

### Things to Try:
1. **Scripture Gate**: Gate an app you frequently check impulsively (like Reddit or YouTube) and test completing a reading pass.
2. **Social Feed Shield**: Scroll Instagram Explore or Reels and see if suggestive content triggers the Capybara Zen Guardian overlay.
3. **False-Positive Calibration**: If harmless content is ever blocked, tap **"Report False Positive"** on the block screen overlay. The on-device k-NN vector memory will unlearn it so it won't be blocked again.
4. **6-Point Self-Test**: Tap **Run 6-Point Self-Test** on the dashboard to verify that all on-device subsystems are active.

### How to Send Feedback:
- **GitHub Issues:** [Open an Issue](https://github.com/tooooshi/Antidegen/issues) with a quick description and your device model / Android version.
- **Voice Memos & Casual Notes:** Informal messages or voice-to-text dictations are totally welcome! Our issue triage pipeline automatically normalizes speech-to-text reports.

---

## 🌐 Manifest V3 Browser Extension

CapyGuard also includes a shared Manifest V3 browser extension for desktop and Android browsers (Chrome, Brave, Edge, Firefox, Kiwi):

```bash
npm install
npm run build:extension
npm test
npm run test:e2e
```

To load it:
1. Open `chrome://extensions` (or `about:debugging#/runtime/this-firefox` in Firefox).
2. Enable **Developer mode**.
3. Click **Load unpacked** and select `extension/dist/`.

---

## 📂 Project Architecture

```
Antidegen/
├── android/                         # Android Multi-Module Application (Kotlin / Jetpack Compose)
│   ├── app/                         # App UI, Zen Dashboard, Scripture Gate, Self-Tests
│   ├── core-common/                 # Shared Encrypted SharedPreferences (EncryptedPrefsStore)
│   ├── core-interceptor/            # Accessibility Service, Screen Inspector, Local DNS VPN
│   ├── core-ml/                     # TFLite NSFW CNN & 512-dim Embedding Extractor
│   ├── core-learning/               # Room Database & k-NN Cosine Similarity Engine
│   ├── core-decision/               # Multi-Signal Fusion (URL, Text, Alt-Text, Vision, k-NN)
│   └── core-policy/                 # Partner Passcode, Anti-Tamper & Device Owner Policies
├── docs/
│   ├── INSTALLATION.md              # Complete Step-by-Step Beta Tester Manual
│   └── DISTRIBUTION.md              # Evaluation of Obtainium, IzzyOnDroid, F-Droid & Play
├── extension/                       # Manifest V3 Browser Extension (Chromium & Firefox)
│   └── src/core/                    # Shared TypeScript Decision & Vector Math Core
├── e2e/                             # Playwright Browser Extension E2E Suite
└── scripts/                         # Build, Lint, Guardrail & Version Sync Verifiers
```

---

## 🛠️ Developer Build & Verification

```bash
# Verify TypeScript, Biome linting, architectural guardrails & version sync
npm run lint

# Run unit tests across shared decision rules and vector math
npm test

# Run Playwright browser extension end-to-end tests
npm run test:e2e

# Build the Android debug APK (from android/ directory)
cd android && ./gradlew assembleDebug
```

---

## 🔒 Privacy Guarantee

CapyGuard operates **100% offline and on-device**:
- **Zero cloud servers, zero analytics, zero trackers**: Screen captures are downscaled in volatile memory (`224x224` `HardwareBuffer`), evaluated in milliseconds, and immediately recycled.
- **Zero browsing logs**: Text and URL checks happen strictly in volatile memory.
- **Password & sensitive app protection**: Android Accessibility prevents reading secure password inputs, and CapyGuard ignores banking apps and system settings.

---

## 📄 License

Distributed under the [MIT License](./LICENSE).
