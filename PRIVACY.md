# CapyGuard Privacy Policy

**Effective Date:** November 2026  
**Applies To:** CapyGuard Android App (`com.capyguard.app`) and CapyGuard Manifest V3 Browser Extension

---

## Core Guarantee: 100% On-Device, Zero Telemetry

CapyGuard is designed from the ground up so that **your browsing activity, screen contents, search queries, and images never leave your device**.

- **Zero accounts or sign-ups**
- **Zero cloud inference servers**
- **Zero analytics, crash trackers, or advertising SDKs** (no Firebase, Google Mobile Services, Meta SDK, or third-party telemetry)
- **Zero browsing history logs stored or transmitted**

---

## What Happens Locally on Your Device

### 1. Android App (`com.capyguard.app`)
- **Accessibility Screen & Text Inspection (`BIND_ACCESSIBILITY_SERVICE`):**  
  Used strictly in volatile memory (RAM) to evaluate URL bars, media alt-text, page text, and distraction app launches in real time. Android blocks accessibility services from reading password fields, and CapyGuard skips sensitive banking/system apps.
- **On-Device Visual Screening (`takeScreenshot` API 31+):**  
  When visual screening runs, frames are downscaled to `224×224` in memory, evaluated locally by a quantized TensorFlow Lite model, and immediately recycled. No screenshots are saved to disk or uploaded anywhere.
- **On-Device Vector Memory (`Room` Database):**  
  When you submit false-positive or true-positive calibration feedback, CapyGuard stores only a 512-dimensional numerical embedding vector locally in an on-device SQLite (`Room`) database—never the original image.
- **Local Encrypted Preferences:**  
  Custom blocklists, whitelists, streak counters, Scripture Gate schedules, and salted PBKDF2-HMAC-SHA256 hashes of your Accountability Partner PIN are stored locally on your device using Android Encrypted SharedPreferences (`allowBackup="false"`).
- **Scoped App Visibility (`<queries>`):**  
  CapyGuard does **not** request `QUERY_ALL_PACKAGES`. It only queries launcher apps (for the Scripture App Gate picker) and installed web browsers (to redirect blocked tabs safely).
- **Optional Device Admin (`BIND_DEVICE_ADMIN`):**  
  Opt-in anti-tamper protection to prevent impulsive uninstallation when provisioned by the user.

### 2. Why `INTERNET` Permission Is Declared on Android
CapyGuard declares `android.permission.INTERNET` for **only two narrow, user-controlled purposes**:
1. **Local DNS Sinkhole VPN (`SentinelDnsVpnService`):**  
   Routes only DNS queries (`10.111.222.2/32`) through a local split-tunnel interface. Blocked adult/ad domains receive an instant local `NXDOMAIN` response on-device. Allowed DNS queries are forwarded to your configured upstream family-safe DNS resolver (default: Cloudflare for Families `1.1.1.3`). All normal HTTP/HTTPS/media traffic bypasses the VPN completely.
2. **Opt-In Accountability Partner Webhook:**  
   Disabled by default. If you explicitly configure a webhook URL for your accountability partner, CapyGuard sends only minimal, metadata-only tamper/lockout alert events to the endpoint you specify—never screenshots, URLs, or page content.

### 3. Manifest V3 Browser Extension
- Runs all URL, text, semantic, perceptual, and k-NN vector checks strictly inside your browser (`content.js`, `background.js`, and local offscreen canvas).
- Stores custom rules, whitelists, and partner lock hashes in `chrome.storage.local` (or `browser.storage.local`).
- Never contacts any CapyGuard backend server.

---

## Deleting Your Data

Because all data lives strictly on your device:
- **Android:** Clear app data (`Settings > Apps > CapyGuard > Storage > Clear storage`) or uninstall CapyGuard to permanently erase all local rules, streaks, and vector memory.
- **Browser Extension:** Remove the extension from your browser to delete all local extension storage.

---

## Open-Source Verification

CapyGuard is MIT-licensed open-source software. You can inspect every line of code and network call at:  
https://github.com/tooooshi/CapyGuard

If you have privacy questions, please open an issue at https://github.com/tooooshi/CapyGuard/issues.
