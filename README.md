# CapyGuard 🦫🛡️

[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](./LICENSE)
[![GitHub Release](https://img.shields.io/github/v/release/tooooshi/CapyGuard?include_prereleases&label=Latest%20Release)](https://github.com/tooooshi/CapyGuard/releases/latest)
[![Android Min SDK](https://img.shields.io/badge/Android-12%2B%20(API%2031%2B)-green.svg)](android/)
[![100% On-Device](https://img.shields.io/badge/Privacy-100%25%20On--Device-success.svg)](./PRIVACY.md)
[![Zero Trackers](https://img.shields.io/badge/Trackers-0-brightgreen.svg)](./PRIVACY.md)

**CapyGuard** is a 100% on-device, open-source, privacy-first Android content blocker and accountability companion—paired with a Manifest V3 browser extension. It blocks adult content, suggestive social media feeds, and adult ad networks in real time, and helps replace compulsive doomscrolling with mindful reflection—**without a single pixel, URL, or keystroke ever leaving your phone**.

> 📖 **New to CapyGuard?** Follow the [Quick Start](#-quick-start) below or read the step-by-step [Installation Manual](./docs/INSTALLATION.md).

---

## 📸 CapyGuard in Action

<table>
  <tr>
    <td align="center">
      <img src="./docs/screenshots/zen-cover.png" alt="CapyGuard Zen Cover shielding suggestive feed content" width="260" /><br />
      <strong>Zen Cover Shield</strong><br />
      <sub>Instantly shields suggestive feeds in real time</sub>
    </td>
    <td align="center">
      <img src="./docs/screenshots/scripture-gate.png" alt="CapyGuard Scripture App Gate" width="260" /><br />
      <strong>Scripture App & Website Gate</strong><br />
      <sub>Mindful offline reading pause before unlocking distracting apps</sub>
    </td>
  </tr>
</table>

---

## 🚀 Quick Start

Installing and configuring CapyGuard on Android 12+ takes **2–3 minutes**. No root, computer, or USB cable is required.

### 1. Download & Install

| Method | Instructions | Best For |
| :--- | :--- | :--- |
| **Obtainium** *(Recommended)* | Tap the one-tap link: **[`obtainium://add/https://github.com/tooooshi/CapyGuard`](obtainium://add/https://github.com/tooooshi/CapyGuard)**<br>*(or add `https://github.com/tooooshi/CapyGuard` inside [Obtainium](https://github.com/ImranR98/Obtainium))* | **Automatic updates** whenever new releases are published. |
| **Direct APK** | Download `CapyGuard-vX.Y.Z.apk` from **[GitHub Releases](https://github.com/tooooshi/CapyGuard/releases/latest)**.<br>Tap **Download anyway** → tap the downloaded file → tap **Install**. | Quickest 1-minute manual install. |

> **Upgrading from an older beta (`com.sentinel.edge`)?**  
> CapyGuard now uses the dedicated package ID `com.capyguard.app`. If you installed an earlier beta, export your rules via **Partner Tab → Backup Rules**, uninstall the old app, install the new `CapyGuard` APK, and re-import your rules.

### 2. The "Big 3" Permissions Checklist

When you launch CapyGuard, activate these permissions on the **Zen Shield Dashboard**:

1. **🛡️ CapyGuard Zen Shield (`Settings > Accessibility > Downloaded apps > CapyGuard Zen Shield`)**:
   - Inspects URLs, social media captions, and distraction apps locally in real time.
   - *Android 13/14/15 Note:* If Android greys out the switch saying *"Restricted setting"*, go to `Settings > Apps > CapyGuard > 3 dots (⋮) > Allow restricted settings`, enter your phone PIN, and turn it ON.
2. **⚡ Unrestricted Battery (`Settings > Apps > CapyGuard > Battery > Unrestricted`)**:
   - Prevents Android's battery manager from killing the shield in the background.
3. **🌐 Local DNS Sinkhole VPN (Tap "Start DNS Shield" in the app)**:
   - Accept Android's system VPN prompt to block adult domains and ad networks at the network layer via Cloudflare for Families (`1.1.1.3`).
4. **🤝 Set an Accountability Partner PIN (Optional / Recommended)**:
   - Have a trusted friend, spouse, or mentor set a PIN so you cannot impulsively turn off protection.

👉 **Need manufacturer-specific battery/setup instructions?** See the full [**Installation Manual (`docs/INSTALLATION.md`)**](./docs/INSTALLATION.md).

---

## ✨ Features

- **🧠 100% On-Device AI & Vision**
  - Runs a quantized **MobileNetV2 NSFW TFLite** model (`android/app/src/main/assets/mobilenet_v3_nsfw_quant.tflite`) paired with a **512-dim perceptual k-NN vector memory** (`Room` database) strictly on your device.
  - **Context-Aware Semantic Inspection**: Evaluates URL bars, media alt-text (Instagram / Facebook AI accessibility descriptions), and page text separately to prevent false positives in normal conversations.
- **📖 Scripture App & Website Gate (Distraction Blocker)**
  - Gate distracting apps (e.g., YouTube, Instagram, Reddit) or websites (`x.com`, `reddit.com`) behind an offline Bible reading timer and reflection challenge.
  - Grants time-boxed unlock passes (5–60 min) so you can get what you need without getting sucked into doomscrolling.
- **👙 Social Feed Bikini Shield & AI Alt-Text Filter**
  - Intercepts suggestive feeds, thirst traps, and revealing imagery on Instagram Explore, Reels, and TikTok before you get distracted.
- **🌐 Local DNS Sinkhole VPN**
  - Split-tunnel local DNS VPN routing only DNS queries through Cloudflare for Families (`1.1.1.3`) while blocking adult domains and shady ad networks (`exoclick`, `juicyads`, `trafficjunky`, `popads`, `adsterra`, etc.) system-wide.
- **🔒 Anti-Tamper & Accountability Partner Lock**
  - **Partner Passcode Lock**: Protects settings, filters, and service disarms with a salted PBKDF2-HMAC-SHA256 partner PIN or offline unlock token.
  - **Incognito Guard & Smart Tab Redirect**: Automatically closes or redirects private/incognito tabs.
  - **Settings Self-Defense & Optional Device Owner (`dpm`) Lockdown**: Prevents impulsive force-stopping or uninstalling without partner authorization.
- **🔋 Battery-Conscious 4-Stage Inverted Funnel**
  - Uses app-scoped filtering, adaptive static-screen backoff, 64-bit `dHash` frame-diff gating, and skin/chroma pre-filtering so the neural network only runs when visual content changes (<1–2% battery/day).

---

## 🌐 Manifest V3 Browser Extension

CapyGuard also includes a shared Manifest V3 browser extension for desktop and Android browsers (Chrome, Brave, Edge, Firefox, Kiwi):

```bash
npm install
npm run build:extension
npm test
npm run test:e2e
```

To load it locally:
1. Open `chrome://extensions` (or `about:debugging#/runtime/this-firefox` in Firefox).
2. Enable **Developer mode**.
3. Click **Load unpacked** and select `extension/dist/`.

---

## 💬 Feedback & Issue Reporting

We welcome bug reports, false-positive calibrations, and feature requests:
- **In-App Calibration:** If harmless content is ever blocked, tap **"Report False Positive"** on the block overlay to unlearn it locally in k-NN vector memory.
- **GitHub Issues:** [Open an Issue](https://github.com/tooooshi/CapyGuard/issues) with your device model, Android version, and what happened.
- **Security Vulnerabilities:** See [`SECURITY.md`](./SECURITY.md) for responsible disclosure instructions.

---

## 📂 Project Architecture

```
CapyGuard/
├── android/                         # Android Multi-Module Application (Kotlin / Jetpack Compose)
│   ├── app/                         # App UI, Zen Dashboard, Scripture Gate, Self-Tests
│   ├── core-common/                 # Shared Encrypted SharedPreferences (EncryptedPrefsStore)
│   ├── core-interceptor/            # Accessibility Service, Screen Inspector, Local DNS VPN
│   ├── core-ml/                     # TFLite NSFW CNN & 512-dim Embedding Extractor
│   ├── core-learning/               # Room Database & k-NN Cosine Similarity Engine
│   ├── core-decision/               # Multi-Signal Fusion (URL, Text, Alt-Text, Vision, k-NN)
│   └── core-policy/                 # Partner Passcode, Anti-Tamper & Device Owner Policies
├── docs/
│   ├── INSTALLATION.md              # Step-by-Step Installation & Setup Manual
│   └── DISTRIBUTION.md              # Obtainium, IzzyOnDroid, F-Droid & Play Distribution Guide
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

## 🔒 Privacy & Security

CapyGuard operates **100% offline and on-device** with zero trackers, zero analytics, and zero cloud inference:
- Read the full [**Privacy Policy (`PRIVACY.md`)**](./PRIVACY.md) for a permission-by-permission breakdown.
- Read the [**Security Policy (`SECURITY.md`)**](./SECURITY.md) for vulnerability reporting and hardening details.

---

## 📄 License

Distributed under the [MIT License](./LICENSE).
