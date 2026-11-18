import { describe, it, expect } from 'vitest';
import {
  computeCosineSimilarity,
  normalizeVector,
  generateSeededEmbedding,
  INITIAL_VECTOR_STORE,
} from '../vectorMath';
import {
  PRESET_SCENARIOS,
  evaluateSimulatorFrame,
  isActiveIncognitoNode,
  isBrowserOverflowMenu,
  isBrowserPasswordOrPaymentScreen,
  isIncognitoLaunchClick,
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
});
