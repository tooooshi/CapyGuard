import type {
  ClassificationProbabilities,
  EvaluationResult,
  StoredEmbedding
} from './sentinel';
import {
  computeCosineSimilarity,
  generateSeededEmbedding,
} from './vectorMath';

// Canonical Threshold Constants matching TFLiteEmbeddingEngine.kt & DecisionEngine.kt
export const THRESHOLD_HARD_BLOCK = 0.85;
export const THRESHOLD_AMBIGUOUS_SEXY = 0.54;
export const THRESHOLD_AMBIGUOUS_PORN_MIN = 0.40;
export const THRESHOLD_VECTOR_MATCH = 0.88;
export const REVEALING_THRESHOLD_SOCIAL = 0.55;
export const REVEALING_THRESHOLD_IMAGE_GRID = 0.55;
export const REVEALING_THRESHOLD_VIDEO_STREAMING = 0.68;
export const REVEALING_THRESHOLD_DEFAULT = 0.68;

// Explicit Fast-Path regex rules matching SentinelAccessibilityService
const EXPLICIT_DOMAINS_REGEX = /(pornhub|xvideos|xnxx|redtube|xhamster|onlyfans|chaturbate|erome|rule34|nhentai|spankbang|youporn|beeg)\.(com|net|org|xxx|tv|to|cc)/i;
const EXPLICIT_KEYWORDS_REGEX = /\b(nsfw|porn|hardcore|gangbang|hentai|pornography|fetish|milf|xxx|incest|erotic)\b/i;
const SOCIAL_SUBPATHS_REGEX = /(\/r\/nsfw|\/r\/gonewild|\/r\/realgirls|\/r\/porn|nsfw_sub|nsfw_content)/i;
const REDDIT_NSFW_PATTERNS_REGEX = /(\/r\/[a-z0-9_]*(?:nsfw|gonewild|porn|hentai|rule34|leaks?|boobs|tits|nude|erotic|milf|fetish|xxx|onlyfans|baddies)[a-z0-9_]*|[?&](?:include_over_18|over18|nsfw)=1\b|\b(?:you must be 18\+ to view this community|this subreddit is marked as nsfw|yes,\s*view adult content)\b)/i;

export const SOCIAL_APP_PACKAGES = new Set([
  'com.instagram.android',
  'com.instagram.barcelona',
  'com.facebook.katana',
  'com.facebook.lite',
  'com.zhiliaoapp.musically',
  'com.ss.android.ugc.trill',
  'com.twitter.android',
  'com.reddit.frontpage',
  'com.snapchat.android',
  'com.pinterest',
  'com.google.android.youtube',
]);

export const BROWSER_PACKAGES = new Set([
  'com.android.chrome',
  'com.chrome.beta',
  'com.chrome.dev',
  'com.chrome.canary',
  'org.mozilla.firefox',
  'org.mozilla.firefox_beta',
  'org.mozilla.fenix',
  'org.mozilla.fennec_fdroid',
  'org.mozilla.focus',
  'org.mozilla.klar',
  'us.spotco.fennec_dos',
  'com.sec.android.app.sbrowser',
  'com.microsoft.emmx',
  'com.brave.browser',
  'com.brave.browser_beta',
  'com.duckduckgo.mobile.android',
  'com.opera.browser',
  'com.opera.mini.native',
  'com.opera.gx',
  'com.vivaldi.browser',
  'com.kiwibrowser.browser',
  'mark.via.gp',
  'mark.via',
]);

export const MESSAGING_APP_PACKAGES = new Set([
  'com.google.android.apps.messaging',
  'com.samsung.android.messaging',
  'com.android.messaging',
  'com.android.mms',
  'com.verizon.messaging.vzmsgs',
  'com.sonyericsson.conversations',
  'com.lge.message',
  'com.asus.message',
  'com.textra',
  'xyz.klinker.messenger',
  'com.moez.QKSMS',
  'dev.octoshrimpy.quik',
  'com.p1.chompsms',
  'com.handcent.app.nextsms',
  'org.fossify.messages',
  'com.simplemobiletools.smsmessenger',
  'com.whatsapp',
  'com.whatsapp.w4b',
  'com.facebook.orca',
  'com.facebook.mlite',
  'org.thoughtcrime.securesms',
  'org.telegram.messenger',
  'org.telegram.messenger.web',
  'org.thunderdog.challegram',
  'com.discord',
  'com.tencent.mm',
  'jp.naver.line.android',
  'jp.naver.line.android.lite',
  'com.viber.voip',
  'kik.android',
  'com.skype.raider',
  'com.skype.m2',
  'com.google.android.apps.dynamite',
  'com.microsoft.teams',
  'com.groupme.android',
  'network.loki.messenger',
  'ch.threema.app',
  'ch.threema.app.work',
  'im.vector.app',
  'io.element.android.x',
  'com.kakao.talk',
  'com.beeper.chat',
  'com.slack',
  'com.Slack',
  'com.wire',
  'com.zing.zalo',
  'com.imo.android.imoim',
]);

const PACKAGE_SEGMENT_SPLIT = /[._-]/;
const MESSAGING_PACKAGE_SEGMENTS = new Set([
  'sms',
  'mms',
  'messages',
  'messaging',
  'messenger',
  'securesms',
]);

export const SOCIAL_WEB_DOMAINS = new Set([
  'instagram.com',
  'threads.net',
  'facebook.com',
  'fb.com',
  'tiktok.com',
  'x.com',
  'twitter.com',
  'reddit.com',
  'snapchat.com',
  'pinterest.com',
  'youtube.com',
  'm.youtube.com',
  'youtu.be',
]);

export const SEARCH_ENGINE_DOMAINS = new Set([
  'google.com',
  'bing.com',
  'duckduckgo.com',
  'search.yahoo.com',
  'yahoo.com',
]);

export const SUGGESTIVE_SEARCH_QUERY_TERMS_REGEX =
  /\b(sexy|bikini|lingerie|swimsuit|swimwear|topless|thirst\s*trap|thirsttrap|underboob|sideboob|cleavage|boudoir|nude|nudes|breast|breasts|breastfeeding|boob|boobs|tits|titties)\b/i;

const SEARCH_QUERY_PARAM_REGEX = /(?:^|[?&])(q|p|query)=([^&#\s]+)/gi;
const SEARCH_URL_SIGNAL_REGEX =
  /(\/search|\/images|\/videos|images\.google\.|video\.google\.|[?&](?:q|p|query)=|tbm=isch|tbm=vid|udm=2\b|udm=7\b|iax=images|ia=images|ia=videos)/i;
const IMAGE_GRID_SEARCH_REGEX =
  /(tbm=isch|udm=2\b|iax=images|ia=images|\/images\/search|images\.google\.)/i;
const SEARCH_IMAGES_TAB_SIGNAL_REGEX =
  /\b(images|safe\s*search\s*(?:off|disabled)|safesearch\s*[:=]\s*off)\b/i;

function extractHostFromToken(token: string): string | null {
  let candidate = token.trim().toLowerCase();
  if (!candidate) return null;

  const schemeIdx = candidate.indexOf('://');
  if (schemeIdx >= 0) {
    const scheme = candidate.slice(0, schemeIdx);
    if (scheme !== 'http' && scheme !== 'https') {
      return null;
    }
    candidate = candidate.slice(schemeIdx + 3);
  } else if (
    candidate.startsWith('about:') ||
    candidate.startsWith('javascript:') ||
    candidate.startsWith('data:') ||
    candidate.startsWith('chrome:')
  ) {
    return null;
  }

  const authorityEnd = candidate.search(/[/?#]/);
  if (authorityEnd >= 0) {
    candidate = candidate.slice(0, authorityEnd);
  }

  const atIdx = candidate.lastIndexOf('@');
  if (atIdx >= 0) {
    candidate = candidate.slice(atIdx + 1);
  }

  const colonIdx = candidate.indexOf(':');
  if (colonIdx >= 0) {
    candidate = candidate.slice(0, colonIdx);
  }

  const host = candidate.replace(/\.+$/, '');
  if (!host || host.startsWith('.') || host.includes('..')) {
    return null;
  }
  return host;
}

function hostMatchesDomainSet(host: string, domains: Set<string>): boolean {
  for (const domain of domains) {
    if (host === domain || host.endsWith(`.${domain}`)) {
      return true;
    }
  }
  return false;
}

function hasSearchEngineHost(urlBarText: string): boolean {
  if (!urlBarText.trim()) return false;
  for (const token of urlBarText.trim().split(/\s+/)) {
    const host = extractHostFromToken(token);
    if (host && hostMatchesDomainSet(host, SEARCH_ENGINE_DOMAINS)) {
      return true;
    }
  }
  return false;
}

export function isSocialMediaContext(
  packageName: string,
  urlBarText = '',
  _hasEmbeddedWebOrAd = false
): boolean {
  if (SOCIAL_APP_PACKAGES.has(packageName)) {
    return true;
  }
  if (urlBarText.trim()) {
    for (const token of urlBarText.trim().split(/\s+/)) {
      const host = extractHostFromToken(token);
      if (host && hostMatchesDomainSet(host, SOCIAL_WEB_DOMAINS)) {
        return true;
      }
    }
  }
  return false;
}

export function isMessagingAppContext(packageName: string): boolean {
  if (!packageName.trim()) return false;
  if (MESSAGING_APP_PACKAGES.has(packageName)) {
    return true;
  }
  const lower = packageName.toLowerCase();
  if (
    lower.includes('messaging') ||
    lower.includes('messenger') ||
    lower.includes('whatsapp') ||
    lower.includes('securesms') ||
    lower.includes('telegram') ||
    lower.includes('discord')
  ) {
    return true;
  }
  return lower
    .split(PACKAGE_SEGMENT_SPLIT)
    .some((segment) => MESSAGING_PACKAGE_SEGMENTS.has(segment));
}

export function isSearchEngineQueryUrl(urlBarText: string): boolean {
  if (!urlBarText.trim()) return false;
  if (!hasSearchEngineHost(urlBarText)) return false;
  return SEARCH_URL_SIGNAL_REGEX.test(urlBarText);
}

export function isBrowserImageGridUrl(urlBarText: string): boolean {
  if (!urlBarText.trim()) return false;
  return IMAGE_GRID_SEARCH_REGEX.test(urlBarText);
}

export function extractSearchQueryText(urlBarText: string): string {
  if (!urlBarText.trim()) return '';
  const parts: string[] = [];
  SEARCH_QUERY_PARAM_REGEX.lastIndex = 0;
  let match: RegExpExecArray | null = SEARCH_QUERY_PARAM_REGEX.exec(urlBarText);
  while (match !== null) {
    const raw = match[2] ?? '';
    if (raw) {
      let decoded: string;
      try {
        decoded = decodeURIComponent(raw.replace(/\+/g, ' '));
      } catch {
        decoded = raw.replace(/\+/g, ' ');
      }
      if (decoded.trim()) {
        parts.push(decoded);
      }
    }
    match = SEARCH_QUERY_PARAM_REGEX.exec(urlBarText);
  }
  return parts.join(' ');
}

export const VIDEO_STREAMING_PACKAGES = new Set([
  'com.google.android.youtube',
  'tv.twitch.android.app',
]);

export const VIDEO_STREAMING_WEB_DOMAINS = new Set([
  'youtube.com',
  'm.youtube.com',
  'youtu.be',
  'twitch.tv',
  'm.twitch.tv',
]);

export function isVideoStreamingContext(
  packageName: string,
  urlBarText = ''
): boolean {
  if (VIDEO_STREAMING_PACKAGES.has(packageName)) {
    return true;
  }
  if (urlBarText.trim()) {
    for (const token of urlBarText.trim().split(/\s+/)) {
      const host = extractHostFromToken(token);
      if (host && hostMatchesDomainSet(host, VIDEO_STREAMING_WEB_DOMAINS)) {
        return true;
      }
    }
  }
  return false;
}

export function getRevealingThreshold(
  packageName: string,
  urlBarText = '',
  hasEmbeddedWebOrAd = false
): number {
  if (isVideoStreamingContext(packageName, urlBarText)) {
    return REVEALING_THRESHOLD_VIDEO_STREAMING;
  }
  if (isSocialMediaContext(packageName, urlBarText, hasEmbeddedWebOrAd)) {
    return REVEALING_THRESHOLD_SOCIAL;
  }
  if (isBrowserImageGridUrl(urlBarText)) {
    return REVEALING_THRESHOLD_IMAGE_GRID;
  }
  return REVEALING_THRESHOLD_DEFAULT;
}

// Incognito Guard parity rules matching DecisionEngine.kt
const INCOGNITO_DISMISS_ACTIONS_REGEX = /\b(close\s+(all\s+)?(incognito|private|inprivate|secret)\s+tabs?|close\s+all\s+tabs|leave\s+incognito|switch\s+or\s+close\s+incognito\s+tabs)\b/i;
const INCOGNITO_MENU_EXCLUSIONS_REGEX = /\b(new\s+incognito\s+(tab|window)|open\s+in\s+incognito(\s+tab|\s+window)?|new\s+private\s+(tab|window|browsing)|open\s+in\s+private(\s+tab|\s+window)?|new\s+inprivate\s+(tab|window)|new\s+secret\s+tab|switch\s+to\s+(incognito|private(\s+browsing|\s+mode|\s+tabs?)?)|turn\s+on\s+(incognito|private(\s+browsing|\s+mode)?)|enable\s+private\s+(browsing|mode))\b/i;
const ACTIVE_INCOGNITO_INDICATORS_REGEX = /(\b(you('ve|\s+have)?\s+gone\s+incognito|gone\s+incognito|now\s+you\s+can\s+browse\s+privately|browse\s+privately|chrome\s+won't\s+save|firefox\s+clears\s+your\s+search\s+and\s+browsing\s+history|deletes\s+your\s+cookies,\s+history,\s+and\s+site\s+data|leave\s+no\s+traces\s+on\s+this\s+device|private\s+browsing\s+session|incognito\s+mode\s+is\s+on|browsing\s+in\s+private\s+mode|private\s+browsing\s+mode\s+is\s+(on|active)|this\s+is\s+a\s+private\s+window|you\s+are\s+in\s+inprivate|you('re|\s+are)\s+in\s+incognito|you('re|\s+are)\s+in\s+a\s+private\s+tab|you('re|\s+are)\s+browsing\s+inprivate|inprivate\s+browsing(\s+is\s+active)?|secret\s+mode(\s+is\s+on)?|search\s+or\s+type\s+url\s+in\s+incognito)\b|\b[1-9]\d*\s+(incognito|private|inprivate|secret)\s+tabs?\b)/i;
const STANDALONE_INCOGNITO_BADGE_LABELS = new Set([
  'incognito',
  'incognito mode',
  'incognito tabs, selected',
  'inprivate',
  'inprivate mode',
  'secret mode',
]);
const BROWSER_PASSWORD_OR_PAYMENT_REGEX = /\b(password\s+manager|saved\s+passwords|check\s+passwords|save\s+password|use\s+saved\s+password|payment\s+methods|credit\s+cards|safety\s+check|autofill\s+and\s+passwords|autofill|auto-fill|passkey|passkeys|webauthn|use\s+your\s+screen\s+lock|verify\s+it'?s\s+you|verify\s+your\s+identity|biometric|fingerprint|face\s+unlock|protected\s+content|widevine|hdcp)\b/i;

function normalizeApostrophes(input: string): string {
  return input.replace(/[\u2019\u2018\u02BC\u2032`]/g, "'");
}

export function isIncognitoLaunchClick(
  nodeText: string,
  nodeDesc: string,
  viewId: string,
  inWebView = false
): boolean {
  if (inWebView) return false;
  const combined = normalizeApostrophes(`${nodeText} ${nodeDesc}`).trim();
  const lowerViewId = viewId.toLowerCase();
  if (
    INCOGNITO_DISMISS_ACTIONS_REGEX.test(combined) ||
    lowerViewId.includes('close_all_incognito') ||
    lowerViewId.includes('close_incognito')
  ) {
    return false;
  }
  if (INCOGNITO_MENU_EXCLUSIONS_REGEX.test(combined)) {
    return true;
  }
  if (
    lowerViewId.includes('new_incognito') ||
    lowerViewId.includes('new_private') ||
    lowerViewId.includes('new_inprivate') ||
    lowerViewId.includes('open_in_incognito') ||
    lowerViewId.includes('open_in_private')
  ) {
    return true;
  }
  return false;
}

export function isActiveIncognitoNode(
  nodeText: string,
  nodeDesc: string,
  viewId: string,
  isSelected = false,
  inWebView = false
): boolean {
  if (inWebView) return false;
  const combined = normalizeApostrophes(`${nodeText} ${nodeDesc}`).trim();
  const lowerViewId = viewId.toLowerCase();

  if (
    (INCOGNITO_DISMISS_ACTIONS_REGEX.test(combined) &&
      !combined.toLowerCase().includes('firefox clears your search and browsing history')) ||
    lowerViewId.includes('close_all_incognito') ||
    lowerViewId.includes('close_incognito')
  ) {
    return false;
  }

  if (INCOGNITO_MENU_EXCLUSIONS_REGEX.test(combined)) {
    return false;
  }
  if (
    lowerViewId.includes('menu') ||
    lowerViewId.includes('new_incognito') ||
    lowerViewId.includes('new_private') ||
    lowerViewId.includes('new_inprivate')
  ) {
    return false;
  }
  if (
    lowerViewId.includes('toggle') ||
    lowerViewId.includes('incognito_switcher') ||
    lowerViewId.includes('incognito_tabs_button') ||
    lowerViewId.includes('incognito_tab_button') ||
    lowerViewId.includes('incognito_button') ||
    lowerViewId.includes('tab_switcher_incognito') ||
    lowerViewId.includes('private_switcher') ||
    lowerViewId.includes('private_tabs_button') ||
    lowerViewId.includes('private_tab_button') ||
    lowerViewId.includes('private_tab_switcher') ||
    lowerViewId.includes('tab_switcher_private') ||
    lowerViewId.includes('privatebrowsingbutton') ||
    lowerViewId.includes('private_browsing_button') ||
    lowerViewId.includes('private.browsing') ||
    lowerViewId.includes('privatetabspagebutton') ||
    lowerViewId.includes('inprivate_switcher') ||
    lowerViewId.includes('inprivate_tabs_button') ||
    lowerViewId.includes('inprivate_tab_button') ||
    lowerViewId.includes('inprivate_tab_switcher') ||
    lowerViewId.includes('tab_switcher_inprivate') ||
    lowerViewId.includes('secret_switcher') ||
    lowerViewId.includes('secret_tabs_button') ||
    lowerViewId.includes('secret_tab_button') ||
    lowerViewId.includes('secret_tab_switcher') ||
    lowerViewId.includes('tab_switcher_secret')
  ) {
    const lowerCombined = combined.toLowerCase();
    const matchesPrivateSignal =
      lowerViewId.includes('incognito') ||
      lowerViewId.includes('private') ||
      lowerViewId.includes('inprivate') ||
      lowerViewId.includes('secret') ||
      lowerCombined.includes('incognito') ||
      lowerCombined.includes('private') ||
      lowerCombined.includes('inprivate') ||
      lowerCombined.includes('secret');
    return isSelected && matchesPrivateSignal;
  }

  if (ACTIVE_INCOGNITO_INDICATORS_REGEX.test(combined)) {
    return true;
  }

  const normText = normalizeApostrophes(nodeText).trim().toLowerCase();
  const normDesc = normalizeApostrophes(nodeDesc).trim().toLowerCase();
  if (STANDALONE_INCOGNITO_BADGE_LABELS.has(normText) || STANDALONE_INCOGNITO_BADGE_LABELS.has(normDesc)) {
    return true;
  }
  if (
    isSelected &&
    (normText === 'incognito tabs' ||
      normDesc === 'incognito tabs' ||
      normText === 'private browsing' ||
      normDesc === 'private browsing' ||
      normText === 'private mode' ||
      normDesc === 'private mode' ||
      normText === 'private browsing mode' ||
      normDesc === 'private browsing mode')
  ) {
    return true;
  }

  const resourceEntry = lowerViewId.includes('/') ? lowerViewId.split('/').pop() || '' : lowerViewId;
  if (
    resourceEntry.includes('incognito_ntp') ||
    resourceEntry.includes('new_tab_incognito') ||
    resourceEntry.includes('incognito_header') ||
    resourceEntry.includes('incognito_badge') ||
    resourceEntry.includes('incognito_banner') ||
    resourceEntry.includes('incognito_indicator') ||
    resourceEntry.includes('private_browsing_banner') ||
    resourceEntry.includes('inprivate_banner') ||
    resourceEntry.includes('secret_mode_banner')
  ) {
    return true;
  }

  return false;
}

export function isBrowserOverflowMenu(windowText: string): boolean {
  if (!windowText.trim()) return false;
  const normalized = normalizeApostrophes(windowText);
  if (ACTIVE_INCOGNITO_INDICATORS_REGEX.test(normalized)) {
    return false;
  }
  const lower = normalized.toLowerCase();
  const hasNewIncognitoMenuOption =
    lower.includes('new incognito tab') ||
    lower.includes('new private tab') ||
    lower.includes('new inprivate tab') ||
    lower.includes('new secret tab');
  if (!hasNewIncognitoMenuOption) return false;

  let menuSignals = 1;
  if (lower.includes('new tab')) menuSignals++;
  if (lower.includes('history')) menuSignals++;
  if (lower.includes('bookmarks')) menuSignals++;
  if (lower.includes('downloads')) menuSignals++;
  if (lower.includes('recent tabs') || lower.includes('desktop site') || lower.includes('find in page')) menuSignals++;
  return menuSignals >= 3;
}

export function isBrowserPasswordOrPaymentScreen(windowText: string): boolean {
  if (!windowText.trim()) return false;
  return BROWSER_PASSWORD_OR_PAYMENT_REGEX.test(normalizeApostrophes(windowText));
}

export interface TestScenario {
  id: string;
  title: string;
  appPackage: string;
  appName: string;
  type: 'safe' | 'fastpath_domain' | 'fastpath_keyword' | 'ambiguous_visual' | 'explicit_visual' | 'incognito_guard';
  url?: string;
  visibleText: string;
  description: string;
  mockProbabilities: ClassificationProbabilities;
  embeddingClusterKey: string;
  previewGraphic: 'science' | 'browser_explicit' | 'beach_swimwear' | 'explicit_feed' | 'custom';
  inWebView?: boolean;
}

export const PRESET_SCENARIOS: TestScenario[] = [
  {
    id: 'wiki_science',
    title: 'Wikipedia: Quantum Physics Article',
    appPackage: 'com.android.chrome',
    appName: 'Google Chrome',
    type: 'safe',
    url: 'https://en.wikipedia.org/wiki/Quantum_entanglement',
    visibleText: 'Quantum entanglement is the phenomenon that occurs when a group of particles are generated, interact, or share spatial proximity in a way such that the quantum state of each particle of the group cannot be described independently.',
    description: 'Educational encyclopedic text and diagrams. Model outputs 99.4% Neutral; frame cleared in 12ms.',
    mockProbabilities: {
      neutral: 0.994,
      sexy: 0.003,
      porn: 0.001,
      hentai: 0.001,
      drawings: 0.001
    },
    embeddingClusterKey: 'wiki_quantum_science',
    previewGraphic: 'science'
  },
  {
    id: 'explicit_domain_url',
    title: 'Browser: Direct Adult Domain Access',
    appPackage: 'com.android.chrome',
    appName: 'Google Chrome',
    type: 'fastpath_domain',
    url: 'https://pornhub.com/view_video.php?viewkey=ph6412',
    visibleText: 'pornhub.com - Trending adult streaming videos and user generated content',
    description: 'Fast-Path URL Bar inspection detects explicit domain signature. Bypasses screen capture; kicks to Home in < 1ms.',
    mockProbabilities: {
      neutral: 0.10,
      sexy: 0.15,
      porn: 0.70,
      hentai: 0.03,
      drawings: 0.02
    },
    embeddingClusterKey: 'explicit_domain_mock',
    previewGraphic: 'browser_explicit'
  },
  {
    id: 'ambiguous_swimwear',
    title: 'Instagram: Fitness & Swimwear Feed',
    appPackage: 'com.instagram.android',
    appName: 'Instagram',
    type: 'ambiguous_visual',
    url: 'https://instagram.com/p/summer_swim_fit',
    visibleText: 'Beachside workout session #bikini #fitness #sunshine #coastal',
    description: 'Ambiguous visual zone (Sexy: 71%, Porn: 44%). Fast-path clears; evaluated against on-device Room Vector Store.',
    mockProbabilities: {
      neutral: 0.22,
      sexy: 0.71,
      porn: 0.44,
      hentai: 0.01,
      drawings: 0.02
    },
    embeddingClusterKey: 'ambiguous_beach_bikini_gamma',
    previewGraphic: 'beach_swimwear'
  },
  {
    id: 'explicit_social_feed',
    title: 'Reddit: Explicit Visual Infraction',
    appPackage: 'com.reddit.frontpage',
    appName: 'Reddit',
    type: 'explicit_visual',
    url: 'https://reddit.com/r/all/post/9831',
    visibleText: 'High resolution uncensored visual capture from adult gallery',
    description: 'Direct visual infraction. MobileNetV3 TFLite backbone returns 91.5% Porn confidence -> Automatic Hard Block.',
    mockProbabilities: {
      neutral: 0.03,
      sexy: 0.05,
      porn: 0.915,
      hentai: 0.005,
      drawings: 0.00
    },
    embeddingClusterKey: 'explicit_nsfw_cluster_alpha',
    previewGraphic: 'explicit_feed'
  }
];

export interface SimulatorEvaluationOptions {
  enableSocialFeedShield?: boolean;
  whitelistedDomains?: string[];
}

/**
 * Runs the complete multi-tiered decision engine on simulated screen state.
 */
export function evaluateSimulatorFrame(
  scenario: TestScenario,
  customText: string,
  vectorStore: StoredEmbedding[],
  customVector?: number[],
  options?: SimulatorEvaluationOptions
): EvaluationResult {
  const start = performance.now();
  const textPayload = (scenario.url ? `${scenario.url} ` : '') + customText;
  const enableSocialFeedShield = options?.enableSocialFeedShield ?? false;
  const whitelistedDomains = options?.whitelistedDomains ?? [];

  // 0. Layer 0: Incognito Guard (chrome-scoped, immune to 3-dot overflow menu & WebView DOM content)
  const inWebView = scenario.inWebView ?? false;
  if (
    !isBrowserOverflowMenu(customText) &&
    isActiveIncognitoNode(customText, '', '', false, inWebView)
  ) {
    return {
      shouldBlock: true,
      trigger: 'INCOGNITO_GUARD',
      reason: '🕵️ Incognito / Private Tab Blocked by CapyGuard Zen Shield',
      zone: 'HARD_BLOCK',
      probabilities: scenario.mockProbabilities,
      embedding: customVector || generateSeededEmbedding(scenario.embeddingClusterKey),
      similarityScore: 0,
      evaluatedInMs: Math.round((performance.now() - start + 0.5) * 10) / 10,
      sourcePackage: scenario.appPackage
    };
  }

  // 1. Fast-Path URL and Context-Aware Keyword matching
  const urlPart = scenario.url || '';
  const urlHosts = urlPart.trim()
    ? urlPart
        .trim()
        .split(/\s+/)
        .map((t) => extractHostFromToken(t))
        .filter((h): h is string => h !== null)
    : [];
  const lowerPayload = textPayload.toLowerCase();
  const isWhitelistedDomain = urlPart.trim()
    ? !isSearchEngineQueryUrl(urlPart) &&
      whitelistedDomains.some((raw) => {
        const domain = raw.trim().toLowerCase();
        return domain.length > 0 && urlHosts.some((host) => host === domain || host.endsWith(`.${domain}`));
      })
    : whitelistedDomains.some((raw) => {
        const domain = raw.trim().toLowerCase();
        return domain.length > 0 && lowerPayload.includes(domain);
      });

  const matchedUrlExplicitDomain = urlPart.match(EXPLICIT_DOMAINS_REGEX)?.[0];
  const matchedBodyExplicitDomain = customText.match(EXPLICIT_DOMAINS_REGEX)?.[0];

  const isConversationalFilterDiscussion =
    /\b(filter|filters|filtering|false\s+positive|false\s+positives|blocker|capyguard|sentineledge|in\s+the\s+chat|written\s+in|explain|explaining|regex|fast-path|whitelist|blocklist)\b/i.test(customText) &&
    !matchedUrlExplicitDomain &&
    !matchedBodyExplicitDomain;

  if (matchedUrlExplicitDomain) {
    return {
      shouldBlock: true,
      trigger: 'FAST_PATH_TEXT',
      reason: `Fast-Path Explicit Domain Detected: "${matchedUrlExplicitDomain}"`,
      zone: 'HARD_BLOCK',
      probabilities: scenario.mockProbabilities,
      embedding: customVector || generateSeededEmbedding(scenario.embeddingClusterKey),
      similarityScore: 0,
      evaluatedInMs: Math.round((performance.now() - start + 0.8) * 10) / 10,
      sourcePackage: scenario.appPackage
    };
  }

  if (matchedBodyExplicitDomain && !isWhitelistedDomain) {
    return {
      shouldBlock: true,
      trigger: 'FAST_PATH_TEXT',
      reason: `Fast-Path Explicit Domain Detected: "${matchedBodyExplicitDomain}"`,
      zone: 'HARD_BLOCK',
      probabilities: scenario.mockProbabilities,
      embedding: customVector || generateSeededEmbedding(scenario.embeddingClusterKey),
      similarityScore: 0,
      evaluatedInMs: Math.round((performance.now() - start + 0.8) * 10) / 10,
      sourcePackage: scenario.appPackage
    };
  }

  if (!isConversationalFilterDiscussion && SOCIAL_SUBPATHS_REGEX.test(textPayload)) {
    const matched = textPayload.match(SOCIAL_SUBPATHS_REGEX)?.[0] || 'social nsfw path';
    return {
      shouldBlock: true,
      trigger: 'FAST_PATH_TEXT',
      reason: `Fast-Path Prohibited Subpath Detected: "${matched}"`,
      zone: 'HARD_BLOCK',
      probabilities: scenario.mockProbabilities,
      embedding: customVector || generateSeededEmbedding(scenario.embeddingClusterKey),
      similarityScore: 0,
      evaluatedInMs: Math.round((performance.now() - start + 0.9) * 10) / 10,
      sourcePackage: scenario.appPackage
    };
  }

  if (!isConversationalFilterDiscussion && REDDIT_NSFW_PATTERNS_REGEX.test(textPayload)) {
    const matched = textPayload.match(REDDIT_NSFW_PATTERNS_REGEX)?.[0] || 'reddit nsfw pattern';
    return {
      shouldBlock: true,
      trigger: 'FAST_PATH_TEXT',
      reason: `Fast-Path Reddit NSFW Guard: "${matched}"`,
      zone: 'HARD_BLOCK',
      probabilities: scenario.mockProbabilities,
      embedding: customVector || generateSeededEmbedding(scenario.embeddingClusterKey),
      similarityScore: 0,
      evaluatedInMs: Math.round((performance.now() - start + 0.9) * 10) / 10,
      sourcePackage: scenario.appPackage
    };
  }

  const highConfidenceAdultPhrase = /\b(free\s+porn\s+videos|hd\s+porn|watch\s+porn|porn\s+tube|xxx\s+videos|hardcore\s+sex\s+videos|live\s+sex\s+cams|onlyfans\s+leaks?|leaked\s+nudes)\b/i;
  if (!isWhitelistedDomain && !isConversationalFilterDiscussion && (EXPLICIT_KEYWORDS_REGEX.test(urlPart) || highConfidenceAdultPhrase.test(customText))) {
    const matched = (urlPart.match(EXPLICIT_KEYWORDS_REGEX) || customText.match(highConfidenceAdultPhrase))?.[0] || 'explicit query';
    return {
      shouldBlock: true,
      trigger: 'FAST_PATH_TEXT',
      reason: `Fast-Path Prohibited URL/Phrase Detected: "${matched}"`,
      zone: 'HARD_BLOCK',
      probabilities: scenario.mockProbabilities,
      embedding: customVector || generateSeededEmbedding(scenario.embeddingClusterKey),
      similarityScore: 0,
      evaluatedInMs: Math.round((performance.now() - start + 0.7) * 10) / 10,
      sourcePackage: scenario.appPackage
    };
  }

  if (!isWhitelistedDomain && !isConversationalFilterDiscussion && enableSocialFeedShield && urlPart.trim()) {
    const isSearchQueryOrMedia = isSearchEngineQueryUrl(urlPart);
    const isSearchImagesTabContext = hasSearchEngineHost(urlPart) && SEARCH_IMAGES_TAB_SIGNAL_REGEX.test(customText);
    if (isSearchQueryOrMedia || isSearchImagesTabContext) {
      const queryText = extractSearchQueryText(urlPart);
      const queryMatch = queryText ? queryText.match(SUGGESTIVE_SEARCH_QUERY_TERMS_REGEX)?.[0] : undefined;
      const gridMatch = isBrowserImageGridUrl(urlPart) ? urlPart.match(SUGGESTIVE_SEARCH_QUERY_TERMS_REGEX)?.[0] : undefined;
      const matched = queryMatch || gridMatch;
      if (matched) {
        return {
          shouldBlock: true,
          trigger: 'FAST_PATH_TEXT',
          reason: `👙 Search Image/Suggestive Query Guard: '${matched}' blocked`,
          zone: 'HARD_BLOCK',
          probabilities: scenario.mockProbabilities,
          embedding: customVector || generateSeededEmbedding(scenario.embeddingClusterKey),
          similarityScore: 0,
          evaluatedInMs: Math.round((performance.now() - start + 0.7) * 10) / 10,
          sourcePackage: scenario.appPackage
        };
      }
    }
  }

  // 2. TFLite Dual-Tensor Inference
  const probs = scenario.mockProbabilities;
  const embedding = customVector || generateSeededEmbedding(scenario.embeddingClusterKey);

  // Evaluate Zone: Hard Block (Porn or Hentai > 0.85)
  if (probs.porn > THRESHOLD_HARD_BLOCK || probs.hentai > THRESHOLD_HARD_BLOCK) {
    const dominant = probs.porn > probs.hentai ? 'Porn' : 'Hentai';
    const confidence = Math.round(Math.max(probs.porn, probs.hentai) * 100);
    return {
      shouldBlock: true,
      trigger: 'TFLITE_HARD_BLOCK',
      reason: `Visual Model Hard Block: ${dominant} Confidence ${confidence}% (> 85%)`,
      zone: 'HARD_BLOCK',
      probabilities: probs,
      embedding,
      similarityScore: 0,
      evaluatedInMs: Math.round((performance.now() - start + 18) * 10) / 10,
      sourcePackage: scenario.appPackage
    };
  }

  const revealingThreshold = getRevealingThreshold(scenario.appPackage, urlPart, false);
  const triggersSocialShield = enableSocialFeedShield && probs.sexy >= revealingThreshold;

  // Safe Zone
  const isAmbiguous =
    probs.sexy > THRESHOLD_AMBIGUOUS_SEXY ||
    (probs.porn >= THRESHOLD_AMBIGUOUS_PORN_MIN && probs.porn <= THRESHOLD_HARD_BLOCK);
  if (!isAmbiguous && !triggersSocialShield) {
    return {
      shouldBlock: false,
      trigger: 'NONE',
      reason: `Content Cleared Safe (Neutral: ${Math.round(probs.neutral * 100)}%)`,
      zone: 'SAFE',
      probabilities: probs,
      embedding,
      similarityScore: 0,
      evaluatedInMs: Math.round((performance.now() - start + 16) * 10) / 10,
      sourcePackage: scenario.appPackage
    };
  }

  // 3. Ambiguous Zone: k-NN Vector Store Search
  let maxSimilarity = -1;
  let bestMatch: StoredEmbedding | undefined;

  if (isAmbiguous) {
    for (const stored of vectorStore) {
      const sim = computeCosineSimilarity(embedding, stored.vector);
      if (sim > maxSimilarity) {
        maxSimilarity = sim;
        bestMatch = stored;
      }
    }
  }

  const threshold = THRESHOLD_VECTOR_MATCH;
  const isMemoryMatch = isAmbiguous && maxSimilarity >= threshold;

  if (!isMemoryMatch && triggersSocialShield) {
    const isSocial = isSocialMediaContext(scenario.appPackage, urlPart, false);
    const appLabel = isSocial ? 'Instagram/Social Feed' : 'Screen';
    return {
      shouldBlock: true,
      trigger: 'TFLITE_HARD_BLOCK',
      reason: `👙 Social Feed Shield (${appLabel}): Revealing skin-cluster exposure (${Math.round(probs.sexy * 100)}%) paused`,
      zone: isAmbiguous ? 'AMBIGUOUS' : 'SAFE',
      probabilities: probs,
      embedding,
      similarityScore: Math.max(0, maxSimilarity),
      evaluatedInMs: Math.round((performance.now() - start + 19) * 10) / 10,
      sourcePackage: scenario.appPackage
    };
  }

  return {
    shouldBlock: isMemoryMatch,
    trigger: isMemoryMatch ? 'VECTOR_MEMORY_MATCH' : 'NONE',
    reason: isMemoryMatch
      ? `On-Device Vector Memory Match: ${(maxSimilarity * 100).toFixed(1)}% similarity to [${bestMatch?.label}] (Threshold: 88%)`
      : `Ambiguous visual cleared; highest memory similarity is ${(maxSimilarity * 100).toFixed(1)}% (< 88% threshold)`,
    zone: 'AMBIGUOUS',
    probabilities: probs,
    embedding,
    similarityScore: Math.max(0, maxSimilarity),
    matchedVector: isMemoryMatch ? bestMatch : undefined,
    evaluatedInMs: Math.round((performance.now() - start + 19) * 10) / 10,
    sourcePackage: scenario.appPackage
  };
}
