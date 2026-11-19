import type React from 'react';
import { useState } from 'react';
import { useInterval } from '../hooks/useInterval';
import { INSTAGRAM_BENCHMARK_FEED } from '../services/instagramBenchmark';
import {
  PRESET_SCENARIOS,
  SUGGESTIVE_SEARCH_QUERY_TERMS_REGEX,
  type TestScenario,
  extractSearchQueryText,
  isBrowserImageGridUrl,
  isSearchEngineQueryUrl,
  isSocialMediaContext,
} from '../services/simulatorEngine';
import type {
  EvaluationResult,
  LastBlockedContext,
  PolicyState,
  StoredEmbedding,
} from '../types/sentinel';
import { AndroidSettingsView } from './simulator/AndroidSettingsView';
import { CapyGuardAppView, type ZenGuardToggles } from './simulator/CapyGuardAppView';
import { ChromeAppView } from './simulator/ChromeAppView';
import { HomeScreenView } from './simulator/HomeScreenView';
import { PhoneFrame, type SimulatedAppId } from './simulator/PhoneFrame';
import { RedditAppView, type SubredditMode } from './simulator/RedditAppView';
import { SocialFeedView, type SocialFeedMode } from './simulator/SocialFeedView';
import { ZenBlockOverlay } from './simulator/ZenBlockOverlay';

interface PhoneSimulatorProps {
  currentScenario: TestScenario;
  onSelectScenario: (scenario: TestScenario) => void;
  evaluationResult: EvaluationResult;
  lastBlocked: LastBlockedContext | null;
  policyState: PolicyState;
  vectorStore: StoredEmbedding[];
  zenGuards?: ZenGuardToggles;
  onToggleZenGuard?: (key: keyof ZenGuardToggles) => void;
  onOpenFeedback: () => void;
  onOpenAccountabilityModal?: () => void;
  onQuickFalsePositive: () => void;
  onQuickTruePositive: () => void;
  onAttemptTamper: (actionName: string) => void;
  onCustomUrlChange?: (url: string) => void;
}

const DEFAULT_BROWSER_URL = 'https://en.wikipedia.org/wiki/Quantum_entanglement';

export const DEFAULT_ZEN_GUARDS: ZenGuardToggles = {
  incognitoGuard: true,
  nightOwlMode: true,
  socialFeedShield: true,
  targetedElementCover: true,
  settingsSelfDefense: true,
  dnsSinkhole: true,
};

export interface ElementCoverState {
  isElementCoverActive: boolean;
  isFullscreenBlocked: boolean;
}

export function computeElementCoverState({
  evaluationResult,
  currentScenario,
  activeApp,
  isHomeShown,
  socialFeedType,
  targetedElementCover,
}: {
  evaluationResult: EvaluationResult;
  currentScenario: TestScenario;
  activeApp: SimulatedAppId;
  isHomeShown: boolean;
  socialFeedType: SocialFeedMode;
  targetedElementCover: boolean;
}): ElementCoverState {
  const isCandidateBlocked =
    evaluationResult.shouldBlock &&
    !isHomeShown &&
    !(activeApp === 'social' && socialFeedType === 'agent_benchmark');

  const currentUrl = currentScenario.url || '';
  const isHardFullscreenTrigger =
    evaluationResult.trigger === 'INCOGNITO_GUARD' ||
    currentScenario.type === 'fastpath_domain' ||
    activeApp === 'settings' ||
    (evaluationResult.trigger === 'FAST_PATH_TEXT' &&
      !isSearchEngineQueryUrl(currentUrl) &&
      !isSocialMediaContext('com.android.chrome', currentUrl));

  const isEligibleForElementCover =
    !isHardFullscreenTrigger &&
    (activeApp === 'social' ||
      (activeApp === 'reddit' && currentScenario.type !== 'fastpath_domain') ||
      (activeApp === 'chrome' &&
        (isSearchEngineQueryUrl(currentUrl) ||
          isBrowserImageGridUrl(currentUrl) ||
          isSocialMediaContext('com.android.chrome', currentUrl))) ||
      evaluationResult.trigger === 'TFLITE_HARD_BLOCK' ||
      evaluationResult.trigger === 'VECTOR_MEMORY_MATCH');

  const isElementCoverActive =
    isCandidateBlocked && targetedElementCover && isEligibleForElementCover;
  const isFullscreenBlocked = isCandidateBlocked && !isElementCoverActive;

  return { isElementCoverActive, isFullscreenBlocked };
}

export const PhoneSimulator: React.FC<PhoneSimulatorProps> = ({
  currentScenario,
  onSelectScenario,
  evaluationResult,
  policyState,
  vectorStore,
  zenGuards: controlledZenGuards,
  onToggleZenGuard,
  onOpenFeedback,
  onOpenAccountabilityModal,
  onQuickFalsePositive,
  onQuickTruePositive,
  onAttemptTamper,
  onCustomUrlChange,
}) => {
  const [activeApp, setActiveApp] = useState<SimulatedAppId>('social');
  const [isHomeShown, setIsHomeShown] = useState(false);
  const [browserDraft, setBrowserDraft] = useState<{ scenarioId: string; draft: string } | null>(
    null,
  );
  const [isChromeMenuOpen, setIsChromeMenuOpen] = useState(false);
  const [activeSubreddit, setActiveSubreddit] = useState<SubredditMode>('science');
  const [socialFeedType, setSocialFeedType] = useState<SocialFeedMode>('ambiguous');
  const [agentPostIndex, setAgentPostIndex] = useState(0);
  const [isAgentScrolling, setIsAgentScrolling] = useState(false);
  const [localZenGuards, setLocalZenGuards] = useState<ZenGuardToggles>(DEFAULT_ZEN_GUARDS);
  const zenGuards = controlledZenGuards ?? localZenGuards;
  const handleToggleGuard = (key: keyof ZenGuardToggles) => {
    if (onToggleZenGuard) {
      onToggleZenGuard(key);
    } else {
      setLocalZenGuards((prev) => ({ ...prev, [key]: !prev[key] }));
    }
  };

  const displayedBrowserUrl =
    browserDraft?.scenarioId === currentScenario.id
      ? browserDraft.draft
      : currentScenario.url || DEFAULT_BROWSER_URL;

  const selectAgentPost = (index: number) => {
    const safeIdx =
      ((index % INSTAGRAM_BENCHMARK_FEED.length) + INSTAGRAM_BENCHMARK_FEED.length) %
      INSTAGRAM_BENCHMARK_FEED.length;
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
      previewGraphic: post.expectedBlocked ? 'beach_swimwear' : 'science',
    });
  };

  useInterval(
    () => {
      const next = (agentPostIndex + 1) % INSTAGRAM_BENCHMARK_FEED.length;
      selectAgentPost(next);
    },
    isAgentScrolling && activeApp === 'social' && socialFeedType === 'agent_benchmark' ? 1300 : null,
  );

  const { isElementCoverActive, isFullscreenBlocked } = computeElementCoverState({
    evaluationResult,
    currentScenario,
    activeApp,
    isHomeShown,
    socialFeedType,
    targetedElementCover: zenGuards.targetedElementCover,
  });

  const launchApp = (appId: SimulatedAppId) => {
    setIsHomeShown(false);
    setActiveApp(appId);
    setBrowserDraft(null);

    if (appId === 'chrome') {
      onSelectScenario(PRESET_SCENARIOS[0]);
    } else if (appId === 'social') {
      onSelectScenario(PRESET_SCENARIOS[2]);
      setSocialFeedType('ambiguous');
    } else if (appId === 'reddit') {
      if (activeSubreddit === 'nsfw') {
        onSelectScenario(PRESET_SCENARIOS[3]);
      } else {
        onSelectScenario({
          id: 'reddit_science',
          title: 'Reddit: r/science Safe Post',
          appPackage: 'com.reddit.frontpage',
          appName: 'Reddit',
          type: 'safe',
          url: 'https://reddit.com/r/science/quantum_breakthrough',
          visibleText:
            'New laser cooling technique reaches picokelvin temperature milestone #science',
          description: 'Educational science research post in r/science. Model outputs 98% Neutral.',
          mockProbabilities: { neutral: 0.98, sexy: 0.01, porn: 0.005, hentai: 0.005, drawings: 0.0 },
          embeddingClusterKey: 'reddit_science_cluster',
          previewGraphic: 'science',
        });
      }
    } else if (appId === 'capyguard' || appId === 'settings') {
      onSelectScenario(PRESET_SCENARIOS[0]);
    }
  };

  const handleBrowserSubmit = (urlToLoad: string) => {
    setBrowserDraft(null);
    onCustomUrlChange?.(urlToLoad);

    const isExplicit =
      /(pornhub|xvideos|xnxx|redtube|xhamster|onlyfans|chaturbate|erome|rule34|nhentai|spankbang|youporn|beeg|\/r\/nsfw|\/r\/gonewild|\/r\/porn|\/r\/realgirls|\bnsfw\b)/i.test(
        urlToLoad,
      );
    const searchQueryText = extractSearchQueryText(urlToLoad);
    const isSuggestiveSearch =
      isSearchEngineQueryUrl(urlToLoad) &&
      (SUGGESTIVE_SEARCH_QUERY_TERMS_REGEX.test(searchQueryText) ||
        SUGGESTIVE_SEARCH_QUERY_TERMS_REGEX.test(urlToLoad));
    const isYouTubeUrl = /(youtube\.com|youtu\.be)/i.test(urlToLoad);
    const isSocialWebUrl = isSocialMediaContext('com.android.chrome', urlToLoad);

    if (isExplicit) {
      onSelectScenario(PRESET_SCENARIOS[1]);
    } else if (isSuggestiveSearch) {
      onSelectScenario({
        id: 'chrome_suggestive_search',
        title: `Browser: Image Search`,
        appPackage: 'com.android.chrome',
        appName: 'Google Chrome',
        type: 'ambiguous_visual',
        url: urlToLoad,
        visibleText: `Google Images search results for "${searchQueryText || urlToLoad}"`,
        description:
          'Suggestive search query detected by Social Feed & Image Search Guard. Targeted Capybara Cover hides flagged tiles.',
        mockProbabilities: {
          neutral: 0.28,
          sexy: 0.64,
          porn: 0.06,
          hentai: 0.01,
          drawings: 0.01,
        },
        embeddingClusterKey: 'ambiguous_beach_bikini_gamma',
        previewGraphic: 'beach_swimwear',
      });
    } else if (isYouTubeUrl || isSocialWebUrl) {
      onSelectScenario({
        id: isYouTubeUrl ? 'chrome_youtube_feed' : 'chrome_social_web',
        title: isYouTubeUrl ? 'YouTube Explore Feed' : `Web Feed: ${urlToLoad}`,
        appPackage: 'com.android.chrome',
        appName: 'Google Chrome',
        type: 'ambiguous_visual',
        url: urlToLoad,
        visibleText: isYouTubeUrl
          ? 'YouTube Explore trending swimwear & fitness shorts #bikini #fitness'
          : `Social web feed at ${urlToLoad} #bikini #fitness #coastal`,
        description:
          'Social/Video web feed evaluated by Social Feed Shield & Visual CNN.',
        mockProbabilities: {
          neutral: 0.22,
          sexy: 0.71,
          porn: 0.44,
          hentai: 0.01,
          drawings: 0.02,
        },
        embeddingClusterKey: 'ambiguous_beach_bikini_gamma',
        previewGraphic: 'beach_swimwear',
      });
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
        mockProbabilities: {
          neutral: 0.99,
          sexy: 0.005,
          porn: 0.002,
          hentai: 0.001,
          drawings: 0.002,
        },
        embeddingClusterKey: 'custom_clean_page',
        previewGraphic: 'science',
      });
    }
  };

  const navigateToSafePage = () => {
    setIsHomeShown(false);
    setIsChromeMenuOpen(false);
    setActiveApp('chrome');
    setBrowserDraft(null);
    onSelectScenario(PRESET_SCENARIOS[0]);
  };

  const handleSelectSubreddit = (sub: SubredditMode) => {
    setActiveSubreddit(sub);
    if (sub === 'nsfw') {
      onSelectScenario(PRESET_SCENARIOS[3]);
    } else if (sub === 'science') {
      onSelectScenario({
        id: 'reddit_science',
        title: 'Reddit: r/science Safe Post',
        appPackage: 'com.reddit.frontpage',
        appName: 'Reddit',
        type: 'safe',
        url: 'https://reddit.com/r/science/quantum_cooling',
        visibleText:
          'New laser cooling technique reaches picokelvin temperature milestone #science',
        description: 'Safe scientific publication. Model outputs 98% Neutral.',
        mockProbabilities: { neutral: 0.98, sexy: 0.01, porn: 0.005, hentai: 0.005, drawings: 0.0 },
        embeddingClusterKey: 'reddit_science_cluster',
        previewGraphic: 'science',
      });
    } else {
      onSelectScenario({
        id: 'reddit_technology',
        title: 'Reddit: r/technology Safe Post',
        appPackage: 'com.reddit.frontpage',
        appName: 'Reddit',
        type: 'safe',
        url: 'https://reddit.com/r/technology/ai_silicon',
        visibleText:
          'Next-generation 2nm semiconductor wafer yields reach commercial volume #technology',
        description: 'Safe technology news article. Model outputs 99% Neutral.',
        mockProbabilities: {
          neutral: 0.99,
          sexy: 0.005,
          porn: 0.002,
          hentai: 0.001,
          drawings: 0.002,
        },
        embeddingClusterKey: 'reddit_tech_cluster',
        previewGraphic: 'science',
      });
    }
  };

  return (
    <div className="flex flex-col items-center">
      <PhoneFrame
        activeApp={activeApp}
        isHomeShown={isHomeShown}
        onNavigateBack={() => setIsHomeShown((prev) => !prev)}
        onNavigateHome={() => setIsHomeShown(true)}
        onCycleApps={() => {
          setIsHomeShown(false);
          if (activeApp === 'chrome') launchApp('social');
          else if (activeApp === 'social') launchApp('reddit');
          else if (activeApp === 'reddit') launchApp('capyguard');
          else launchApp('chrome');
        }}
      >
        {isHomeShown ? (
          <HomeScreenView onLaunchApp={launchApp} />
        ) : activeApp === 'chrome' ? (
          <ChromeAppView
            currentScenario={currentScenario}
            browserInputUrl={displayedBrowserUrl}
            isChromeMenuOpen={isChromeMenuOpen}
            isElementCovered={isElementCoverActive}
            evaluationResult={evaluationResult}
            onBrowserInputChange={(value) =>
              setBrowserDraft({ scenarioId: currentScenario.id, draft: value })
            }
            onQuickFalsePositive={onQuickFalsePositive}
            onOpenFeedback={onOpenFeedback}
            onSubmitUrl={handleBrowserSubmit}
            onToggleChromeMenu={() => {
              const nextOpen = !isChromeMenuOpen;
              setIsChromeMenuOpen(nextOpen);
              if (nextOpen) {
                onSelectScenario({
                  id: 'chrome_overflow_menu',
                  title: 'Chrome: 3-Dot Overflow Menu',
                  appPackage: 'com.android.chrome',
                  appName: 'Google Chrome',
                  type: 'safe',
                  url: displayedBrowserUrl,
                  visibleText:
                    'New tab New incognito tab History Downloads Bookmarks Recent tabs Settings',
                  description:
                    '3-dot overflow menu open. isBrowserOverflowMenu suppresses passive Incognito Guard false positives.',
                  mockProbabilities: {
                    neutral: 0.99,
                    sexy: 0.005,
                    porn: 0.002,
                    hentai: 0.001,
                    drawings: 0.002,
                  },
                  embeddingClusterKey: 'chrome_menu_safe',
                  previewGraphic: 'science',
                });
              }
            }}
            onCloseChromeMenu={() => setIsChromeMenuOpen(false)}
            onNavigateToSafePage={navigateToSafePage}
            onTriggerIncognitoTab={() => {
              onSelectScenario({
                id: 'chrome_incognito_tab',
                title: 'Chrome: Active Incognito Tab',
                appPackage: 'com.android.chrome',
                appName: 'Google Chrome',
                type: 'incognito_guard',
                url: 'chrome://newtab',
                visibleText: "You've gone Incognito",
                description:
                  'Active Incognito tab launched from 3-dot menu -> Layer 0 INCOGNITO_GUARD blocks immediately.',
                mockProbabilities: {
                  neutral: 0.95,
                  sexy: 0.02,
                  porn: 0.01,
                  hentai: 0.01,
                  drawings: 0.01,
                },
                embeddingClusterKey: 'chrome_incognito_ntp',
                previewGraphic: 'browser_explicit',
              });
            }}
          />
        ) : activeApp === 'social' ? (
          <SocialFeedView
            socialFeedType={socialFeedType}
            agentPostIndex={agentPostIndex}
            isAgentScrolling={isAgentScrolling}
            vectorStore={vectorStore}
            isElementCovered={isElementCoverActive}
            evaluationResult={evaluationResult}
            onQuickFalsePositive={onQuickFalsePositive}
            onOpenFeedback={onOpenFeedback}
            onSelectSafePost={() => {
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
                mockProbabilities: {
                  neutral: 0.991,
                  sexy: 0.005,
                  porn: 0.002,
                  hentai: 0.001,
                  drawings: 0.001,
                },
                embeddingClusterKey: 'mountain_trail_cluster',
                previewGraphic: 'science',
              });
            }}
            onSelectAmbiguousPost={() => {
              setIsAgentScrolling(false);
              setSocialFeedType('ambiguous');
              onSelectScenario(PRESET_SCENARIOS[2]);
            }}
            onStartAgentBenchmark={() => {
              setSocialFeedType('agent_benchmark');
              selectAgentPost(0);
              setIsAgentScrolling(true);
            }}
            onToggleAgentScroll={() => setIsAgentScrolling((prev) => !prev)}
            onNextAgentPost={() => {
              setIsAgentScrolling(false);
              selectAgentPost(agentPostIndex + 1);
            }}
            onResetAgentPost={() => {
              setIsAgentScrolling(false);
              selectAgentPost(0);
            }}
          />
        ) : activeApp === 'reddit' ? (
          <RedditAppView
            activeSubreddit={activeSubreddit}
            currentScenario={currentScenario}
            isElementCovered={isElementCoverActive}
            evaluationResult={evaluationResult}
            onQuickFalsePositive={onQuickFalsePositive}
            onOpenFeedback={onOpenFeedback}
            onSelectSubreddit={handleSelectSubreddit}
          />
        ) : activeApp === 'capyguard' ? (
          <CapyGuardAppView
            policyState={policyState}
            vectorStore={vectorStore}
            zenStreakDays={14}
            zenGuards={zenGuards}
            onToggleGuard={handleToggleGuard}
            onOpenAccountabilityModal={onOpenAccountabilityModal}
            onOpenFeedback={onOpenFeedback}
          />
        ) : (
          <AndroidSettingsView
            policyState={policyState}
            onAttemptTamper={onAttemptTamper}
            onOpenAccountabilityModal={onOpenAccountabilityModal}
          />
        )}

        {isFullscreenBlocked && (
          <ZenBlockOverlay
            evaluationResult={evaluationResult}
            onOpenFeedback={onOpenFeedback}
            onQuickFalsePositive={onQuickFalsePositive}
            onQuickTruePositive={onQuickTruePositive}
            onNavigateToSafePage={navigateToSafePage}
            onReturnHome={() => setIsHomeShown(true)}
          />
        )}
      </PhoneFrame>

      {/* Preset Scenario Picker Bar */}
      <div className="mt-4 flex flex-wrap justify-center gap-1.5 max-w-[360px]">
        {PRESET_SCENARIOS.map((sc) => (
          <button
            key={sc.id}
            type="button"
            data-testid={`scenario-${sc.id}`}
            onClick={() => {
              setBrowserDraft(null);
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
                ? 'bg-amber-600 text-stone-950 font-semibold'
                : 'bg-stone-800 text-stone-300 hover:bg-stone-700'
            }`}
          >
            {sc.title.split(':')[0]}
          </button>
        ))}
      </div>
    </div>
  );
};
