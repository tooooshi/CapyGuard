# 🦫 CapyGuard Beta Tester Guide & Installation Manual

Welcome to the **CapyGuard** beta! Thank you for taking the time to test CapyGuard and help make the internet a cleaner, more intentional place.

CapyGuard is a **100% on-device, privacy-first content blocker and accountability companion** for Android. Unlike other blockers, **zero pixels, URLs, or browsing data ever leave your phone**—everything is evaluated locally using on-device machine learning and local DNS sinkholing.

---

## 📋 Quick Checklist Before You Begin

- **Android Version:** Android 12 or newer (Android 12, 13, 14, 15+ supported).
- **Time Required:** ~2–3 minutes.
- **Root or PC Required?** No. Sideloads directly on your phone.

---

## 📦 Step 1: Install the App

Choose whichever method is easiest for you:

### Option A: Automatic Updates via Obtainium (Recommended)
If you want new beta updates to automatically download and notify you:
1. Install [Obtainium](https://github.com/ImranR98/Obtainium/releases) (a trusted open-source app updater).
2. Tap this deep link on your Android device:  
   👉 **[`obtainium://add/https://github.com/tooooshi/Antidegen`](obtainium://add/https://github.com/tooooshi/Antidegen)**  
   *(Or open Obtainium → **Add App** → paste `https://github.com/tooooshi/Antidegen` → tap **Add**).*
3. Tap **Install** when the latest `CapyGuard-vX.Y.Z.apk` finishes downloading.

### Option B: Direct APK Download (Quickest)
1. Download the latest APK from the **[Releases Page](https://github.com/tooooshi/Antidegen/releases/latest)**:  
   Look for `CapyGuard-vX.Y.Z.apk` under **Assets**.
2. When your browser shows **"File might be harmful"**, tap **Download anyway**.  
   *(Android displays this warning for any app downloaded outside the Google Play Store).*
3. Open the downloaded file. If prompted with **"For your security, your phone is not allowed to install unknown apps"**:
   - Tap **Settings**.
   - Toggle on **Allow from this source**.
   - Tap **Install**.

---

## ⚙️ Step 2: Essential 3-Minute Setup

When you open CapyGuard for the first time, you will see the **Zen Shield Dashboard**. For CapyGuard to protect your device, three Android permissions need to be enabled:

```
┌─────────────────────────────────────────────────────────────┐
│                   The Big 3 Permissions                     │
├─────────────────────────────────────────────────────────────┤
│ 1. 🛡️ CapyGuard Zen Shield   (Accessibility Service)        │
│ 2. ⚡ Unrestricted Battery   (Prevents background kills)   │
│ 3. 🌐 Local DNS Sinkhole VPN (System-wide domain blocker)   │
└─────────────────────────────────────────────────────────────┘
```

### 1. Enable CapyGuard Zen Shield (Accessibility)
This allows CapyGuard to inspect browser URLs, media alt-text, and distraction apps to block adult content in real time.

1. In CapyGuard, tap **Enable Accessibility Service** (or go to `Settings > Accessibility`).
2. Scroll to **Downloaded apps** (or **Installed apps / services**).
3. Tap **CapyGuard Zen Shield** and toggle it **ON**.
4. Confirm the system dialog.

> [!IMPORTANT]
> **Android 13 / 14 / 15 "Restricted setting" Fix:**  
> If Android greys out the toggle with a warning saying *"Restricted setting: For your security, this setting is currently unavailable"*:
> 1. Go to your phone's **Settings > Apps > All Apps > CapyGuard**.
> 2. Tap the **three vertical dots (⋮)** in the top right corner.
> 3. Tap **"Allow restricted settings"**.
> 4. Verify with your fingerprint or device PIN.
> 5. Return to `Settings > Accessibility > CapyGuard Zen Shield` and toggle it **ON**.

---

### 2. Grant Unrestricted Battery
Android power managers (especially on Samsung, Xiaomi, Pixel, and OnePlus) aggressively kill background protection services unless exempted.

1. In CapyGuard, tap the **Battery Optimization** card (or go to `Settings > Apps > CapyGuard > Battery`).
2. Select **Unrestricted** (or **No restrictions** / **Don't optimize**).

---

### 3. Turn On Local DNS Sinkhole VPN
This blocks adult domain names and malicious ad networks at the networking layer before pages even start loading, routing through Cloudflare Family (`1.1.1.3`).

1. In the CapyGuard dashboard, toggle on **Local DNS Shield**.
2. When Android displays the **"Connection request"** prompt (*"CapyGuard wants to set up a VPN connection"*), tap **OK**.
3. *(Optional)* In your phone's `Settings > Network & internet > VPN > CapyGuard (gear icon)`, you can enable **Always-on VPN** for seamless protection across Wi-Fi and cellular.

---

### 4. Set an Accountability Partner PIN (Recommended)
Want to ensure you don't impulsively toggle off protection when temptation strikes?

1. Scroll down to the **Accountability Partner** card in the dashboard.
2. Tap **Setup Partner Passcode**.
3. Hand your phone to a trusted friend, spouse, or mentor and have them enter a 4-digit PIN.
4. Settings, filters, and service disarms are now locked behind this passcode.

---

## 🧪 Step 3: What to Test (Beta Checklist)

Once set up, here are the main features to test:

### 1. 📖 Scripture App & Website Gate (New in v0.19!)
Replace compulsive doomscrolling with wisdom and intentionality.
- In CapyGuard, open the **Scripture Gate** card.
- Select apps (e.g., YouTube, Reddit, Instagram, Twitter/X) or enter distracting websites (e.g., `reddit.com`, `x.com`).
- Choose a passage timer (e.g., 30 seconds or 1 minute).
- Now, open that app or website in your browser!
- **Expected result:** CapyGuard intercepts the screen with an offline Bible passage challenge. Read the passage, answer the 1-tap reflection question, and receive a time-boxed unlock pass (e.g., 15 minutes) before the app opens.

### 2. 👙 Social Feed Bikini Shield & AI Alt-Text Inspection
- Enable **Social Feed Bikini Shield** in CapyGuard.
- Open Instagram Explore or TikTok.
- **Expected result:** Suggestive thirst traps and revealing imagery are detected via on-device perceptual CNN and Meta AI alt-text captions, triggering the Capybara Zen Guardian overlay.

### 3. 🛡️ 6-Point Self-Test
- Scroll to the bottom of the CapyGuard dashboard and tap **Run 6-Point Self-Test**.
- **Expected result:** All 6 checks (Accessibility, DNS VPN, Battery, TFLite CNN model, k-NN Vector Memory, and Filter Rules) should show green checkmarks.

### 4. 🦫 False-Positive Calibration (AI Training)
- If CapyGuard ever blocks something safe (a medical diagram, artistic photo, or harmless website):
- In the block screen overlay, tap **Report False Positive**.
- **Expected result:** CapyGuard unlearns the image vector perceptual embedding on-device and will not block similar content in the future.

---

## ❓ Frequently Asked Questions (FAQ)

### Does CapyGuard spy on my screen or steal passwords?
**Absolutely not.** CapyGuard has zero analytics, zero trackers, and zero cloud backend servers. It runs 100% locally on your device. Android Accessibility security rules prevent reading secure password inputs, and CapyGuard explicitly ignores sensitive system dialogs, banking apps, and password managers.

### Does it drain battery?
CapyGuard is designed with an inverted 4-stage funnel:
1. App-scoped filtering (only inspects browsers and social media).
2. Static screen backoff (never scans if you aren't touching the screen).
3. 64-bit frame-diff hash (`dHash`).
4. Coarse skin/chroma gating.
The AI neural network only runs when new imagery actually appears, consuming less than **1–2% battery per day**.

### Can I use my own VPN (like ProtonVPN, Mullvad, or WireGuard) at the same time?
Android only permits one active VPN slot at a time. If you use a third-party VPN, you can keep CapyGuard's **Accessibility Zen Shield** active for visual and URL blocking while letting your other VPN handle network traffic.

### How do I update when a new version is released?
- If you installed via **Obtainium**, Obtainium will notify you when an update is available; tap **Update**.
- If sideloading manually, simply download the new `CapyGuard-vX.Y.Z.apk` and tap install. It will upgrade seamlessly in place without losing your settings or streak.

---

## 🐞 How to Report Bugs & Give Feedback

Found a bug, glitch, or false positive? Have an idea for a feature?

- **GitHub Issues:** [Open an Issue on GitHub](https://github.com/tooooshi/Antidegen/issues)
- **Informal Feedback:** Voice memos, dictations, or quick text messages are completely fine! Even a quick screenshot of what happened helps immensely.
- **Key details that help:**
  1. Your phone model (e.g., Google Pixel 8, Samsung Galaxy S23).
  2. Android version (e.g., Android 14).
  3. Which app or website you were using when the issue occurred.
  4. What you saw (e.g., "overlay popped up twice", "battery stopped in background").

Thank you for being a CapyGuard beta tester! 🦫✨
