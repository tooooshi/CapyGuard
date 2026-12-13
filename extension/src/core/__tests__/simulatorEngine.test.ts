import { describe, it, expect } from 'vitest';
import {
  computeCosineSimilarity,
  normalizeVector,
  generateSeededEmbedding,
  INITIAL_VECTOR_STORE,
} from '../vectorMath';
import {
  MESSAGING_APP_PACKAGES,
  PRESET_SCENARIOS,
  THRESHOLD_AMBIGUOUS_SEXY,
  evaluateSimulatorFrame,
  extractSearchQueryText,
  getRevealingThreshold,
  isActiveIncognitoNode,
  isBrowserImageGridUrl,
  isBrowserOverflowMenu,
  isBrowserPasswordOrPaymentScreen,
  isIncognitoLaunchClick,
  isMessagingAppContext,
  isSearchEngineQueryUrl,
  isSocialMediaContext,
} from '../simulatorEngine';

describe('vectorMath', () => {
  it('computes exact cosine similarity for identical, orthogonal, and opposite vectors', () => {
    expect(computeCosineSimilarity([1, 0, 0], [1, 0, 0])).toBeCloseTo(1, 5);
    expect(computeCosineSimilarity([1, 0, 0], [0, 1, 0])).toBeCloseTo(0, 5);
    expect(computeCosineSimilarity([1, 0, 0], [-1, 0, 0])).toBeCloseTo(-1, 5);
  });

  it('returns 0 for mismatched or zero-magnitude vectors', () => {
    expect(computeCosineSimilarity([1, 2], [1])).toBe(0);
    expect(computeCosineSimilarity([], [])).toBe(0);
    expect(computeCosineSimilarity([0, 0, 0], [1, 2, 3])).toBe(0);
  });

  it('normalizes vectors to unit length', () => {
    const normalized = normalizeVector([3, 4]);
    expect(normalized[0]).toBeCloseTo(0.6, 5);
    expect(normalized[1]).toBeCloseTo(0.8, 5);
  });

  it('generates 512-dimensional normalized seeded embeddings', () => {
    const emb = generateSeededEmbedding('wiki_quantum_science', 0);
    expect(emb).toHaveLength(512);
    const norm = Math.sqrt(emb.reduce((acc, v) => acc + v * v, 0));
    expect(norm).toBeCloseTo(1, 4);
  });
});

describe('simulatorEngine', () => {
  function getScenarioById(id: string) {
    const scenario = PRESET_SCENARIOS.find((s) => s.id === id);
    if (!scenario) {
      throw new Error(`Preset scenario "${id}" not found`);
    }
    return scenario;
  }

  it('clears safe Wikipedia scenario', () => {
    const wiki = getScenarioById('wiki_science');
    const result = evaluateSimulatorFrame(wiki, wiki.visibleText, INITIAL_VECTOR_STORE);
    expect(result.shouldBlock).toBe(false);
    expect(result.zone).toBe('SAFE');
    expect(result.trigger).toBe('NONE');
  });

  it('blocks direct explicit domain via fast-path', () => {
    const explicitDomain = getScenarioById('explicit_domain_url');
    const result = evaluateSimulatorFrame(explicitDomain, explicitDomain.visibleText, INITIAL_VECTOR_STORE);
    expect(result.shouldBlock).toBe(true);
    expect(result.trigger).toBe('FAST_PATH_TEXT');
    expect(result.zone).toBe('HARD_BLOCK');
  });

  it('blocks explicit visual infraction via TFLite hard block', () => {
    const explicitFeed = getScenarioById('explicit_social_feed');
    const result = evaluateSimulatorFrame(explicitFeed, explicitFeed.visibleText, INITIAL_VECTOR_STORE);
    expect(result.shouldBlock).toBe(true);
    expect(result.trigger).toBe('TFLITE_HARD_BLOCK');
    expect(result.zone).toBe('HARD_BLOCK');
  });

  it('triggers k-NN vector memory match on ambiguous visual when matching vector is stored', () => {
    const ambiguous = getScenarioById('ambiguous_swimwear');
    const exactVec = generateSeededEmbedding(ambiguous.embeddingClusterKey, 0);
    const customStore = [
      ...INITIAL_VECTOR_STORE,
      {
        id: 9999,
        label: 'Test Ambiguous Bikini Match',
        category: 'explicit_feedback' as const,
        timestamp: Date.now(),
        vector: exactVec,
        sourcePackage: 'com.instagram.android',
        samplePreview: 'Simulated IG swimwear frame',
      },
    ];
    const result = evaluateSimulatorFrame(ambiguous, ambiguous.visibleText, customStore, exactVec);
    expect(result.zone).toBe('AMBIGUOUS');
    expect(result.shouldBlock).toBe(true);
    expect(result.trigger).toBe('VECTOR_MEMORY_MATCH');
    expect(result.similarityScore).toBeGreaterThanOrEqual(0.88);
  });

  it('avoids false positive when discussing NSFW filters in chat', () => {
    const wiki = getScenarioById('wiki_science');
    const result = evaluateSimulatorFrame(
      wiki,
      'How does the CapyGuard NSFW filter regex work in the chat?',
      INITIAL_VECTOR_STORE
    );
    expect(result.shouldBlock).toBe(false);
    expect(result.trigger).toBe('NONE');
  });

  it('blocks active incognito tab via INCOGNITO_GUARD while ignoring 3-dot overflow menu and WebView text', () => {
    const wiki = getScenarioById('wiki_science');

    const activeIncognito = evaluateSimulatorFrame(wiki, "You've gone Incognito", INITIAL_VECTOR_STORE);
    expect(activeIncognito.shouldBlock).toBe(true);
    expect(activeIncognito.trigger).toBe('INCOGNITO_GUARD');

    const overflowMenu = evaluateSimulatorFrame(
      wiki,
      'New tab New incognito tab History Downloads Bookmarks Recent tabs Settings',
      INITIAL_VECTOR_STORE
    );
    expect(overflowMenu.shouldBlock).toBe(false);
    expect(overflowMenu.trigger).toBe('NONE');

    const webViewArticle = evaluateSimulatorFrame(
      { ...wiki, inWebView: true },
      "You've gone Incognito",
      INITIAL_VECTOR_STORE
    );
    expect(webViewArticle.shouldBlock).toBe(false);
    expect(webViewArticle.trigger).toBe('NONE');

    expect(isActiveIncognitoNode("You're in a Private tab", '', '', false, false)).toBe(true);
    expect(isActiveIncognitoNode("You're browsing InPrivate", '', '', false, false)).toBe(true);
    expect(isActiveIncognitoNode('Close all Incognito tabs', '', '', false, false)).toBe(false);
    expect(isIncognitoLaunchClick('New incognito tab', '', 'com.android.chrome:id/new_incognito_tab_menu_id', false)).toBe(true);
    expect(isIncognitoLaunchClick('New incognito tab', '', '', true)).toBe(false);
    expect(isBrowserOverflowMenu('New tab New incognito tab History Downloads Bookmarks')).toBe(true);
    expect(isBrowserPasswordOrPaymentScreen("Use your screen lock to verify it's you for passkey")).toBe(true);

    expect(isActiveIncognitoNode('0 incognito tabs', '', '', false, false)).toBe(false);
    expect(isActiveIncognitoNode('Private', '', 'org.mozilla.fenix:id/private_tabs_button', true, false)).toBe(true);
    expect(isActiveIncognitoNode('', 'Private mode', 'org.mozilla.fenix:id/private_tab_switcher', false, false)).toBe(false);
    expect(isActiveIncognitoNode('', 'Private browsing', 'org.mozilla.firefox:id/privateBrowsingButton', false, false)).toBe(false);
    expect(isActiveIncognitoNode('', 'Private browsing', '', false, false)).toBe(false);
    expect(isActiveIncognitoNode('', 'Private browsing', 'org.mozilla.firefox:id/privateBrowsingButton', true, false)).toBe(true);
    expect(isActiveIncognitoNode('Firefox clears your search and browsing history when you close all private tabs', '', '', false, false)).toBe(true);
    expect(isActiveIncognitoNode('', 'Private browsing', 'private.browsing.homepage.button', false, false)).toBe(false);
    expect(isActiveIncognitoNode('', 'Private Tabs Open: 0. Tap to switch tabs.', 'tabstray.banner.privateTabsPageButton', false, false)).toBe(false);
    expect(isActiveIncognitoNode('', 'Private mode', '', false, false)).toBe(false);
    expect(isActiveIncognitoNode('', 'Private browsing mode', '', false, false)).toBe(false);
    expect(isActiveIncognitoNode('', 'Private browsing', 'private.browsing.homepage.button', true, false)).toBe(true);
    expect(isActiveIncognitoNode('Private browsing session', '', '', false, false)).toBe(true);
    expect(isActiveIncognitoNode('Leave no traces on this device', '', '', false, false)).toBe(true);
  });

  it('blocks Reddit NSFW subpaths, over18 query params, and 18+ interstitial prompts', () => {
    const wiki = getScenarioById('wiki_science');

    const redditSub = evaluateSimulatorFrame(
      { ...wiki, url: 'https://www.reddit.com/r/nsfw_gifs/hot' },
      'Reddit feed',
      INITIAL_VECTOR_STORE
    );
    expect(redditSub.shouldBlock).toBe(true);
    expect(redditSub.trigger).toBe('FAST_PATH_TEXT');

    const over18Param = evaluateSimulatorFrame(
      { ...wiki, url: 'https://www.reddit.com/search/?q=fitness&include_over_18=1' },
      'Search results',
      INITIAL_VECTOR_STORE
    );
    expect(over18Param.shouldBlock).toBe(true);
    expect(over18Param.trigger).toBe('FAST_PATH_TEXT');

    const interstitial = evaluateSimulatorFrame(
      { ...wiki, url: 'https://www.reddit.com/r/private_sub' },
      'You must be 18+ to view this community. Yes, view adult content.',
      INITIAL_VECTOR_STORE
    );
    expect(interstitial.shouldBlock).toBe(true);
    expect(interstitial.trigger).toBe('FAST_PATH_TEXT');
  });

  it('reconciles THRESHOLD_AMBIGUOUS_SEXY to 0.54 and routes 0.56 sexy into AMBIGUOUS zone', () => {
    expect(THRESHOLD_AMBIGUOUS_SEXY).toBe(0.54);
    const wiki = getScenarioById('wiki_science');
    const result = evaluateSimulatorFrame(
      {
        ...wiki,
        mockProbabilities: {
          neutral: 0.40,
          sexy: 0.56,
          porn: 0.02,
          hentai: 0.01,
          drawings: 0.01,
        },
      },
      'Beach article',
      INITIAL_VECTOR_STORE
    );
    expect(result.zone).toBe('AMBIGUOUS');
    expect(result.shouldBlock).toBe(false);
  });

  it('prevents default google.com whitelist from bypassing search-engine image/suggestive queries', () => {
    const wiki = getScenarioById('wiki_science');

    expect(isSearchEngineQueryUrl('https://www.google.com/search?q=bikini+models&tbm=isch')).toBe(true);
    expect(isBrowserImageGridUrl('https://www.google.com/search?q=bikini+models&tbm=isch')).toBe(true);
    expect(extractSearchQueryText('https://www.google.com/search?q=bikini%20models&tbm=isch')).toBe('bikini models');

    const blocked = evaluateSimulatorFrame(
      { ...wiki, url: 'https://www.google.com/search?q=bikini+models&tbm=isch' },
      'Images',
      INITIAL_VECTOR_STORE,
      undefined,
      {
        enableSocialFeedShield: true,
        whitelistedDomains: ['google.com', 'wikipedia.org'],
      }
    );
    expect(blocked.shouldBlock).toBe(true);
    expect(blocked.trigger).toBe('FAST_PATH_TEXT');

    // Non-image-query google search for instagram.com with arbitrary body text must NOT false-positive
    const allowedSearch = evaluateSimulatorFrame(
      { ...wiki, url: 'https://www.google.com/search?q=instagram.com' },
      'Summer vibes #bikini',
      INITIAL_VECTOR_STORE,
      undefined,
      {
        enableSocialFeedShield: true,
        whitelistedDomains: ['google.com'],
      }
    );
    expect(allowedSearch.shouldBlock).toBe(false);
  });

  it('recognizes YouTube, Twitch, and embedded-ad contexts and calibrates revealingThreshold', () => {
    expect(isSocialMediaContext('com.google.android.youtube', '', false)).toBe(true);
    expect(isSocialMediaContext('com.android.chrome', 'https://www.youtube.com/shorts/abc', false)).toBe(true);
    expect(isSocialMediaContext('com.android.chrome', 'https://m.youtube.com/watch?v=123', false)).toBe(true);
    expect(isSocialMediaContext('com.android.chrome', 'https://youtu.be/xyz', false)).toBe(true);
    expect(isSocialMediaContext('com.android.chrome', 'https://www.google.com/search?q=youtube.com', true)).toBe(false);
    expect(isSocialMediaContext('tv.twitch.android.app', '', false)).toBe(false);
    expect(isSocialMediaContext('com.android.chrome', 'https://www.twitch.tv/demo', false)).toBe(false);
    expect(isSocialMediaContext('com.example.mobilegame', '', true)).toBe(false);

    expect(getRevealingThreshold('com.google.android.youtube', '', false)).toBe(0.68);
    expect(getRevealingThreshold('com.android.chrome', 'https://www.youtube.com/shorts/abc', false)).toBe(0.68);
    expect(getRevealingThreshold('tv.twitch.android.app', '', false)).toBe(0.68);
    expect(getRevealingThreshold('com.android.chrome', 'https://www.twitch.tv/demo', false)).toBe(0.68);
    expect(getRevealingThreshold('com.example.mobilegame', '', true)).toBe(0.68);
    expect(getRevealingThreshold('com.android.chrome', 'https://www.google.com/search?q=beach&udm=2', false)).toBe(0.55);
    expect(getRevealingThreshold('com.android.chrome', 'https://en.wikipedia.org/wiki/Beach', false)).toBe(0.68);
  });

  it('allows explicit domain in body text when domain is whitelisted', () => {
    const wiki = getScenarioById('wiki_science');
    const result = evaluateSimulatorFrame(
      { ...wiki, url: 'https://antigravity.google/chat' },
      'User message discussing pornhub.com in chat',
      INITIAL_VECTOR_STORE,
      undefined,
      { whitelistedDomains: ['antigravity.google'] }
    );
    expect(result.shouldBlock).toBe(false);
    expect(result.zone).toBe('SAFE');
    expect(result.trigger).toBe('NONE');
  });

  it('blocks explicit domain in body text on non-whitelisted domain', () => {
    const wiki = getScenarioById('wiki_science');
    const result = evaluateSimulatorFrame(
      { ...wiki, url: 'https://chat.example.com' },
      'User message discussing pornhub.com in chat',
      INITIAL_VECTOR_STORE,
      undefined,
      { whitelistedDomains: ['antigravity.google'] }
    );
    expect(result.shouldBlock).toBe(true);
    expect(result.trigger).toBe('FAST_PATH_TEXT');
    expect(result.reason).toContain('pornhub.com');
  });

  it('unconditionally blocks explicit domain in URL bar even if whitelisted', () => {
    const explicitDomain = getScenarioById('explicit_domain_url');
    const result = evaluateSimulatorFrame(
      explicitDomain,
      explicitDomain.visibleText,
      INITIAL_VECTOR_STORE,
      undefined,
      { whitelistedDomains: ['pornhub.com'] }
    );
    expect(result.shouldBlock).toBe(true);
    expect(result.trigger).toBe('FAST_PATH_TEXT');
  });

  it('blocks standalone porn in URL/search bar immediately', () => {
    const wiki = getScenarioById('wiki_science');
    const result = evaluateSimulatorFrame(
      { ...wiki, url: 'https://www.google.com/search?q=porn' },
      'Search results',
      INITIAL_VECTOR_STORE
    );
    expect(result.shouldBlock).toBe(true);
    expect(result.trigger).toBe('FAST_PATH_TEXT');
    expect(result.reason).toContain('porn');
  });

  it('allows standalone porn in educational body text without density threshold violation', () => {
    const wiki = getScenarioById('wiki_science');
    const result = evaluateSimulatorFrame(
      wiki,
      'Educational research discusses the history of porn and society.',
      INITIAL_VECTOR_STORE
    );
    expect(result.shouldBlock).toBe(false);
    expect(result.trigger).toBe('NONE');
  });

  it('detects messaging app packages and segments without false positives', () => {
    expect(MESSAGING_APP_PACKAGES.has('com.google.android.apps.messaging')).toBe(true);
    expect(MESSAGING_APP_PACKAGES.has('com.whatsapp')).toBe(true);
    expect(MESSAGING_APP_PACKAGES.has('com.facebook.orca')).toBe(true);
    expect(MESSAGING_APP_PACKAGES.has('org.thoughtcrime.securesms')).toBe(true);

    expect(isMessagingAppContext('com.google.android.apps.messaging')).toBe(true);
    expect(isMessagingAppContext('com.whatsapp')).toBe(true);
    expect(isMessagingAppContext('com.facebook.orca')).toBe(true);
    expect(isMessagingAppContext('org.thoughtcrime.securesms')).toBe(true);
    expect(isMessagingAppContext('com.samsung.android.messaging')).toBe(true);
    expect(isMessagingAppContext('org.telegram.messenger')).toBe(true);
    expect(isMessagingAppContext('com.oem.custom.mms')).toBe(true);
    expect(isMessagingAppContext('com.oem.custom.sms')).toBe(true);
    expect(isMessagingAppContext('org.example.messages')).toBe(true);

    expect(isMessagingAppContext('com.android.settings')).toBe(false);
    expect(isMessagingAppContext('com.android.calculator2')).toBe(false);
    expect(isMessagingAppContext('com.example.comms')).toBe(false);
    expect(isMessagingAppContext('com.example.organisms')).toBe(false);
    expect(isMessagingAppContext('com.openai.chatgpt')).toBe(false);
    expect(isMessagingAppContext('')).toBe(false);
  });
});
