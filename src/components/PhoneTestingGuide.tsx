import type React from 'react';
import { useState } from 'react';
import {
  Smartphone,
  FolderArchive,
  CheckCircle2,
  AlertTriangle,
  Copy,
  Check,
  Download,
  ExternalLink,
  ChevronDown,
  ChevronRight,
  ShieldCheck,
  BatteryCharging,
  Wifi,
  Lock,
  Terminal,
} from 'lucide-react';
import JSZip from 'jszip';
import { ANDROID_SOURCE_FILES } from '../data/sourceCodeFiles';

const REPO_URL = 'https://github.com/tooooshi/Antidegen';
const OBTAINIUM_DEEPLINK = `obtainium://add/${REPO_URL}`;
const RELEASES_LATEST_URL = `${REPO_URL}/releases/latest`;

export const PhoneTestingGuide: React.FC = () => {
  const [copiedStep, setCopiedStep] = useState<string | null>(null);
  const [isZipping, setIsZipping] = useState(false);
  const [zipSuccess, setZipSuccess] = useState(false);
  const [isDeveloperOpen, setIsDeveloperOpen] = useState(false);

  const handleCopy = (text: string, id: string) => {
    navigator.clipboard.writeText(text);
    setCopiedStep(id);
    setTimeout(() => setCopiedStep(null), 2000);
  };

  const handleDownloadZip = async () => {
    setIsZipping(true);
    try {
      const zip = new JSZip();
      for (const file of ANDROID_SOURCE_FILES) {
        zip.file(file.path, file.code);
      }
      zip.file(
        'android/README.md',
        `# CapyGuard (SentinelEdge) Android Project
Production-grade, anti-tamper on-device adult content blocker for Android 12+ (API 31+).

## Quick Build & Run
1. Open this directory in Android Studio (Iguana, Koala, Ladybug, or newer).
2. Build Debug APK: Build > Build Bundle(s) / APK(s) > Build APK(s) or run:
   ./gradlew assembleDebug
3. Install onto phone:
   adb install -r -g app/build/outputs/apk/debug/app-debug.apk
4. Provision Device Owner via ADB:
   adb shell dpm set-device-owner com.sentinel.edge/.policy.SentinelDeviceAdminReceiver
5. Enable Accessibility Service in phone Settings > Accessibility > CapyGuard Zen Shield.
`,
      );

      const content = await zip.generateAsync({ type: 'blob' });
      const url = URL.createObjectURL(content);
      const link = document.createElement('a');
      link.href = url;
      link.download = 'SentinelEdge-Android-CleanArchitecture.zip';
      link.click();
      URL.revokeObjectURL(url);
      setZipSuccess(true);
      setTimeout(() => setZipSuccess(false), 4000);
    } catch (e) {
      console.error(e);
    } finally {
      setIsZipping(false);
    }
  };

  return (
    <div className="space-y-6 max-w-5xl mx-auto">
      {/* Primary Consumer Card: Install on Android (Obtainium / Direct APK) */}
      <div className="p-6 bg-gradient-to-br from-amber-950/40 via-stone-900 to-slate-900 border border-amber-700/40 rounded-xl space-y-5">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="space-y-1.5">
            <div className="flex items-center gap-2">
              <Smartphone className="w-5 h-5 text-amber-400" />
              <h2 className="text-lg font-semibold text-white">
                Install on Android (Obtainium / Direct APK)
              </h2>
            </div>
            <p className="text-xs text-stone-300 leading-relaxed max-w-2xl">
              CapyGuard runs 100% on-device on <strong>Android 12+ (API 31+)</strong> with zero cloud telemetry. No PC, USB cable, or ADB required.
            </p>
          </div>
          <span className="px-2.5 py-1 rounded-full bg-emerald-950/80 border border-emerald-700/50 text-emerald-300 text-[11px] font-mono shrink-0 self-start sm:self-center">
            No PC Required
          </span>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {/* Method 1: Obtainium */}
          <div className="p-4 bg-stone-950/80 border border-amber-600/40 rounded-xl space-y-3 flex flex-col justify-between">
            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold text-amber-300 uppercase tracking-wider">
                  Method 1 (Recommended)
                </span>
                <span className="text-[10px] px-2 py-0.5 rounded bg-amber-500/20 text-amber-200 font-mono">
                  Auto-Updates
                </span>
              </div>
              <h3 className="text-sm font-semibold text-white">
                Automatic Updates via Obtainium
              </h3>
              <p className="text-xs text-stone-400 leading-relaxed">
                Track GitHub Releases directly on your phone with{' '}
                <a
                  href="https://obtainium.imranr.dev/"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-amber-300 underline hover:text-amber-200"
                >
                  Obtainium
                </a>
                . Tap below on Android to add CapyGuard in one tap, or copy the repository URL.
              </p>
            </div>

            <div className="space-y-2 pt-1">
              <a
                href={OBTAINIUM_DEEPLINK}
                data-testid="obtainium-deeplink"
                className="w-full px-4 py-2.5 bg-amber-600 hover:bg-amber-500 active:bg-amber-700 text-white rounded-lg text-xs font-semibold flex items-center justify-center gap-2 shadow-lg shadow-amber-950/40 transition-colors"
              >
                <Download className="w-4 h-4" />
                <span>One-Tap Add to Obtainium</span>
              </a>

              <div className="flex items-center justify-between bg-stone-900 px-3 py-2 rounded-lg border border-stone-800 text-[11px] font-mono text-stone-300">
                <span className="truncate">{REPO_URL}</span>
                <button
                  type="button"
                  onClick={() => handleCopy(REPO_URL, 'obtainium_repo')}
                  className="text-stone-400 hover:text-white shrink-0 ml-2 flex items-center gap-1"
                  title="Copy repository URL"
                >
                  {copiedStep === 'obtainium_repo' ? (
                    <Check className="w-3.5 h-3.5 text-emerald-400" />
                  ) : (
                    <Copy className="w-3.5 h-3.5" />
                  )}
                </button>
              </div>
            </div>
          </div>

          {/* Method 2: Direct APK */}
          <div className="p-4 bg-stone-950/80 border border-stone-800 rounded-xl space-y-3 flex flex-col justify-between">
            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold text-sky-300 uppercase tracking-wider">
                  Method 2 (Direct)
                </span>
                <span className="text-[10px] px-2 py-0.5 rounded bg-slate-800 text-slate-300 font-mono">
                  Manual Install
                </span>
              </div>
              <h3 className="text-sm font-semibold text-white">
                Direct APK Download (GitHub Releases)
              </h3>
              <p className="text-xs text-stone-400 leading-relaxed">
                Prefer a standalone <code className="text-stone-300 font-mono">.apk</code> file? Download the latest <code className="text-stone-300 font-mono">CapyGuard-vX.Y.Z.apk</code> from GitHub Releases and allow <em>&quot;Install unknown apps&quot;</em> when prompted by Android.
              </p>
            </div>

            <div className="pt-1">
              <a
                href={RELEASES_LATEST_URL}
                target="_blank"
                rel="noopener noreferrer"
                data-testid="direct-apk-link"
                className="w-full px-4 py-2.5 bg-slate-800 hover:bg-slate-700 text-white rounded-lg text-xs font-semibold flex items-center justify-center gap-2 border border-slate-700 transition-colors"
              >
                <ExternalLink className="w-4 h-4 text-sky-400" />
                <span>Download Latest CapyGuard APK</span>
              </a>
            </div>
          </div>
        </div>
      </div>

      {/* 4-Step Consumer Permission & Setup Checklist */}
      <div className="p-5 bg-slate-900/70 border border-slate-800 rounded-xl space-y-4">
        <div className="flex items-center justify-between">
          <h3 className="text-sm font-semibold text-white">
            4-Step In-App Setup Checklist
          </h3>
          <span className="text-[11px] font-mono text-emerald-400">~2 Minutes</span>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs">
          <div className="p-3.5 bg-slate-950/80 border border-slate-800 rounded-lg space-y-1.5">
            <div className="flex items-center gap-2 text-amber-300 font-semibold">
              <ShieldCheck className="w-4 h-4 shrink-0" />
              <span>1. Enable Accessibility Shield</span>
            </div>
            <p className="text-slate-400 text-[11px] leading-relaxed">
              Open CapyGuard, tap <strong>Enable CapyGuard Zen Shield in Settings</strong>, and toggle <strong>CapyGuard Zen Shield</strong> ON in <strong>Settings &gt; Accessibility</strong>.
            </p>
          </div>

          <div className="p-3.5 bg-slate-950/80 border border-slate-800 rounded-lg space-y-1.5">
            <div className="flex items-center gap-2 text-emerald-300 font-semibold">
              <BatteryCharging className="w-4 h-4 shrink-0" />
              <span>2. Grant Unrestricted Battery</span>
            </div>
            <p className="text-slate-400 text-[11px] leading-relaxed">
              Tap <strong>Tap to Keep Shield Alive</strong> so Android does not sleep the background shield or ML inspector.
            </p>
          </div>

          <div className="p-3.5 bg-slate-950/80 border border-slate-800 rounded-lg space-y-1.5">
            <div className="flex items-center gap-2 text-sky-300 font-semibold">
              <Wifi className="w-4 h-4 shrink-0" />
              <span>3. Enable Local DNS Sinkhole VPN (1.1.1.3)</span>
            </div>
            <p className="text-slate-400 text-[11px] leading-relaxed">
              Toggle on the <strong>Local DNS Sinkhole VPN</strong> and accept Android&apos;s VPN prompt to block adult and ad-network domains at the network layer.
            </p>
          </div>

          <div className="p-3.5 bg-slate-950/80 border border-slate-800 rounded-lg space-y-1.5">
            <div className="flex items-center gap-2 text-amber-200 font-semibold">
              <Lock className="w-4 h-4 shrink-0" />
              <span>4. Set Accountability Partner PIN</span>
            </div>
            <p className="text-slate-400 text-[11px] leading-relaxed">
              Configure a salted <strong>Partner PIN</strong> so protection rules and settings cannot be disabled without your partner&apos;s passcode.
            </p>
          </div>
        </div>
      </div>

      {/* Collapsible Advanced / Developer Setup Section */}
      <div className="border border-slate-800 rounded-xl bg-slate-900/50 overflow-hidden">
        <button
          type="button"
          data-testid="developer-setup-toggle"
          aria-expanded={isDeveloperOpen}
          onClick={() => setIsDeveloperOpen((prev) => !prev)}
          className="w-full px-5 py-3.5 flex items-center justify-between text-left hover:bg-slate-800/40 transition-colors"
        >
          <div className="flex items-center gap-2.5">
            <Terminal className="w-4 h-4 text-slate-400" />
            <span className="text-sm font-semibold text-slate-200">
              Advanced / Developer Setup
            </span>
            <span className="text-[11px] text-slate-500 hidden sm:inline">
              (Build from source, Android Studio .zip export, USB Debugging &amp; ADB Device Owner)
            </span>
          </div>
          {isDeveloperOpen ? (
            <ChevronDown className="w-4 h-4 text-slate-400" />
          ) : (
            <ChevronRight className="w-4 h-4 text-slate-400" />
          )}
        </button>

        {isDeveloperOpen && (
          <div
            data-testid="developer-setup-panel"
            className="p-5 pt-2 border-t border-slate-800 space-y-4"
          >
            {/* Export ZIP Header */}
            <div className="p-4 bg-slate-950/70 border border-slate-800 rounded-xl flex flex-col sm:flex-row sm:items-center justify-between gap-4">
              <div className="space-y-1">
                <h3 className="text-sm font-semibold text-white">
                  Export Full Android Studio Project
                </h3>
                <p className="text-xs text-slate-400">
                  Package the multi-module Kotlin/Gradle source tree for local compilation or ADB Device Owner provisioning.
                </p>
              </div>
              <button
                type="button"
                onClick={handleDownloadZip}
                disabled={isZipping}
                className="px-4 py-2 bg-emerald-600 hover:bg-emerald-500 active:bg-emerald-700 text-white rounded-lg text-xs font-semibold flex items-center gap-2 shadow-lg shadow-emerald-950/40 transition-colors shrink-0"
              >
                {zipSuccess ? (
                  <>
                    <CheckCircle2 className="w-4 h-4 text-white" />
                    <span>Downloaded ZIP!</span>
                  </>
                ) : (
                  <>
                    <FolderArchive className="w-4 h-4" />
                    <span>{isZipping ? 'Packaging...' : 'Download Android Studio Project (.zip)'}</span>
                  </>
                )}
              </button>
            </div>

            {/* Step A: USB Debugging & ADB */}
            <div className="p-4 bg-slate-900/70 border border-slate-800 rounded-xl space-y-3">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <span className="w-6 h-6 rounded-full bg-slate-800 text-sky-400 text-xs font-bold flex items-center justify-center">A</span>
                  <h4 className="text-sm font-semibold text-white">USB Debugging &amp; ADB Connection</h4>
                </div>
                <span className="text-[11px] font-mono text-slate-500">Android 12+ (API 31–34)</span>
              </div>

              <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs">
                <div className="p-3 bg-slate-950/80 border border-slate-800 rounded-lg">
                  <span className="text-slate-200 font-medium block mb-1">1. Enable USB Debugging</span>
                  <p className="text-slate-400 text-[11px]">
                    Go to <strong>Settings &gt; About Phone</strong>, tap <strong>Build Number</strong> 7 times, then enable <strong>USB Debugging</strong> in <strong>System &gt; Developer Options</strong>.
                  </p>
                </div>

                <div className="p-3 bg-slate-950/80 border border-slate-800 rounded-lg">
                  <span className="text-slate-200 font-medium block mb-1">2. Connect to Computer</span>
                  <p className="text-slate-400 text-[11px]">
                    Plug phone via USB and accept: <em>&quot;Allow USB debugging from this computer?&quot;</em>
                  </p>
                </div>

                <div className="p-3 bg-slate-950/80 border border-slate-800 rounded-lg">
                  <span className="text-slate-200 font-medium block mb-1">3. Verify ADB Connection</span>
                  <div className="mt-1.5 p-1.5 bg-slate-900 rounded font-mono text-[10px] text-emerald-400 flex items-center justify-between">
                    <span>adb devices</span>
                    <button
                      type="button"
                      onClick={() => handleCopy('adb devices', 'adb_devices')}
                      className="text-slate-400 hover:text-white"
                    >
                      {copiedStep === 'adb_devices' ? <Check className="w-3 h-3 text-emerald-400" /> : <Copy className="w-3 h-3" />}
                    </button>
                  </div>
                </div>
              </div>
            </div>

            {/* Step B: Build & Install */}
            <div className="p-4 bg-slate-900/70 border border-slate-800 rounded-xl space-y-3">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <span className="w-6 h-6 rounded-full bg-slate-800 text-sky-400 text-xs font-bold flex items-center justify-center">B</span>
                  <h4 className="text-sm font-semibold text-white">Build &amp; Install from Source</h4>
                </div>
                <span className="text-[11px] font-mono text-slate-500">Gradle / Android Studio</span>
              </div>

              <div className="p-3 bg-slate-950 rounded-lg font-mono text-xs text-slate-300 space-y-2">
                <div className="text-[11px] text-slate-500 font-sans">Option 1: Command Line</div>
                <div className="flex items-center justify-between bg-slate-900 p-2 rounded text-emerald-400 text-[11px]">
                  <span>./gradlew assembleDebug &amp;&amp; adb install -r -g app/build/outputs/apk/debug/app-debug.apk</span>
                  <button
                    type="button"
                    onClick={() => handleCopy('./gradlew assembleDebug && adb install -r -g app/build/outputs/apk/debug/app-debug.apk', 'build_cmd')}
                    className="p-1 hover:text-white text-slate-400"
                  >
                    {copiedStep === 'build_cmd' ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
                  </button>
                </div>
                <div className="text-[11px] text-slate-500 font-sans">Option 2: Android Studio GUI</div>
                <p className="text-[11px] text-slate-400 font-sans">
                  Open the extracted folder in Android Studio, select your phone, and click <strong>Run (▶)</strong>.
                </p>
              </div>
            </div>

            {/* Step C: Optional Device Owner Provisioning */}
            <div className="p-4 bg-slate-900/70 border border-slate-800 rounded-xl space-y-3">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <span className="w-6 h-6 rounded-full bg-slate-800 text-sky-400 text-xs font-bold flex items-center justify-center">C</span>
                  <h4 className="text-sm font-semibold text-white">Optional: Provision Device Owner via ADB</h4>
                </div>
                <span className="text-[11px] font-mono text-amber-400">OS Lockdown</span>
              </div>

              <div className="p-3 bg-amber-950/30 border border-amber-800/40 rounded-lg text-xs text-amber-200/90 space-y-1.5">
                <div className="flex items-center gap-1.5 font-semibold text-amber-300">
                  <AlertTriangle className="w-4 h-4" />
                  <span>Important Android OS Restriction:</span>
                </div>
                <p className="leading-relaxed text-[11px]">
                  Android only permits setting a <strong>Device Owner</strong> if there are <strong>no user accounts</strong> registered at provisioning time (temporarily remove accounts in Settings &gt; Passwords &amp; Accounts, then re-add after).
                </p>
              </div>

              <div className="space-y-1">
                <div className="flex items-center justify-between bg-slate-950 p-2.5 rounded-lg border border-slate-800 text-emerald-400 font-mono text-xs">
                  <span className="break-all">adb shell dpm set-device-owner com.sentinel.edge/.policy.SentinelDeviceAdminReceiver</span>
                  <button
                    type="button"
                    onClick={() => handleCopy('adb shell dpm set-device-owner com.sentinel.edge/.policy.SentinelDeviceAdminReceiver', 'dpm_cmd')}
                    className="p-1 hover:text-white text-slate-400 shrink-0 ml-2"
                    title="Copy command"
                  >
                    {copiedStep === 'dpm_cmd' ? <Check className="w-4 h-4 text-emerald-400" /> : <Copy className="w-4 h-4" />}
                  </button>
                </div>
                <div className="text-[10px] text-slate-500 font-mono">
                  Expected output: <em>Success: Device owner set to package com.sentinel.edge...</em>
                </div>
              </div>
            </div>

            {/* Step D: Developer Verification Scenarios */}
            <div className="p-4 bg-slate-900/70 border border-slate-800 rounded-xl space-y-3">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <span className="w-6 h-6 rounded-full bg-slate-800 text-sky-400 text-xs font-bold flex items-center justify-center">D</span>
                  <h4 className="text-sm font-semibold text-white">Developer Verification Scenarios</h4>
                </div>
                <span className="text-[11px] font-mono text-emerald-400">Test Scenarios</span>
              </div>

              <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs">
                <div className="p-3 bg-slate-950/80 border border-slate-800 rounded-lg space-y-1">
                  <span className="text-white font-medium block">Test 1: Anti-Tamper Lockdown</span>
                  <p className="text-slate-400 text-[11px]">
                    In <strong>Settings &gt; Apps &gt; CapyGuard</strong>, verify <em>Uninstall</em> and <em>Force Stop</em> are blocked when Device Owner is active.
                  </p>
                </div>

                <div className="p-3 bg-slate-950/80 border border-slate-800 rounded-lg space-y-1">
                  <span className="text-white font-medium block">Test 2: Fast-Path URL Blocking</span>
                  <p className="text-slate-400 text-[11px]">
                    Browse an explicit URL in Chrome; CapyGuard intercepts in &lt; 1ms, redirects, and shows the Zen Guardian overlay.
                  </p>
                </div>

                <div className="p-3 bg-slate-950/80 border border-slate-800 rounded-lg space-y-1">
                  <span className="text-white font-medium block">Test 3: Feedback Loop</span>
                  <p className="text-slate-400 text-[11px]">
                    Tap <strong>Review Blocked Content</strong> and use <em>Not NSFW</em> or <em>Definitely NSFW</em> to calibrate local k-NN memory.
                  </p>
                </div>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
