import React, { useState } from 'react';
import {
  Smartphone,
  Terminal,
  FolderArchive,
  CheckCircle2,
  AlertTriangle,
  Copy,
  Check,
  ShieldCheck,
  Zap,
  ArrowRight,
  ExternalLink,
  HelpCircle,
  Cpu
} from 'lucide-react';
import JSZip from 'jszip';
import { ANDROID_SOURCE_FILES } from '../data/sourceCodeFiles';

export const PhoneTestingGuide: React.FC = () => {
  const [copiedStep, setCopiedStep] = useState<string | null>(null);
  const [isZipping, setIsZipping] = useState(false);
  const [zipSuccess, setZipSuccess] = useState(false);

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
      zip.file('android/README.md', `# SentinelEdge Android Project
Production-grade, anti-tamper on-device adult content blocker for Android 12+ (API 31+).

## Quick Build & Run
1. Open this directory in Android Studio (Iguana, Koala, Ladybug, or newer).
2. Build Debug APK: Build > Build Bundle(s) / APK(s) > Build APK(s) or run:
   ./gradlew assembleDebug
3. Install onto phone:
   adb install -r -g app/build/outputs/apk/debug/app-debug.apk
4. Provision Device Owner via ADB:
   adb shell dpm set-device-owner com.sentinel.edge/.policy.SentinelDeviceAdminReceiver
5. Enable Accessibility Service in phone Settings > Accessibility > SentinelEdge.
`);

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
      {/* Header Banner */}
      <div className="p-5 bg-gradient-to-r from-blue-950/40 via-slate-900 to-slate-900 border border-slate-800 rounded-xl flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <Smartphone className="w-5 h-5 text-sky-400" />
            <h2 className="text-base font-semibold text-white">How to Test SentinelEdge on Your Physical Phone</h2>
          </div>
          <p className="text-xs text-slate-400 leading-relaxed max-w-2xl">
            SentinelEdge uses native Android 12+ OS privileges (<code className="text-slate-300 font-mono">DeviceOwner</code>, <code className="text-slate-300 font-mono">AccessibilityService</code>, and on-device TFLite). Here is the exact walkthrough to build, install, and provision it on your phone.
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

      {/* Step by Step Testing Workflow */}
      <div className="space-y-4">
        
        {/* Step 1: Requirements */}
        <div className="p-4 bg-slate-900/70 border border-slate-800 rounded-xl space-y-3">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <span className="w-6 h-6 rounded-full bg-slate-800 text-sky-400 text-xs font-bold flex items-center justify-center">1</span>
              <h3 className="text-sm font-semibold text-white">Prerequisites &amp; Phone Preparation</h3>
            </div>
            <span className="text-[11px] font-mono text-slate-500">Android 12+ (API 31–34)</span>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs">
            <div className="p-3 bg-slate-950/80 border border-slate-800 rounded-lg">
              <span className="text-slate-200 font-medium block mb-1">A. Enable USB Debugging</span>
              <p className="text-slate-400 text-[11px]">
                Go to phone <strong>Settings &gt; About Phone</strong>, tap <strong>Build Number</strong> 7 times. Then go to <strong>System &gt; Developer Options</strong> and enable <strong>USB Debugging</strong>.
              </p>
            </div>

            <div className="p-3 bg-slate-950/80 border border-slate-800 rounded-lg">
              <span className="text-slate-200 font-medium block mb-1">B. Connect to Computer</span>
              <p className="text-slate-400 text-[11px]">
                Plug phone via USB. On your phone screen, accept the prompt: <em>&quot;Allow USB debugging from this computer?&quot;</em>
              </p>
            </div>

            <div className="p-3 bg-slate-950/80 border border-slate-800 rounded-lg">
              <span className="text-slate-200 font-medium block mb-1">C. Verify ADB Connection</span>
              <p className="text-slate-400 text-[11px]">
                Open your computer terminal and verify your device appears:
              </p>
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

        {/* Step 2: Build & Install */}
        <div className="p-4 bg-slate-900/70 border border-slate-800 rounded-xl space-y-3">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <span className="w-6 h-6 rounded-full bg-slate-800 text-sky-400 text-xs font-bold flex items-center justify-center">2</span>
              <h3 className="text-sm font-semibold text-white">Build &amp; Install the APK</h3>
            </div>
            <span className="text-[11px] font-mono text-slate-500">Android Studio or CLI</span>
          </div>

          <p className="text-xs text-slate-400 leading-relaxed">
            Extract the downloaded <code className="text-slate-300 font-mono">SentinelEdge-Android-CleanArchitecture.zip</code>. You can build either via Android Studio or the command line:
          </p>

          <div className="space-y-2">
            <div className="p-3 bg-slate-950 rounded-lg font-mono text-xs text-slate-300 space-y-2">
              <div className="text-[11px] text-slate-500 font-sans">Option A: Command Line (from the project directory)</div>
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
              <div className="text-[11px] text-slate-500 font-sans">Option B: Android Studio GUI</div>
              <p className="text-[11px] text-slate-400 font-sans">
                Open the folder in Android Studio, select your physical phone from the device dropdown at the top, and click the green <strong>Run (▶)</strong> button.
              </p>
            </div>
          </div>
        </div>

        {/* Step 3: Critical Device Owner Provisioning */}
        <div className="p-4 bg-slate-900/70 border border-slate-800 rounded-xl space-y-3">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <span className="w-6 h-6 rounded-full bg-slate-800 text-sky-400 text-xs font-bold flex items-center justify-center">3</span>
              <h3 className="text-sm font-semibold text-white">Provision Device Owner via ADB (Anti-Tamper Lockdown)</h3>
            </div>
            <span className="text-[11px] font-mono text-amber-400">OS Requirement</span>
          </div>

          <div className="p-3 bg-amber-950/30 border border-amber-800/40 rounded-lg text-xs text-amber-200/90 space-y-1.5">
            <div className="flex items-center gap-1.5 font-semibold text-amber-300">
              <AlertTriangle className="w-4 h-4" />
              <span>Important Android OS Restriction:</span>
            </div>
            <p className="leading-relaxed text-[11px]">
              Android&apos;s security framework only permits setting a <strong>Device Owner</strong> if there are <strong>no user accounts</strong> registered on the device at provisioning time.
            </p>
            <ul className="list-disc list-inside text-[11px] space-y-0.5 text-amber-200/80">
              <li>Go to phone <strong>Settings &gt; Passwords &amp; Accounts</strong> (or Accounts).</li>
              <li>Temporarily remove your Google or other accounts (you can re-add them right after Step 3!).</li>
              <li>Or test on a test profile / secondary user if you prefer not to remove accounts from your personal daily profile.</li>
            </ul>
          </div>

          <div className="space-y-1">
            <div className="text-[11px] text-slate-400">Run this command in your computer terminal:</div>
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

        {/* Step 4: Enable Accessibility Service */}
        <div className="p-4 bg-slate-900/70 border border-slate-800 rounded-xl space-y-3">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <span className="w-6 h-6 rounded-full bg-slate-800 text-sky-400 text-xs font-bold flex items-center justify-center">4</span>
              <h3 className="text-sm font-semibold text-white">Enable SentinelEdge Screen Shield Service</h3>
            </div>
            <span className="text-[11px] font-mono text-slate-500">Android Accessibility</span>
          </div>

          <p className="text-xs text-slate-400 leading-relaxed">
            The accessibility service powers the real-time screen inspection, throttled hardware capture, and shield overlay injection:
          </p>

          <div className="p-3 bg-slate-950/80 border border-slate-800 rounded-lg text-xs space-y-1.5 text-slate-300">
            <div className="flex items-center gap-2">
              <span className="w-1.5 h-1.5 rounded-full bg-sky-400"></span>
              <span>Open <strong>Settings &gt; Accessibility</strong> on your phone.</span>
            </div>
            <div className="flex items-center gap-2">
              <span className="w-1.5 h-1.5 rounded-full bg-sky-400"></span>
              <span>Tap <strong>Downloaded apps</strong> or <strong>Installed services</strong>.</span>
            </div>
            <div className="flex items-center gap-2">
              <span className="w-1.5 h-1.5 rounded-full bg-sky-400"></span>
              <span>Find <strong>SentinelEdge Screen Shield</strong> and toggle it <strong>ON</strong>.</span>
            </div>
          </div>
        </div>

        {/* Step 5: How to Verify & Test on Phone */}
        <div className="p-4 bg-slate-900/70 border border-slate-800 rounded-xl space-y-3">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <span className="w-6 h-6 rounded-full bg-slate-800 text-sky-400 text-xs font-bold flex items-center justify-center">5</span>
              <h3 className="text-sm font-semibold text-white">Live Verification Tests on Your Phone</h3>
            </div>
            <span className="text-[11px] font-mono text-emerald-400">Test Scenarios</span>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs">
            <div className="p-3 bg-slate-950/80 border border-slate-800 rounded-lg space-y-1">
              <span className="text-white font-medium block">Test 1: Anti-Tamper Lockdown</span>
              <p className="text-slate-400 text-[11px]">
                Go to <strong>Settings &gt; Apps &gt; SentinelEdge</strong>. Notice that <em>Uninstall</em> and <em>Force Stop</em> are greyed out by OS policy.
              </p>
            </div>

            <div className="p-3 bg-slate-950/80 border border-slate-800 rounded-lg space-y-1">
              <span className="text-white font-medium block">Test 2: Fast-Path URL Blocking</span>
              <p className="text-slate-400 text-[11px]">
                Open Chrome and browse an explicit URL or keyword. SentinelEdge instantly intercepts in &lt; 1ms, invokes Home action, and injects the shield overlay.
              </p>
            </div>

            <div className="p-3 bg-slate-950/80 border border-slate-800 rounded-lg space-y-1">
              <span className="text-white font-medium block">Test 3: Feedback Loop</span>
              <p className="text-slate-400 text-[11px]">
                Open SentinelEdge. Tap <strong>Review Blocked Content</strong>. Tap <em>Not NSFW</em> to unlearn false positives or <em>Definitely NSFW</em> to reinforce local memory.
              </p>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
