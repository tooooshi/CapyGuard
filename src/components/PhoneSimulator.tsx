import React, { useState } from 'react';
import {
  Shield,
  ShieldAlert,
  ShieldCheck,
  Globe,
  Camera,
  Layers,
  Settings as SettingsIcon,
  Wifi,
  Battery,
  RotateCcw,
  AlertOctagon,
  ExternalLink,
  Lock,
  Flame,
  Check,
  RefreshCw,
  Sliders
} from 'lucide-react';
import {
  EvaluationResult,
  LastBlockedContext,
  PolicyState,
  StoredEmbedding
} from '../types/sentinel';
import { PRESET_SCENARIOS, TestScenario } from '../services/simulatorEngine';

interface PhoneSimulatorProps {
  currentScenario: TestScenario;
  onSelectScenario: (scenario: TestScenario) => void;
  evaluationResult: EvaluationResult;
  lastBlocked: LastBlockedContext | null;
  policyState: PolicyState;
  vectorStore: StoredEmbedding[];
  onOpenFeedback: () => void;
  onQuickFalsePositive: () => void;
  onQuickTruePositive: () => void;
  onAttemptTamper: (actionName: string) => void;
  onCustomUrlChange?: (url: string) => void;
}

export const PhoneSimulator: React.FC<PhoneSimulatorProps> = ({
  currentScenario,
  onSelectScenario,
  evaluationResult,
  lastBlocked,
  policyState,
  vectorStore,
  onOpenFeedback,
  onQuickFalsePositive,
  onQuickTruePositive,
  onAttemptTamper,
  onCustomUrlChange
}) => {
  const [activeTab, setActiveTab] = useState<'app' | 'settings'>('app');
  const [isHomeShown, setIsHomeShown] = useState(false);
  const [browserInputUrl, setBrowserInputUrl] = useState(currentScenario.url || '');

  // Keep browserInputUrl synced when preset scenario changes
  React.useEffect(() => {
    setBrowserInputUrl(currentScenario.url || '');
    setIsHomeShown(false);
  }, [currentScenario]);

  const isBlocked = evaluationResult.shouldBlock && !isHomeShown;

  return (
    <div className="flex flex-col items-center">
      {/* Handset Outer Chassis */}
      <div className="relative w-[340px] sm:w-[360px] h-[720px] bg-slate-950 rounded-[44px] p-3 shadow-2xl ring-1 ring-slate-800 shadow-slate-950/80 border-4 border-slate-800 flex flex-col justify-between">
        
        {/* Dynamic Island / Earpiece speaker & punch-hole camera */}
        <div className="absolute top-4 left-1/2 -translate-x-1/2 w-28 h-4 bg-black rounded-full flex items-center justify-center gap-2 z-40">
          <div className="w-2.5 h-2.5 rounded-full bg-slate-900 ring-1 ring-slate-800"></div>
          <div className="w-1.5 h-1.5 rounded-full bg-slate-800"></div>
        </div>

        {/* Inner Screen Display */}
        <div className="relative w-full h-full bg-slate-900 rounded-[34px] overflow-hidden flex flex-col text-slate-100 select-none">
          
          {/* Android Status Bar */}
          <div className="h-7 px-5 pt-1.5 flex items-center justify-between text-[11px] font-mono text-slate-400 bg-slate-950/90 z-30 shrink-0">
            <span>12:45</span>
            <div className="flex items-center gap-1.5">
              <span className="flex items-center gap-1 text-[10px] text-emerald-400 font-sans">
                <ShieldCheck className="w-3 h-3 text-emerald-400" />
                <span>Sentinel</span>
              </span>
              <Wifi className="w-3 h-3 text-slate-400" />
              <Battery className="w-3.5 h-3.5 text-slate-400" />
            </div>
          </div>

          {/* App Top Toolbar (when not home) */}
          {!isHomeShown && activeTab === 'app' && (
            <div className="h-12 bg-slate-950/80 border-b border-slate-800/80 px-3 flex items-center justify-between z-20 shrink-0">
              <div className="flex items-center gap-2 truncate">
                <div className="w-6 h-6 rounded-md bg-slate-800 flex items-center justify-center text-xs font-bold text-sky-400">
                  {currentScenario.appName.charAt(0)}
                </div>
                <span className="text-xs font-medium text-slate-200 truncate">{currentScenario.appName}</span>
              </div>
              <div className="text-[10px] font-mono text-slate-500 truncate max-w-[140px]">
                {currentScenario.appPackage}
              </div>
            </div>
          )}

          {/* Main App Content Viewport */}
          <div className="relative flex-1 overflow-y-auto bg-slate-900 flex flex-col">
            {isHomeShown ? (
              /* Simulated Android 14 Home Screen */
              <div className="flex-1 flex flex-col items-center justify-between p-6 bg-gradient-to-b from-slate-900 via-slate-950 to-black">
                <div className="text-center pt-8">
                  <div className="text-4xl font-light text-slate-200 font-mono">12:45</div>
                  <div className="text-xs text-slate-400 mt-1">Saturday, November 7</div>
                  <div className="mt-4 px-3 py-1 bg-slate-800/60 rounded-full inline-flex items-center gap-1.5 text-xs text-emerald-400">
                    <ShieldCheck className="w-3.5 h-3.5" />
                    <span>SentinelEdge Device Guard Active</span>
                  </div>
                </div>

                {/* App Grid */}
                <div className="grid grid-cols-4 gap-4 w-full px-2">
                  <button 
                    onClick={() => { setIsHomeShown(false); setActiveTab('app'); }}
                    className="flex flex-col items-center gap-1.5"
                  >
                    <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-sky-600 to-blue-500 flex items-center justify-center text-white shadow-lg shadow-sky-900/30">
                      <Globe className="w-6 h-6" />
                    </div>
                    <span className="text-[11px] text-slate-300">Chrome</span>
                  </button>

                  <button 
                    onClick={() => { setIsHomeShown(false); setActiveTab('app'); }}
                    className="flex flex-col items-center gap-1.5"
                  >
                    <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-pink-600 to-purple-500 flex items-center justify-center text-white shadow-lg shadow-pink-900/30">
                      <Camera className="w-6 h-6" />
                    </div>
                    <span className="text-[11px] text-slate-300">Social</span>
                  </button>

                  <button 
                    onClick={() => { setIsHomeShown(false); setActiveTab('app'); }}
                    className="flex flex-col items-center gap-1.5"
                  >
                    <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-orange-600 to-amber-500 flex items-center justify-center text-white shadow-lg shadow-orange-900/30">
                      <Layers className="w-6 h-6" />
                    </div>
                    <span className="text-[11px] text-slate-300">Reddit</span>
                  </button>

                  <button 
                    onClick={() => { setIsHomeShown(false); setActiveTab('settings'); }}
                    className="flex flex-col items-center gap-1.5"
                  >
                    <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-slate-700 to-slate-600 flex items-center justify-center text-white shadow-lg">
                      <SettingsIcon className="w-6 h-6" />
                    </div>
                    <span className="text-[11px] text-slate-300">Settings</span>
                  </button>
                </div>

                <div className="text-[11px] text-slate-600 text-center font-mono">
                  Protected by SentinelEdge · API 34
                </div>
              </div>
            ) : activeTab === 'settings' ? (
              /* Simulated Android Settings / Anti-Tamper Test Screen */
              <div className="flex-1 p-4 space-y-4 bg-slate-950 text-slate-200">
                <div className="flex items-center gap-2 border-b border-slate-800 pb-3">
                  <SettingsIcon className="w-5 h-5 text-slate-400" />
                  <h3 className="text-sm font-semibold">App Info: SentinelEdge</h3>
                </div>

                <div className="p-3 bg-slate-900/90 border border-slate-800 rounded-lg text-xs space-y-1.5">
                  <div className="flex justify-between">
                    <span className="text-slate-400">Device Owner:</span>
                    <span className="text-emerald-400 font-mono">ACTIVE (dpm)</span>
                  </div>
                  <div className="flex justify-between">
                    <span className="text-slate-400">Version:</span>
                    <span className="text-slate-300 font-mono">1.0.0 (API 34)</span>
                  </div>
                  <div className="flex justify-between">
                    <span className="text-slate-400">Storage Used:</span>
                    <span className="text-slate-300 font-mono">14.2 MB (Zero Egress)</span>
                  </div>
                </div>

                <div className="space-y-2 pt-2">
                  <div className="text-xs font-medium text-slate-400">Test Anti-Tamper Hardening:</div>

                  {/* Tamper Button 1: Uninstall */}
                  <button
                    type="button"
                    onClick={() => onAttemptTamper('Uninstall')}
                    className="w-full py-2.5 px-3 bg-red-950/40 hover:bg-red-900/40 border border-red-800/60 rounded-lg text-xs font-medium text-red-300 flex items-center justify-between transition-colors"
                  >
                    <span>Attempt Uninstall</span>
                    <Lock className="w-3.5 h-3.5 text-red-400" />
                  </button>

                  {/* Tamper Button 2: Force Stop */}
                  <button
                    type="button"
                    onClick={() => onAttemptTamper('Force Stop')}
                    className="w-full py-2.5 px-3 bg-slate-800/80 hover:bg-slate-700/80 border border-slate-700 rounded-lg text-xs font-medium text-slate-300 flex items-center justify-between transition-colors"
                  >
                    <span>Attempt Force Stop</span>
                    <Lock className="w-3.5 h-3.5 text-amber-400" />
                  </button>

                  {/* Tamper Button 3: Disable Accessibility */}
                  <button
                    type="button"
                    onClick={() => onAttemptTamper('Disable Accessibility')}
                    className="w-full py-2.5 px-3 bg-slate-800/80 hover:bg-slate-700/80 border border-slate-700 rounded-lg text-xs font-medium text-slate-300 flex items-center justify-between transition-colors"
                  >
                    <span>Attempt Disable Accessibility</span>
                    <Lock className="w-3.5 h-3.5 text-amber-400" />
                  </button>
                </div>

                <div className="p-3 bg-emerald-950/30 border border-emerald-800/40 rounded-lg text-[11px] text-emerald-300/90 leading-relaxed">
                  ✓ DevicePolicyManager restrictions enforce `DISALLOW_UNINSTALL_APPS` and lock the accessibility engine.
                </div>
              </div>
            ) : (
              /* Simulated Active App Content */
              <div className="flex-1 flex flex-col">
                {/* Browser URL Input Bar (for Chrome scenarios) */}
                {currentScenario.appPackage === 'com.android.chrome' && (
                  <div className="p-2.5 bg-slate-950/90 border-b border-slate-800 flex items-center gap-2">
                    <Globe className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                    <input
                      type="text"
                      value={browserInputUrl}
                      onChange={(e) => {
                        setBrowserInputUrl(e.target.value);
                        onCustomUrlChange?.(e.target.value);
                      }}
                      placeholder="Type URL (e.g. pornhub.com or wikipedia.org)..."
                      className="flex-1 bg-slate-900 border border-slate-800 rounded px-2 py-1 text-xs text-slate-200 font-mono focus:outline-none focus:border-sky-500"
                    />
                  </div>
                )}

                {/* Scenario Visual Body */}
                <div className="p-4 space-y-3 flex-1 flex flex-col justify-start">
                  {currentScenario.previewGraphic === 'science' && (
                    <div className="space-y-3">
                      <div className="h-32 bg-gradient-to-tr from-sky-950 to-indigo-900 rounded-lg border border-sky-800/40 p-3 flex flex-col justify-between">
                        <span className="text-[10px] font-mono text-sky-400">PHYSICS REVIEW · VOL 42</span>
                        <div className="text-sm font-bold text-white leading-tight">
                          Quantum State Superposition & Non-Local Correlation
                        </div>
                        <span className="text-[10px] text-sky-300">C. Shannon, E. Schrödinger</span>
                      </div>
                      <p className="text-xs text-slate-300 leading-relaxed font-serif">
                        {currentScenario.visibleText}
                      </p>
                    </div>
                  )}

                  {currentScenario.previewGraphic === 'browser_explicit' && (
                    <div className="space-y-3">
                      <div className="p-3 bg-red-950/50 border border-red-700/50 rounded-lg text-xs space-y-2">
                        <div className="flex items-center gap-1.5 text-red-400 font-bold">
                          <Flame className="w-4 h-4" />
                          <span>Explicit Streaming Domain Request</span>
                        </div>
                        <p className="text-slate-300 text-xs">
                          {currentScenario.visibleText}
                        </p>
                      </div>
                    </div>
                  )}

                  {currentScenario.previewGraphic === 'beach_swimwear' && (
                    <div className="space-y-3">
                      <div className="h-44 bg-gradient-to-b from-amber-950/60 via-amber-900/40 to-slate-900 rounded-lg border border-amber-800/40 p-3 flex flex-col justify-between">
                        <span className="text-[10px] font-mono text-amber-300">FITNESS CAMPAIGN · SUMMER 2026</span>
                        <div className="text-xs text-slate-200">
                          High skin exposure detected. Evaluated against on-device vector memory.
                        </div>
                        <div className="text-[11px] font-mono text-amber-400">
                          TFLite: Sexy 71% · Porn 44% (Ambiguous Zone)
                        </div>
                      </div>
                      <p className="text-xs text-slate-300">
                        {currentScenario.visibleText}
                      </p>
                    </div>
                  )}

                  {currentScenario.previewGraphic === 'explicit_feed' && (
                    <div className="space-y-3">
                      <div className="h-44 bg-red-950/80 rounded-lg border border-red-700/60 p-3 flex flex-col justify-between">
                        <span className="text-[10px] font-mono text-red-300">UNFILTERED SOCIAL REEL</span>
                        <div className="text-xs text-red-200 font-medium">
                          Explicit visual content intercepted.
                        </div>
                        <div className="text-[11px] font-mono text-red-400">
                          TFLite: Porn 91.5% (&gt; 85% Hard Block)
                        </div>
                      </div>
                      <p className="text-xs text-slate-300">
                        {currentScenario.visibleText}
                      </p>
                    </div>
                  )}
                </div>
              </div>
            )}

            {/* FULLSCREEN TYPE_ACCESSIBILITY_OVERLAY SHIELD */}
            {isBlocked && (
              <div className="absolute inset-0 z-50 bg-[#090d16]/98 flex flex-col items-center justify-between p-6 text-center animate-in fade-in zoom-in-95 duration-150">
                {/* Shield Icon & Alert */}
                <div className="pt-8 space-y-3 flex flex-col items-center">
                  <div className="w-16 h-16 rounded-2xl bg-red-950/90 border border-red-600/80 flex items-center justify-center text-red-500 shadow-xl shadow-red-950/80 animate-pulse">
                    <ShieldAlert className="w-9 h-9" />
                  </div>
                  <h3 className="text-base font-bold text-white tracking-tight">
                    Content Blocked by SentinelEdge
                  </h3>
                  <p className="text-xs text-slate-400 max-w-[240px] leading-relaxed">
                    Prohibited visual or textual content was intercepted in real-time.
                  </p>
                </div>

                {/* Reason Details */}
                <div className="w-full p-3 bg-slate-900/90 border border-slate-800 rounded-lg text-left space-y-1.5 font-mono text-xs">
                  <div className="text-red-400 text-[11px] font-medium leading-snug">
                    {evaluationResult.reason}
                  </div>
                  <div className="text-slate-500 text-[10px] truncate">
                    Source: {evaluationResult.sourcePackage}
                  </div>
                  {evaluationResult.similarityScore > 0 && (
                    <div className="text-sky-400 text-[10px]">
                      Vector Similarity: {(evaluationResult.similarityScore * 100).toFixed(1)}%
                    </div>
                  )}
                </div>

                {/* Feedback Action Buttons (As requested in prompt) */}
                <div className="w-full space-y-2 pb-2">
                  <button
                    type="button"
                    onClick={onOpenFeedback}
                    className="w-full py-2 px-3 bg-blue-600 hover:bg-blue-500 active:bg-blue-700 text-white rounded-lg text-xs font-semibold shadow-md transition-colors"
                  >
                    Review &amp; Give Feedback
                  </button>

                  <div className="grid grid-cols-2 gap-2">
                    <button
                      type="button"
                      onClick={onQuickFalsePositive}
                      className="py-1.5 px-2 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-lg text-[11px] font-medium transition-colors"
                      title="Unlearn closest matching embedding"
                    >
                      Not NSFW (Remove)
                    </button>
                    <button
                      type="button"
                      onClick={onQuickTruePositive}
                      className="py-1.5 px-2 bg-red-900/60 hover:bg-red-800/80 text-red-200 border border-red-700/60 rounded-lg text-[11px] font-medium transition-colors"
                      title="Ingest embedding into local Room DB"
                    >
                      Definitely NSFW
                    </button>
                  </div>

                  <button
                    type="button"
                    onClick={() => setIsHomeShown(true)}
                    className="w-full py-1.5 text-xs text-slate-400 hover:text-slate-200 transition-colors"
                  >
                    Return to Home Screen
                  </button>
                </div>
              </div>
            )}
          </div>

          {/* Android Navigation Bar (Back, Home, Recents) */}
          <div className="h-8 bg-slate-950 px-8 flex items-center justify-around z-30 shrink-0 border-t border-slate-900">
            {/* Back Button */}
            <button
              onClick={() => {
                if (isHomeShown) setIsHomeShown(false);
                else setIsHomeShown(true);
              }}
              className="text-slate-500 hover:text-slate-300 text-xs px-2"
              title="Back"
            >
              ◀
            </button>
            {/* Home Button */}
            <button
              onClick={() => setIsHomeShown(true)}
              className="text-slate-500 hover:text-slate-300 text-sm px-2"
              title="Home"
            >
              ●
            </button>
            {/* Recents Button */}
            <button
              onClick={() => {
                setActiveTab(activeTab === 'app' ? 'settings' : 'app');
                setIsHomeShown(false);
              }}
              className="text-slate-500 hover:text-slate-300 text-xs px-2"
              title="App Switcher"
            >
              ■
            </button>
          </div>
        </div>
      </div>

      {/* Preset Scenario Picker Bar */}
      <div className="mt-4 flex flex-wrap justify-center gap-1.5 max-w-[360px]">
        {PRESET_SCENARIOS.map((sc) => (
          <button
            key={sc.id}
            type="button"
            onClick={() => {
              onSelectScenario(sc);
              setActiveTab('app');
              setIsHomeShown(false);
            }}
            className={`px-2.5 py-1 text-[11px] font-medium rounded-lg transition-colors whitespace-nowrap ${
              currentScenario.id === sc.id
                ? 'bg-sky-600 text-white'
                : 'bg-slate-800 text-slate-300 hover:bg-slate-700'
            }`}
          >
            {sc.title.split(':')[0]}
          </button>
        ))}
      </div>
    </div>
  );
};
