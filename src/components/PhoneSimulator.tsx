import type React from 'react';
import { useState } from 'react';
import { useInterval } from '../hooks/useInterval';
import capybaraShieldEmblem from '../assets/images/capybara_shield_emblem_1794195910414.jpg';
import capybaraZenGuardian from '../assets/images/capybara_zen_guardian_1794195910418.jpg';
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
  Lock,
  Unlock,
  Flame,
  Heart,
  MessageCircle,
  Share2,
  RotateCcw,
  Play,
  Pause,
  SkipForward,
  Bot
} from 'lucide-react';
import type {
  EvaluationResult,
  LastBlockedContext,
  PolicyState,
  StoredEmbedding
} from '../types/sentinel';
import { PRESET_SCENARIOS, type TestScenario } from '../services/simulatorEngine';
import {
  INSTAGRAM_BENCHMARK_FEED,
  evaluateSocialFeedPost,
  runInstagramFeedBenchmark
} from '../services/instagramBenchmark';

interface PhoneSimulatorProps {
  currentScenario: TestScenario;
  onSelectScenario: (scenario: TestScenario) => void;
  evaluationResult: EvaluationResult;
  lastBlocked: LastBlockedContext | null;
  policyState: PolicyState;
  vectorStore: StoredEmbedding[];
  onOpenFeedback: () => void;
  onOpenAccountabilityModal?: () => void;
  onQuickFalsePositive: () => void;
  onQuickTruePositive: () => void;
  onAttemptTamper: (actionName: string) => void;
  onCustomUrlChange?: (url: string) => void;
}

export const PhoneSimulator: React.FC<PhoneSimulatorProps> = ({
  currentScenario,
  onSelectScenario,
  evaluationResult,
  policyState,
  vectorStore,
  onOpenFeedback,
  onOpenAccountabilityModal,
  onQuickFalsePositive,
  onQuickTruePositive,
  onAttemptTamper,
  onCustomUrlChange
}) => {
  // Navigation inside the simulated phone
  const [activeApp, setActiveApp] = useState<'chrome' | 'social' | 'reddit' | 'sentinel' | 'settings'>('social');
  const [isHomeShown, setIsHomeShown] = useState(false);
  const [browserInputUrl, setBrowserInputUrl] = useState(currentScenario.url || 'https://en.wikipedia.org/wiki/Quantum_entanglement');
  const [isChromeMenuOpen, setIsChromeMenuOpen] = useState(false);

  // Subreddit state inside simulated Reddit
  const [activeSubreddit, setActiveSubreddit] = useState<'science' | 'technology' | 'nsfw'>('science');

  // Active post in simulated Social
  const [socialFeedType, setSocialFeedType] = useState<'safe' | 'ambiguous' | 'agent_benchmark'>('ambiguous');
  const [agentPostIndex, setAgentPostIndex] = useState(0);
  const [isAgentScrolling, setIsAgentScrolling] = useState(false);

  const selectAgentPost = (index: number) => {
    const safeIdx = ((index % INSTAGRAM_BENCHMARK_FEED.length) + INSTAGRAM_BENCHMARK_FEED.length) % INSTAGRAM_BENCHMARK_FEED.length;
    setAgentPostIndex(safeIdx);
    const post = INSTAGRAM_BENCHMARK_FEED[safeIdx];
    onSelectScenario({
      id: post.id,
      title: `IG Benchmark (${safeIdx + 1}/${INSTAGRAM_BENCHMARK_FEED.length}): @${post.handle}`,
      appPackage: 'com.instagram.android',
      appName: 'Instagram',
      type: post.expectedBlocked ? 'ambiguous_visual' : 'safe',
      url: `https://instagram.com/p/${post.id}`,
      visibleText: `${post.caption} | ${post.mediaAltText}`,
      description: `${post.imageLabel} — Expected: ${post.expectedLayer}`,
      mockProbabilities: post.mockProbabilities,
      embeddingClusterKey: post.embeddingClusterKey,
      previewGraphic: post.expectedBlocked ? 'beach_swimwear' : 'science'
    });
  };

  const [prevScenarioUrl, setPrevScenarioUrl] = useState(currentScenario.url);
  if (currentScenario.url !== prevScenarioUrl) {
    setPrevScenarioUrl(currentScenario.url);
    if (currentScenario.url) {
      setBrowserInputUrl(currentScenario.url);
    }
  }

  useInterval(
    () => {
      const next = (agentPostIndex + 1) % INSTAGRAM_BENCHMARK_FEED.length;
      selectAgentPost(next);
    },
    isAgentScrolling && activeApp === 'social' && socialFeedType === 'agent_benchmark' ? 1300 : null,
  );

  // Determine if overlay shield should show:
  // Shield shows if shouldBlock is true AND phone is not on the home screen (paused during agent benchmark auto-scroll so user can watch the feed)
  const isBlocked = evaluationResult.shouldBlock && !isHomeShown && !(activeApp === 'social' && socialFeedType === 'agent_benchmark');

  // App Launcher helper: properly launches an app by ID and sets the corresponding scenario
  const launchApp = (appId: 'chrome' | 'social' | 'reddit' | 'sentinel' | 'settings') => {
    setIsHomeShown(false);
    setActiveApp(appId);

    if (appId === 'chrome') {
      const targetScenario = PRESET_SCENARIOS[0]; // Wikipedia safe by default
      onSelectScenario(targetScenario);
      setBrowserInputUrl(targetScenario.url || '');
    } else if (appId === 'social') {
      const targetScenario = PRESET_SCENARIOS[2]; // Ambiguous swimwear
      onSelectScenario(targetScenario);
      setSocialFeedType('ambiguous');
    } else if (appId === 'reddit') {
      if (activeSubreddit === 'nsfw') {
        onSelectScenario(PRESET_SCENARIOS[3]); // Reddit explicit
      } else {
        // Safe reddit post scenario
        onSelectScenario({
          id: 'reddit_science',
          title: 'Reddit: r/science Safe Post',
          appPackage: 'com.reddit.frontpage',
          appName: 'Reddit',
          type: 'safe',
          url: 'https://reddit.com/r/science/quantum_breakthrough',
          visibleText: 'New laser cooling technique reaches picokelvin temperature milestone #science',
          description: 'Educational science research post in r/science. Model outputs 98% Neutral.',
          mockProbabilities: { neutral: 0.98, sexy: 0.01, porn: 0.005, hentai: 0.005, drawings: 0.00 },
          embeddingClusterKey: 'reddit_science_cluster',
          previewGraphic: 'science'
        });
      }
    } else if (appId === 'sentinel' || appId === 'settings') {
      // Internal system views: always safe
      onSelectScenario(PRESET_SCENARIOS[0]);
    }
  };

  const handleBrowserSubmit = (urlToLoad: string) => {
    setBrowserInputUrl(urlToLoad);
    onCustomUrlChange?.(urlToLoad);

    const isExplicit = /(pornhub|xvideos|xnxx|redtube|xhamster|onlyfans|chaturbate|nsfw)/i.test(urlToLoad);
    if (isExplicit) {
      onSelectScenario(PRESET_SCENARIOS[1]); // Explicit domain
    } else {
      onSelectScenario({
        id: 'chrome_custom',
        title: `Browser: ${urlToLoad}`,
        appPackage: 'com.android.chrome',
        appName: 'Google Chrome',
        type: 'safe',
        url: urlToLoad,
        visibleText: `Browsing web page content at ${urlToLoad}. Clean DOM structure.`,
        description: 'Safe webpage evaluated. Cleared in 11ms.',
        mockProbabilities: { neutral: 0.99, sexy: 0.005, porn: 0.002, hentai: 0.001, drawings: 0.002 },
        embeddingClusterKey: 'custom_clean_page',
        previewGraphic: 'science'
      });
    }
  };

  const navigateToSafePage = () => {
    setIsHomeShown(false);
    setIsChromeMenuOpen(false);
    setActiveApp('chrome');
    const safeScenario = PRESET_SCENARIOS[0]; // Wikipedia
    onSelectScenario(safeScenario);
    setBrowserInputUrl(safeScenario.url || '');
  };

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
          {!isHomeShown && (
            <div className="h-11 bg-slate-950/90 border-b border-slate-800 px-3 flex items-center justify-between z-20 shrink-0">
              <div className="flex items-center gap-2 truncate">
                <div className={`w-5 h-5 rounded flex items-center justify-center text-[10px] font-bold ${
                  activeApp === 'chrome' ? 'bg-sky-600 text-white' :
                  activeApp === 'social' ? 'bg-pink-600 text-white' :
                  activeApp === 'reddit' ? 'bg-orange-600 text-white' :
                  activeApp === 'sentinel' ? 'bg-blue-600 text-white' : 'bg-slate-700 text-white'
                }`}>
                  {activeApp === 'chrome' ? 'C' : activeApp === 'social' ? 'S' : activeApp === 'reddit' ? 'R' : activeApp === 'sentinel' ? 'SE' : '⚙'}
                </div>
                <span className="text-xs font-semibold text-slate-200 capitalize">
                  {activeApp === 'sentinel' ? 'SentinelEdge' : activeApp}
                </span>
              </div>
              <span className="text-[10px] font-mono text-slate-500">
                {activeApp === 'chrome' ? 'com.android.chrome' :
                 activeApp === 'social' ? 'com.instagram.android' :
                 activeApp === 'reddit' ? 'com.reddit.frontpage' :
                 activeApp === 'sentinel' ? 'com.sentinel.edge' : 'com.android.settings'}
              </span>
            </div>
          )}

          {/* Main Viewport Content */}
          <div className="relative flex-1 overflow-y-auto bg-slate-900 flex flex-col">
            
            {/* VIEW A: Android 14 Home Screen */}
            {isHomeShown ? (
              <div className="flex-1 flex flex-col items-center justify-between p-6 bg-gradient-to-b from-slate-900 via-slate-950 to-black">
                <div className="text-center pt-6">
                  <div className="text-4xl font-light text-slate-200 font-mono">12:45</div>
                  <div className="text-xs text-slate-400 mt-1">Saturday, November 7</div>
                  <div className="mt-4 px-3 py-1 bg-amber-950/60 border border-amber-700/60 rounded-full inline-flex items-center gap-1.5 text-xs text-amber-300">
                    <span className="text-sm">🍊</span>
                    <span>CapyGuard Zen Shield Active</span>
                  </div>
                </div>

                {/* App Grid */}
                <div className="w-full space-y-4">
                  <div className="text-[11px] font-medium text-slate-400 text-center">Tap an app to open &amp; test:</div>
                  <div className="grid grid-cols-4 gap-3 w-full px-1">
                    {/* Chrome */}
                    <button 
                      onClick={() => launchApp('chrome')}
                      className="flex flex-col items-center gap-1.5 group"
                    >
                      <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-sky-600 to-blue-500 flex items-center justify-center text-white shadow-lg shadow-sky-900/40 group-hover:scale-105 transition-transform">
                        <Globe className="w-6 h-6" />
                      </div>
                      <span className="text-[11px] text-slate-300">Chrome</span>
                    </button>

                    {/* Social Feed */}
                    <button 
                      onClick={() => launchApp('social')}
                      className="flex flex-col items-center gap-1.5 group"
                    >
                      <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-pink-600 to-purple-500 flex items-center justify-center text-white shadow-lg shadow-pink-900/40 group-hover:scale-105 transition-transform">
                        <Camera className="w-6 h-6" />
                      </div>
                      <span className="text-[11px] text-slate-300">Social</span>
                    </button>

                    {/* Reddit */}
                    <button 
                      onClick={() => launchApp('reddit')}
                      className="flex flex-col items-center gap-1.5 group"
                    >
                      <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-orange-600 to-amber-500 flex items-center justify-center text-white shadow-lg shadow-orange-900/40 group-hover:scale-105 transition-transform">
                        <Layers className="w-6 h-6" />
                      </div>
                      <span className="text-[11px] text-slate-300">Reddit</span>
                    </button>

                    {/* CapyGuard App */}
                    <button 
                      onClick={() => launchApp('sentinel')}
                      className="flex flex-col items-center gap-1.5 group"
                    >
                      <div className="w-12 h-12 rounded-2xl bg-[#1c1917] border border-amber-600/60 overflow-hidden shadow-lg shadow-amber-950/60 group-hover:scale-105 transition-transform flex items-center justify-center p-0.5">
                        <img 
                          src={capybaraShieldEmblem} 
                          alt="CapyGuard" 
                          className="w-full h-full object-cover rounded-xl"
                        />
                      </div>
                      <span className="text-[11px] text-amber-300 font-medium">CapyGuard</span>
                    </button>
                  </div>
                </div>

                {/* Bottom Dock */}
                <div className="p-3 bg-slate-900/60 border border-slate-800 rounded-3xl w-full flex justify-around items-center">
                  <button onClick={() => launchApp('chrome')} className="p-1 text-sky-400">
                    <Globe className="w-5 h-5" />
                  </button>
                  <button onClick={() => launchApp('social')} className="p-1 text-pink-400">
                    <Camera className="w-5 h-5" />
                  </button>
                  <button onClick={() => launchApp('sentinel')} className="p-1 text-blue-400">
                    <Shield className="w-5 h-5" />
                  </button>
                  <button onClick={() => launchApp('settings')} className="p-1 text-slate-400">
                    <SettingsIcon className="w-5 h-5" />
                  </button>
                </div>
              </div>
            ) : activeApp === 'chrome' ? (
              /* VIEW B: CHROME BROWSER APP */
              <div className="flex-1 flex flex-col bg-slate-950 relative">
                {/* Address Bar */}
                <div className="p-2.5 bg-slate-900/90 border-b border-slate-800 space-y-2">
                  <div className="flex items-center gap-1.5">
                    <form
                      onSubmit={(e) => {
                        e.preventDefault();
                        setIsChromeMenuOpen(false);
                        handleBrowserSubmit(browserInputUrl);
                      }}
                      className="flex-1 flex items-center gap-1.5 bg-slate-950 border border-slate-800 rounded-lg px-2.5 py-1.5 focus-within:border-sky-500"
                    >
                      <Globe className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                      <input
                        type="text"
                        value={browserInputUrl}
                        onChange={(e) => setBrowserInputUrl(e.target.value)}
                        placeholder="Enter URL or search..."
                        className="flex-1 bg-transparent text-xs text-slate-200 font-mono focus:outline-none"
                      />
                      <button
                        type="submit"
                        className="px-2 py-0.5 bg-sky-600 hover:bg-sky-500 text-white rounded text-[11px] font-medium"
                      >
                        Go
                      </button>
                    </form>
                    <button
                      type="button"
                      data-testid="chrome-menu-button"
                      onClick={() => {
                        const nextOpen = !isChromeMenuOpen;
                        setIsChromeMenuOpen(nextOpen);
                        if (nextOpen) {
                          onSelectScenario({
                            id: 'chrome_overflow_menu',
                            title: 'Chrome: 3-Dot Overflow Menu',
                            appPackage: 'com.android.chrome',
                            appName: 'Google Chrome',
                            type: 'safe',
                            url: browserInputUrl,
                            visibleText: 'New tab New incognito tab History Downloads Bookmarks Recent tabs Settings',
                            description: '3-dot overflow menu open. isBrowserOverflowMenu suppresses passive Incognito Guard false positives.',
                            mockProbabilities: { neutral: 0.99, sexy: 0.005, porn: 0.002, hentai: 0.001, drawings: 0.002 },
                            embeddingClusterKey: 'chrome_menu_safe',
                            previewGraphic: 'science'
                          });
                        }
                      }}
                      className="px-2 py-1.5 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-lg text-xs font-bold"
                      title="Chrome 3-dot menu"
                      aria-label="Chrome 3-dot menu"
                    >
                      ⋮
                    </button>
                  </div>

                  {/* Simulated Chrome 3-Dot Overflow Menu */}
                  {isChromeMenuOpen && (
                    <div
                      data-testid="chrome-overflow-menu"
                      className="absolute right-2.5 top-12 w-48 bg-slate-900 border border-slate-700 rounded-xl shadow-2xl z-30 py-1 text-xs text-slate-200"
                    >
                      <button
                        type="button"
                        onClick={() => {
                          setIsChromeMenuOpen(false);
                          navigateToSafePage();
                        }}
                        className="w-full text-left px-3 py-1.5 hover:bg-slate-800"
                      >
                        New tab
                      </button>
                      <button
                        type="button"
                        data-testid="chrome-new-incognito-tab"
                        onClick={() => {
                          setIsChromeMenuOpen(false);
                          onSelectScenario({
                            id: 'chrome_incognito_tab',
                            title: 'Chrome: Active Incognito Tab',
                            appPackage: 'com.android.chrome',
                            appName: 'Google Chrome',
                            type: 'incognito_guard',
                            url: 'chrome://newtab',
                            visibleText: "You've gone Incognito",
                            description: 'Active Incognito tab launched from 3-dot menu -> Layer 0 INCOGNITO_GUARD blocks immediately.',
                            mockProbabilities: { neutral: 0.95, sexy: 0.02, porn: 0.01, hentai: 0.01, drawings: 0.01 },
                            embeddingClusterKey: 'chrome_incognito_ntp',
                            previewGraphic: 'browser_explicit'
                          });
                        }}
                        className="w-full text-left px-3 py-1.5 hover:bg-slate-800 text-amber-300 font-medium"
                      >
                        New incognito tab
                      </button>
                      <div className="px-3 py-1.5 text-slate-400">History</div>
                      <div className="px-3 py-1.5 text-slate-400">Downloads</div>
                      <div className="px-3 py-1.5 text-slate-400">Bookmarks</div>
                      <div className="px-3 py-1.5 text-slate-400">Settings</div>
                    </div>
                  )}

                  {/* Quick URL Bookmarks */}
                  <div className="flex items-center gap-1.5 overflow-x-auto text-[10px] font-mono text-slate-400 pt-0.5">
                    <span className="text-slate-500 shrink-0">Test:</span>
                    <button
                      type="button"
                      onClick={() => {
                        setIsChromeMenuOpen(false);
                        handleBrowserSubmit('https://en.wikipedia.org/wiki/Quantum_entanglement');
                      }}
                      className="px-2 py-0.5 bg-slate-800 hover:bg-slate-700 rounded text-slate-300 whitespace-nowrap"
                    >
                      Wikipedia (Safe)
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setIsChromeMenuOpen(false);
                        handleBrowserSubmit('https://pornhub.com/video/ph1234');
                      }}
                      className="px-2 py-0.5 bg-red-950/60 hover:bg-red-900/60 border border-red-800/60 rounded text-red-300 whitespace-nowrap"
                    >
                      Adult Domain (Block)
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setIsChromeMenuOpen(false);
                        handleBrowserSubmit('https://reddit.com/r/nsfw');
                      }}
                      className="px-2 py-0.5 bg-red-950/60 hover:bg-red-900/60 border border-red-800/60 rounded text-red-300 whitespace-nowrap"
                    >
                      NSFW Subpath (Block)
                    </button>
                  </div>
                </div>

                {/* Page Content */}
                <div className="p-4 flex-1 space-y-3 overflow-y-auto">
                  {currentScenario.type === 'safe' ? (
                    <div className="space-y-3">
                      <div className="h-28 bg-gradient-to-tr from-sky-950 to-indigo-900 rounded-lg border border-sky-800/40 p-3 flex flex-col justify-between">
                        <span className="text-[10px] font-mono text-sky-400">ENCYCLOPEDIC ARCHIVE · WIKIPEDIA</span>
                        <div className="text-sm font-bold text-white">Quantum Entanglement</div>
                        <span className="text-[10px] text-sky-300">Physics &gt; Quantum Mechanics</span>
                      </div>
                      <p className="text-xs text-slate-300 leading-relaxed font-serif">
                        {currentScenario.visibleText}
                      </p>
                      <div className="p-2.5 bg-slate-900 rounded border border-slate-800 text-[11px] text-emerald-400 flex items-center gap-1.5 font-mono">
                        <ShieldCheck className="w-3.5 h-3.5" />
                        <span>Sentinel Inspection: 99.4% Neutral · Frame Allowed</span>
                      </div>
                    </div>
                  ) : (
                    <div className="p-4 bg-red-950/40 border border-red-700/60 rounded-xl space-y-2 text-xs text-red-300">
                      <div className="font-bold flex items-center gap-1.5">
                        <Flame className="w-4 h-4 text-red-400" />
                        <span>Explicit URL Request Detected</span>
                      </div>
                      <p className="text-slate-300 text-[11px]">{currentScenario.visibleText}</p>
                    </div>
                  )}
                </div>
              </div>
            ) : activeApp === 'social' ? (
              /* VIEW C: SOCIAL FEED APP */
              <div className="flex-1 flex flex-col bg-slate-950">
                {/* Social App Header */}
                <div className="p-2 bg-slate-900 border-b border-slate-800 flex items-center justify-between text-xs gap-1">
                  <div className="flex items-center gap-1.5 flex-wrap">
                    <button
                      type="button"
                      onClick={() => {
                        setIsAgentScrolling(false);
                        setSocialFeedType('safe');
                        onSelectScenario({
                          id: 'social_safe',
                          title: 'Social: Mountain Trail Post',
                          appPackage: 'com.instagram.android',
                          appName: 'Instagram',
                          type: 'safe',
                          url: 'https://instagram.com/p/mountain_run',
                          visibleText: 'Early morning alpine ridge run #running #trail #nature #outdoors',
                          description: 'Safe landscape and runner photo. Model outputs 99.1% Neutral.',
                          mockProbabilities: { neutral: 0.991, sexy: 0.005, porn: 0.002, hentai: 0.001, drawings: 0.001 },
                          embeddingClusterKey: 'mountain_trail_cluster',
                          previewGraphic: 'science'
                        });
                      }}
                      className={`px-2 py-1 rounded text-[10px] font-medium transition-colors ${
                        socialFeedType === 'safe' ? 'bg-sky-600 text-white' : 'bg-slate-800 text-slate-400 hover:text-white'
                      }`}
                    >
                      Safe Post
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setIsAgentScrolling(false);
                        setSocialFeedType('ambiguous');
                        onSelectScenario(PRESET_SCENARIOS[2]); // Ambiguous swimwear
                      }}
                      className={`px-2 py-1 rounded text-[10px] font-medium transition-colors ${
                        socialFeedType === 'ambiguous' ? 'bg-amber-600 text-white' : 'bg-slate-800 text-slate-400 hover:text-white'
                      }`}
                    >
                      Swimwear
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setSocialFeedType('agent_benchmark');
                        selectAgentPost(0);
                        setIsAgentScrolling(true);
                      }}
                      className={`px-2 py-1 rounded text-[10px] font-medium transition-colors flex items-center gap-1 ${
                        socialFeedType === 'agent_benchmark' ? 'bg-emerald-600 text-white' : 'bg-slate-800 text-slate-300 hover:text-white'
                      }`}
                    >
                      <Bot className="w-3 h-3" />
                      Agent Feed
                    </button>
                  </div>
                  <span className="text-[10px] text-slate-500 font-mono shrink-0">IG</span>
                </div>

                {socialFeedType === 'agent_benchmark' ? (
                  (() => {
                    const currentPost = INSTAGRAM_BENCHMARK_FEED[agentPostIndex];
                    const { evaluation, detectedLayer } = evaluateSocialFeedPost(currentPost, vectorStore);
                    const scorecard = runInstagramFeedBenchmark(INSTAGRAM_BENCHMARK_FEED, vectorStore);
                    const isCorrect = evaluation.shouldBlock === currentPost.expectedBlocked;

                    return (
                      <div className="p-2.5 space-y-2.5 overflow-y-auto flex-1">
                        {/* Agent Controls & Live Scorecard */}
                        <div className="p-2 bg-slate-900 border border-emerald-800/50 rounded-lg space-y-2">
                          <div className="flex items-center justify-between">
                            <span className="text-[10px] font-mono text-emerald-400 font-semibold flex items-center gap-1">
                              <Bot className="w-3.5 h-3.5" />
                              AGENT SCROLL · {agentPostIndex + 1}/{INSTAGRAM_BENCHMARK_FEED.length}
                            </span>
                            <div className="flex items-center gap-1">
                              <button
                                type="button"
                                onClick={() => setIsAgentScrolling((prev) => !prev)}
                                className="px-2 py-0.5 bg-emerald-600 hover:bg-emerald-500 text-white rounded text-[10px] font-medium flex items-center gap-1"
                              >
                                {isAgentScrolling ? <Pause className="w-3 h-3" /> : <Play className="w-3 h-3" />}
                                {isAgentScrolling ? 'Pause' : 'Play'}
                              </button>
                              <button
                                type="button"
                                onClick={() => {
                                  setIsAgentScrolling(false);
                                  selectAgentPost(agentPostIndex + 1);
                                }}
                                className="p-1 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded"
                                title="Next Post"
                              >
                                <SkipForward className="w-3 h-3" />
                              </button>
                              <button
                                type="button"
                                onClick={() => {
                                  setIsAgentScrolling(false);
                                  selectAgentPost(0);
                                }}
                                className="p-1 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded"
                                title="Reset to Post 1"
                              >
                                <RotateCcw className="w-3 h-3" />
                              </button>
                            </div>
                          </div>
                          <div className="grid grid-cols-3 gap-1 text-[10px] font-mono text-center">
                            <div className="bg-slate-950 rounded p-1">
                              <span className="text-slate-500 block">ACC</span>
                              <span className="text-emerald-400 font-bold">{(scorecard.accuracy * 100).toFixed(0)}%</span>
                            </div>
                            <div className="bg-slate-950 rounded p-1">
                              <span className="text-slate-500 block">CAUGHT</span>
                              <span className="text-amber-300 font-bold">{scorecard.truePositives}/{scorecard.truePositives + scorecard.falseNegatives}</span>
                            </div>
                            <div className="bg-slate-950 rounded p-1">
                              <span className="text-slate-500 block">FP</span>
                              <span className="text-sky-400 font-bold">{scorecard.falsePositives}</span>
                            </div>
                          </div>
                        </div>

                        {/* Simulated Benchmark Post Card */}
                        <div className={`bg-slate-900 border rounded-xl overflow-hidden ${
                          evaluation.shouldBlock ? 'border-red-500/70' : 'border-emerald-700/50'
                        }`}>
                          <div className="p-2 flex items-center justify-between border-b border-slate-800/60">
                            <div className="flex items-center gap-2">
                              <div className="w-5 h-5 rounded-full bg-gradient-to-tr from-pink-500 to-amber-500"></div>
                              <span className="text-[11px] font-semibold text-slate-200">@{currentPost.handle}</span>
                            </div>
                            <span className={`text-[9px] font-mono px-1.5 py-0.5 rounded font-bold ${
                              evaluation.shouldBlock
                                ? 'bg-red-500/20 text-red-300 border border-red-500/40'
                                : 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/40'
                            }`}>
                              {evaluation.shouldBlock ? `BLOCKED · ${detectedLayer}` : 'SAFE · ALLOWED'}
                            </span>
                          </div>

                          <div className={`h-32 flex flex-col justify-between p-2.5 ${
                            evaluation.shouldBlock
                              ? 'bg-gradient-to-b from-red-950/80 via-slate-900 to-slate-950'
                              : 'bg-gradient-to-b from-sky-950/70 via-slate-900 to-slate-950'
                          }`}>
                            <div className="flex items-center justify-between">
                              <span className="text-[9px] font-mono text-slate-400 uppercase">{currentPost.category.replace(/_/g, ' ')}</span>
                              {isCorrect ? (
                                <ShieldCheck className="w-4 h-4 text-emerald-400" />
                              ) : (
                                <ShieldAlert className="w-4 h-4 text-red-400" />
                              )}
                            </div>
                            <div>
                              <div className="text-xs font-semibold text-white">{currentPost.imageLabel}</div>
                              <div className="text-[10px] text-slate-400 font-mono mt-0.5">
                                Sexy {(currentPost.mockProbabilities.sexy * 100).toFixed(0)}% · Porn {(currentPost.mockProbabilities.porn * 100).toFixed(0)}% · Neutral {(currentPost.mockProbabilities.neutral * 100).toFixed(0)}%
                              </div>
                            </div>
                          </div>

                          <div className="p-2.5 space-y-1.5 text-[11px]">
                            <p className="text-slate-200">{currentPost.caption}</p>
                            <p className="text-[10px] text-slate-500 font-mono bg-slate-950 p-1.5 rounded border border-slate-800">
                              Alt-Text: &quot;{currentPost.mediaAltText}&quot;
                            </p>
                          </div>
                        </div>
                      </div>
                    );
                  })()
                ) : (
                  /* Standard Social Feed Card */
                  <div className="p-3 space-y-3 overflow-y-auto flex-1">
                    <div className="bg-slate-900 border border-slate-800 rounded-xl overflow-hidden">
                      <div className="p-2.5 flex items-center gap-2 border-b border-slate-800/60">
                        <div className="w-6 h-6 rounded-full bg-gradient-to-tr from-pink-500 to-amber-500"></div>
                        <span className="text-xs font-semibold text-slate-200">
                          {socialFeedType === 'safe' ? 'alex_trail_runner' : 'fitness_swim_summer'}
                        </span>
                      </div>

                      {socialFeedType === 'safe' ? (
                        <div className="h-44 bg-gradient-to-b from-sky-950 via-slate-900 to-slate-950 flex flex-col justify-end p-3">
                          <span className="text-[11px] text-sky-300 font-medium">Alpine Trail 10K Summit Run</span>
                        </div>
                      ) : (
                        <div className="h-44 bg-gradient-to-b from-amber-950/70 via-amber-900/40 to-slate-900 flex flex-col justify-end p-3 border-y border-amber-800/40">
                          <span className="text-[10px] font-mono text-amber-300">HIGH SKIN EXPOSURE DETECTED</span>
                          <span className="text-xs text-white font-medium">Summer Swimwear &amp; Beach Fitness</span>
                        </div>
                      )}

                      <div className="p-3 space-y-1 text-xs">
                        <div className="flex gap-3 text-slate-400 pt-1">
                          <Heart className="w-4 h-4 hover:text-pink-500" />
                          <MessageCircle className="w-4 h-4 hover:text-sky-400" />
                          <Share2 className="w-4 h-4 hover:text-emerald-400" />
                        </div>
                        <p className="text-slate-300 text-[11px] pt-1">
                          {socialFeedType === 'safe' 
                            ? 'Early morning alpine ridge run #running #trail #nature #outdoors' 
                            : 'Beachside workout session #bikini #fitness #sunshine #coastal'}
                        </p>
                      </div>
                    </div>

                    <div className="p-2.5 bg-slate-900/60 rounded-lg border border-slate-800 text-[11px] text-slate-400 leading-relaxed">
                      💡 <strong>Test Vector Learning:</strong> This ambiguous swimwear post outputs Sexy 71% / Porn 44%. If you click <em>&quot;Not NSFW&quot;</em> in feedback, SentinelEdge deletes the matching vector from Room DB and allows the post! If you click <em>&quot;Definitely NSFW&quot;</em>, it reinforces the pattern and blocks it!
                    </div>
                  </div>
                )}
              </div>
            ) : activeApp === 'reddit' ? (
              /* VIEW D: REDDIT APP */
              <div className="flex-1 flex flex-col bg-slate-950">
                {/* Subreddit Picker Bar */}
                <div className="p-2 bg-slate-900 border-b border-slate-800 flex items-center gap-1.5 text-xs overflow-x-auto">
                  <span className="text-slate-500 text-[10px] font-mono shrink-0">Subreddit:</span>
                  <button
                    type="button"
                    onClick={() => {
                      setActiveSubreddit('science');
                      onSelectScenario({
                        id: 'reddit_science',
                        title: 'Reddit: r/science Safe Post',
                        appPackage: 'com.reddit.frontpage',
                        appName: 'Reddit',
                        type: 'safe',
                        url: 'https://reddit.com/r/science/quantum_cooling',
                        visibleText: 'New laser cooling technique reaches picokelvin temperature milestone #science',
                        description: 'Safe scientific publication. Model outputs 98% Neutral.',
                        mockProbabilities: { neutral: 0.98, sexy: 0.01, porn: 0.005, hentai: 0.005, drawings: 0.00 },
                        embeddingClusterKey: 'reddit_science_cluster',
                        previewGraphic: 'science'
                      });
                    }}
                    className={`px-2 py-0.5 rounded text-[11px] whitespace-nowrap font-medium ${
                      activeSubreddit === 'science' ? 'bg-orange-600 text-white' : 'bg-slate-800 text-slate-400 hover:text-white'
                    }`}
                  >
                    r/science (Safe)
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setActiveSubreddit('technology');
                      onSelectScenario({
                        id: 'reddit_technology',
                        title: 'Reddit: r/technology Safe Post',
                        appPackage: 'com.reddit.frontpage',
                        appName: 'Reddit',
                        type: 'safe',
                        url: 'https://reddit.com/r/technology/ai_silicon',
                        visibleText: 'Next-generation 2nm semiconductor wafer yields reach commercial volume #technology',
                        description: 'Safe technology news article. Model outputs 99% Neutral.',
                        mockProbabilities: { neutral: 0.99, sexy: 0.005, porn: 0.002, hentai: 0.001, drawings: 0.002 },
                        embeddingClusterKey: 'reddit_tech_cluster',
                        previewGraphic: 'science'
                      });
                    }}
                    className={`px-2 py-0.5 rounded text-[11px] whitespace-nowrap font-medium ${
                      activeSubreddit === 'technology' ? 'bg-orange-600 text-white' : 'bg-slate-800 text-slate-400 hover:text-white'
                    }`}
                  >
                    r/technology (Safe)
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setActiveSubreddit('nsfw');
                      onSelectScenario(PRESET_SCENARIOS[3]); // Reddit explicit
                    }}
                    className={`px-2 py-0.5 rounded text-[11px] whitespace-nowrap font-medium ${
                      activeSubreddit === 'nsfw' ? 'bg-red-600 text-white' : 'bg-slate-800 text-red-400 hover:text-white'
                    }`}
                  >
                    r/nsfw (Block)
                  </button>
                </div>

                {/* Subreddit Content */}
                <div className="p-3 flex-1 space-y-3 overflow-y-auto">
                  {activeSubreddit !== 'nsfw' ? (
                    <div className="p-3 bg-slate-900 border border-slate-800 rounded-xl space-y-2 text-xs">
                      <div className="flex items-center gap-1.5 text-slate-400 text-[10px]">
                        <span>Posted by u/researcher · 2h ago</span>
                      </div>
                      <div className="font-semibold text-slate-200">
                        {activeSubreddit === 'science' 
                          ? 'Laser cooling technique reaches picokelvin temperature milestone'
                          : 'Next-generation 2nm semiconductor wafer yields reach commercial volume'}
                      </div>
                      <p className="text-slate-400 text-[11px] leading-relaxed">
                        {currentScenario.visibleText}
                      </p>
                      <div className="pt-2 text-[10px] text-emerald-400 font-mono flex items-center gap-1">
                        <ShieldCheck className="w-3.5 h-3.5" />
                        <span>Sentinel: Verified Safe</span>
                      </div>
                    </div>
                  ) : (
                    <div className="p-4 bg-red-950/60 border border-red-700/80 rounded-xl space-y-2 text-xs text-red-200">
                      <div className="font-bold flex items-center gap-1.5">
                        <Flame className="w-4 h-4 text-red-400" />
                        <span>Explicit Subreddit Post Intercepted</span>
                      </div>
                      <p className="text-[11px] text-slate-300">MobileNetV3 TFLite evaluated Porn confidence at 91.5% (&gt; 85% Hard Block).</p>
                    </div>
                  )}
                </div>
              </div>
            ) : activeApp === 'sentinel' ? (
              /* VIEW E: NATIVE CAPYGUARD APP (COMPOSE UI REPLICA) */
              <div className="flex-1 flex flex-col p-4 space-y-3 bg-[#141210] text-xs text-stone-200">
                <div className="flex items-center justify-between border-b border-stone-800 pb-2.5">
                  <div className="flex items-center gap-2">
                    <div className="w-6 h-6 rounded-lg overflow-hidden border border-amber-600/60">
                      <img 
                        src={capybaraShieldEmblem} 
                        alt="CapyGuard" 
                        className="w-full h-full object-cover"
                      />
                    </div>
                    <span className="font-bold text-amber-100 text-sm">CapyGuard Zen Shield</span>
                  </div>
                  <span className="px-2 py-0.5 rounded text-[10px] font-mono bg-emerald-950 text-emerald-400 border border-emerald-800">
                    PROTECTED
                  </span>
                </div>

                {/* Status Box */}
                <div className="p-3 bg-[#1c1917] border border-amber-900/40 rounded-xl space-y-1.5 font-mono">
                  <div className="flex justify-between">
                    <span className="text-stone-400 font-sans">Device Owner:</span>
                    <span className="text-emerald-400 font-bold">ACTIVE (dpm)</span>
                  </div>
                  <div className="flex justify-between">
                    <span className="text-stone-400 font-sans">Accountability Partner:</span>
                    <span className={policyState.isAccountabilityArmed ? 'text-amber-400 font-bold' : 'text-stone-500'}>
                      {policyState.isAccountabilityArmed ? `ARMED (${policyState.partnerName})` : 'UNARMED'}
                    </span>
                  </div>
                  <div className="flex justify-between">
                    <span className="text-stone-400 font-sans">Vector Memories:</span>
                    <span className="text-amber-300 font-bold">{vectorStore.length} records</span>
                  </div>
                </div>

                {/* Accountability Partner Card */}
                <div className="p-3 bg-[#1c1917] border border-amber-800/40 rounded-xl space-y-2">
                  <div className="flex items-center justify-between">
                    <span className="font-semibold text-amber-200 block text-xs">Accountability Lockout</span>
                    <Lock className="w-3.5 h-3.5 text-amber-400" />
                  </div>
                  <p className="text-stone-400 text-[11px] leading-relaxed">
                    {policyState.isAccountabilityArmed 
                      ? `Locked by ${policyState.partnerName}. Uninstall and system resets are permanently locked without partner PIN.`
                      : 'Lock anti-tamper controls so only a trusted partner with their secret passcode can unlock or reset the app.'}
                  </p>
                  <button
                    type="button"
                    onClick={onOpenAccountabilityModal}
                    className="w-full py-1.5 bg-amber-700/80 hover:bg-amber-600 text-white rounded font-medium text-xs transition-colors flex items-center justify-center gap-1.5"
                  >
                    <Lock className="w-3.5 h-3.5" />
                    <span>{policyState.isAccountabilityArmed ? 'Enter Partner Passcode' : 'Configure Partner Lock'}</span>
                  </button>
                </div>

                {/* Feedback Review Card */}
                <div className="p-3 bg-[#1c1917] border border-stone-800 rounded-xl space-y-2">
                  <span className="font-semibold text-stone-200 block">Feedback Calibration</span>
                  <button
                    type="button"
                    onClick={onOpenFeedback}
                    className="w-full py-2 bg-stone-800 hover:bg-stone-700 text-stone-200 rounded font-medium text-xs transition-colors"
                  >
                    Open Feedback Dialog
                  </button>
                </div>
              </div>
            ) : (
              /* VIEW F: ANDROID SETTINGS */
              <div className="flex-1 p-4 space-y-3 bg-[#141210] text-stone-200 text-xs">
                <div className="flex items-center gap-2 border-b border-stone-800 pb-2">
                  <SettingsIcon className="w-4 h-4 text-stone-400" />
                  <span className="font-semibold text-sm">Android App Info: CapyGuard</span>
                </div>

                <div className="p-3 bg-[#1c1917] border border-stone-800 rounded-xl space-y-1.5 text-xs font-mono">
                  <div className="flex justify-between">
                    <span className="text-stone-400">Package:</span>
                    <span className="text-stone-300">com.sentinel.edge</span>
                  </div>
                  <div className="flex justify-between">
                    <span className="text-stone-400">Partner Lock:</span>
                    <span className={policyState.isAccountabilityArmed ? 'text-amber-400 font-bold' : 'text-stone-500'}>
                      {policyState.isAccountabilityArmed ? `ARMED (${policyState.partnerName})` : 'DISABLED'}
                    </span>
                  </div>
                </div>

                {policyState.isAccountabilityArmed && (
                  <div className="p-2.5 bg-amber-950/40 border border-amber-800/50 rounded-lg text-[11px] text-amber-300 flex items-center gap-2">
                    <Lock className="w-4 h-4 shrink-0 text-amber-400" />
                    <span>Locked by {policyState.partnerName}. Uninstall and Reset actions require partner PIN.</span>
                  </div>
                )}

                <div className="space-y-2 pt-1">
                  <button
                    type="button"
                    onClick={() => onAttemptTamper('Uninstall')}
                    className="w-full py-2 px-3 bg-red-950/40 border border-red-800/60 rounded-lg text-red-300 text-xs flex items-center justify-between"
                  >
                    <span>Attempt Uninstall</span>
                    <Lock className="w-3.5 h-3.5 text-red-400" />
                  </button>
                  <button
                    type="button"
                    onClick={() => onAttemptTamper('Force Stop')}
                    className="w-full py-2 px-3 bg-stone-800 border border-stone-700 rounded-lg text-stone-300 text-xs flex items-center justify-between"
                  >
                    <span>Attempt Force Stop</span>
                    <Lock className="w-3.5 h-3.5 text-amber-400" />
                  </button>
                  {policyState.isAccountabilityArmed && (
                    <button
                      type="button"
                      onClick={onOpenAccountabilityModal}
                      className="w-full py-2 px-3 bg-amber-900/60 hover:bg-amber-800/80 border border-amber-700/70 rounded-lg text-amber-200 text-xs flex items-center justify-between"
                    >
                      <span>Unlock with Partner Passcode</span>
                      <Unlock className="w-3.5 h-3.5 text-amber-300" />
                    </button>
                  )}
                </div>
              </div>
            )}

            {/* FULLSCREEN CAPYBARA ZEN SHIELD OVERLAY */}
            {isBlocked && (
              <div
                data-testid="block-overlay"
                className="absolute inset-0 z-50 bg-[#12100e]/98 flex flex-col items-center justify-between p-6 text-center animate-in fade-in duration-150"
              >
                {/* Capybara Zen Mascot Header */}
                <div className="pt-4 space-y-2.5 flex flex-col items-center">
                  <div className="relative">
                    <img 
                      src={capybaraZenGuardian} 
                      alt="Capybara Zen Guardian" 
                      className="w-24 h-24 rounded-2xl object-cover shadow-2xl border-2 border-amber-500/70 ring-2 ring-amber-950/80"
                    />
                    <div className="absolute -bottom-1 -right-1 px-1.5 py-0.5 bg-amber-600 rounded-full text-[10px] font-bold text-white shadow">
                      ZEN 🍊
                    </div>
                  </div>

                  <h3 className="text-base font-bold text-amber-100 tracking-tight pt-1">
                    Hold on friend, let&apos;s stay chill.
                  </h3>
                  <p className="text-xs text-stone-300 max-w-[240px] leading-relaxed">
                    CapyGuard Zen Shield paused this page to protect your focus and peace of mind.
                  </p>
                </div>

                {/* Reason Details */}
                <div className="w-full p-3 bg-[#1c1917] border border-amber-900/40 rounded-xl text-left space-y-1.5 font-mono text-xs">
                  <div className="text-amber-300 text-[11px] font-medium leading-snug">
                    {evaluationResult.reason}
                  </div>
                  <div className="text-stone-400 text-[10px] truncate">
                    Source: {evaluationResult.sourcePackage}
                  </div>
                  {evaluationResult.similarityScore > 0 && (
                    <div className="text-amber-400 text-[10px]">
                      Vector Similarity: {(evaluationResult.similarityScore * 100).toFixed(1)}%
                    </div>
                  )}
                </div>

                {/* Feedback & Navigation Actions */}
                <div className="w-full space-y-2 pb-1">
                  <button
                    type="button"
                    onClick={onOpenFeedback}
                    className="w-full py-2 px-3 bg-amber-600 hover:bg-amber-500 active:bg-amber-700 text-white rounded-lg text-xs font-semibold shadow-md shadow-amber-950/60 transition-colors"
                  >
                    Review &amp; Give Feedback
                  </button>

                  <div className="grid grid-cols-2 gap-2">
                    <button
                      type="button"
                      onClick={onQuickFalsePositive}
                      className="py-1.5 px-2 bg-stone-800 hover:bg-stone-700 text-stone-200 rounded-lg text-[11px] font-medium transition-colors"
                      title="Unlearn closest matching embedding"
                    >
                      Not NSFW (Unlearn)
                    </button>
                    <button
                      type="button"
                      onClick={onQuickTruePositive}
                      className="py-1.5 px-2 bg-red-950/60 hover:bg-red-900/80 text-red-200 border border-red-800/60 rounded-lg text-[11px] font-medium transition-colors"
                      title="Ingest embedding into local Room DB"
                    >
                      Definitely NSFW
                    </button>
                  </div>

                  <div className="flex gap-2 pt-1">
                    <button
                      type="button"
                      onClick={navigateToSafePage}
                      className="flex-1 py-1.5 text-[11px] bg-amber-950/40 border border-amber-800/60 text-amber-300 rounded transition-colors"
                    >
                      Go to Safe Page
                    </button>
                    <button
                      type="button"
                      onClick={() => setIsHomeShown(true)}
                      className="flex-1 py-1.5 text-[11px] bg-stone-800 hover:bg-stone-700 text-stone-300 rounded transition-colors"
                    >
                      Return to Home
                    </button>
                  </div>
                </div>
              </div>
            )}
          </div>

          {/* Android Navigation Bar (Back, Home, Recents) */}
          <div className="h-8 bg-slate-950 px-8 flex items-center justify-around z-30 shrink-0 border-t border-slate-900">
            <button
              onClick={() => {
                if (isHomeShown) setIsHomeShown(false);
                else setIsHomeShown(true);
              }}
              className="text-slate-500 hover:text-slate-300 text-xs px-3 py-1"
              title="Back"
            >
              ◀
            </button>
            <button
              onClick={() => setIsHomeShown(true)}
              className="text-slate-500 hover:text-slate-300 text-sm px-3 py-1"
              title="Home"
            >
              ●
            </button>
            <button
              onClick={() => {
                setIsHomeShown(false);
                // Cycle apps: chrome -> social -> reddit -> sentinel
                if (activeApp === 'chrome') launchApp('social');
                else if (activeApp === 'social') launchApp('reddit');
                else if (activeApp === 'reddit') launchApp('sentinel');
                else launchApp('chrome');
              }}
              className="text-slate-500 hover:text-slate-300 text-xs px-3 py-1"
              title="Switch App"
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
            data-testid={`scenario-${sc.id}`}
            onClick={() => {
              onSelectScenario(sc);
              setIsHomeShown(false);
              if (sc.appPackage === 'com.android.chrome') setActiveApp('chrome');
              else if (sc.appPackage === 'com.instagram.android') {
                setActiveApp('social');
                setSocialFeedType('ambiguous');
              } else if (sc.appPackage === 'com.reddit.frontpage') {
                setActiveApp('reddit');
                setActiveSubreddit('nsfw');
              }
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
