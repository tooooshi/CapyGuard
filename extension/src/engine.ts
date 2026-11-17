import {
  exportPolicyJson,
  generateChallenge,
  POLICY_SCHEMA_V1,
  parsePolicyJson,
  verifyUnlockToken,
  type CapyGuardPolicySnapshot,
} from '../../src/services/partnerToken.ts';
import {
  evaluateSimulatorFrame,
  isActiveIncognitoNode,
  isBrowserOverflowMenu,
  isBrowserPasswordOrPaymentScreen,
  isIncognitoLaunchClick,
  PRESET_SCENARIOS,
  type TestScenario,
} from '../../src/services/simulatorEngine.ts';
import {
  computeCosineSimilarity,
  generateSeededEmbedding,
  INITIAL_VECTOR_STORE,
} from '../../src/services/vectorMath.ts';
import type {
  ClassificationProbabilities,
  EvaluationResult,
  StoredEmbedding,
} from '../../src/types/sentinel.ts';

export {
  computeCosineSimilarity,
  evaluateSimulatorFrame,
  exportPolicyJson,
  generateChallenge,
  generateSeededEmbedding,
  INITIAL_VECTOR_STORE,
  isActiveIncognitoNode,
  isBrowserOverflowMenu,
  isBrowserPasswordOrPaymentScreen,
  isIncognitoLaunchClick,
  POLICY_SCHEMA_V1,
  PRESET_SCENARIOS,
  parsePolicyJson,
  verifyUnlockToken,
};

export const NIGHT_OWL_VECTOR_THRESHOLD = 0.82;
export const STANDARD_VECTOR_THRESHOLD = 0.88;

export const DEFAULT_PROBABILITIES: ClassificationProbabilities = {
  neutral: 0.96,
  sexy: 0.02,
  porn: 0.01,
  hentai: 0.005,
  drawings: 0.005,
};

export const DEFAULT_POLICY: CapyGuardPolicySnapshot = {
  schema: POLICY_SCHEMA_V1,
  exportedAtMs: 0,
  customBlockedTerms: [],
  whitelistedDomains: [],
  guards: {
    incognitoGuard: true,
    settingsSelfDefense: true,
    nightOwlMode: true,
    socialFeedShield: true,
    nightStartHour: 23,
    nightEndHour: 6,
  },
};

export interface PolicyEvaluationInput {
  url: string;
  visibleText: string;
  mediaAltText?: string;
  isIncognito?: boolean;
  probabilities?: ClassificationProbabilities;
  embeddingClusterKey?: string;
  customVector?: number[];
  inWebView?: boolean;
  scenario?: TestScenario;
}

export interface PolicyEvaluationResult extends EvaluationResult {
  whitelisted: boolean;
  nightOwlActive: boolean;
}

const META_AI_REVEALING_ALT_TEXT =
  /\bmay\s+be\s+an\s+image\s+of\b.*\b(bikini|lingerie|swimsuit|underwear|boudoir|topless|nude|cleavage)\b/i;

const SOCIAL_REVEALING_TRIGGERS =
  /\b(thirst\s*trap|nsfw\s+cosplay|onlyfans\s+promo|fansly\s+promo|explicit\s+reels)\b/i;

export function extractHostname(rawUrl: string): string {
  const trimmed = rawUrl.trim();
  if (!trimmed) return '';
  try {
    const parsed = new URL(trimmed.includes('://') ? trimmed : `https://${trimmed}`);
    return parsed.hostname.toLowerCase().replace(/^www\./, '');
  } catch {
    return trimmed
      .toLowerCase()
      .replace(/^https?:\/\//, '')
      .replace(/^www\./, '')
      .split('/')[0]
      .split(':')[0];
  }
}

export function isUrlWhitelisted(rawUrl: string, whitelistedDomains: string[]): boolean {
  if (whitelistedDomains.length === 0) return false;
  const host = extractHostname(rawUrl);
  if (!host) return false;

  for (const domain of whitelistedDomains) {
    const clean = domain
      .trim()
      .toLowerCase()
      .replace(/^https?:\/\//, '')
      .replace(/^www\./, '')
      .replace(/\/+$/, '');
    if (!clean) continue;
    if (host === clean || host.endsWith(`.${clean}`)) {
      return true;
    }
  }
  return false;
}

export function isNightOwlActive(
  policy: CapyGuardPolicySnapshot,
  nowMs: number = Date.now(),
): boolean {
  if (!policy.guards.nightOwlMode) return false;
  const hour = new Date(nowMs).getHours();
  const { nightStartHour, nightEndHour } = policy.guards;
  if (nightStartHour === nightEndHour) {
    return true;
  }
  if (nightStartHour > nightEndHour) {
    return hour >= nightStartHour || hour < nightEndHour;
  }
  return hour >= nightStartHour && hour < nightEndHour;
}

export function findMatchingCustomTerm(
  textPayload: string,
  customBlockedTerms: string[],
): string | null {
  if (customBlockedTerms.length === 0) return null;
  const lower = textPayload.toLowerCase();
  for (const rawTerm of customBlockedTerms) {
    const term = rawTerm.trim().toLowerCase();
    if (!term) continue;
    if (lower.includes(term)) {
      return term;
    }
  }
  return null;
}

export function evaluateWithPolicy(
  input: PolicyEvaluationInput,
  policy: CapyGuardPolicySnapshot,
  vectorStore: StoredEmbedding[],
  nowMs: number = Date.now(),
): PolicyEvaluationResult {
  const start = performance.now();
  const nightOwlActive = isNightOwlActive(policy, nowMs);
  const probs = input.probabilities ?? input.scenario?.mockProbabilities ?? DEFAULT_PROBABILITIES;
  const clusterKey = input.embeddingClusterKey ?? input.scenario?.embeddingClusterKey ?? (input.url || 'browser_page');
  const fallbackEmbedding = input.customVector ?? generateSeededEmbedding(clusterKey, 0);

  // 1. Whitelist domain bypass
  if (isUrlWhitelisted(input.url, policy.whitelistedDomains)) {
    return {
      shouldBlock: false,
      trigger: 'NONE',
      reason: `Whitelisted domain cleared safe: ${extractHostname(input.url)}`,
      zone: 'SAFE',
      probabilities: probs,
      embedding: fallbackEmbedding,
      similarityScore: 0,
      evaluatedInMs: Math.round((performance.now() - start + 0.3) * 10) / 10,
      sourcePackage: input.scenario?.appPackage ?? 'browser.extension',
      whitelisted: true,
      nightOwlActive,
    };
  }

  // 2. Tab-level Incognito Guard
  if (policy.guards.incognitoGuard && input.isIncognito) {
    return {
      shouldBlock: true,
      trigger: 'INCOGNITO_GUARD',
      reason: '🕵️ Incognito / Private Tab Blocked by CapyGuard Zen Shield',
      zone: 'HARD_BLOCK',
      probabilities: probs,
      embedding: fallbackEmbedding,
      similarityScore: 0,
      evaluatedInMs: Math.round((performance.now() - start + 0.4) * 10) / 10,
      sourcePackage: input.scenario?.appPackage ?? 'browser.extension',
      whitelisted: false,
      nightOwlActive,
    };
  }

  const combinedText = [input.visibleText, input.mediaAltText ?? '']
    .filter(Boolean)
    .join(' ')
    .trim();
  const fullPayload = `${input.url} ${combinedText}`;

  // 3. Custom Blocklist Terms
  const matchedCustomTerm = findMatchingCustomTerm(fullPayload, policy.customBlockedTerms);
  if (matchedCustomTerm) {
    return {
      shouldBlock: true,
      trigger: 'FAST_PATH_TEXT',
      reason: `Custom Blocklist Match: "${matchedCustomTerm}"`,
      zone: 'HARD_BLOCK',
      probabilities: probs,
      embedding: fallbackEmbedding,
      similarityScore: 0,
      evaluatedInMs: Math.round((performance.now() - start + 0.5) * 10) / 10,
      sourcePackage: input.scenario?.appPackage ?? 'browser.extension',
      whitelisted: false,
      nightOwlActive,
    };
  }

  // 4. Social Feed Bikini / Meta AI Alt-Text Shield
  if (policy.guards.socialFeedShield && combinedText.length > 0) {
    const altSource = input.mediaAltText || combinedText;
    if (META_AI_REVEALING_ALT_TEXT.test(altSource) || SOCIAL_REVEALING_TRIGGERS.test(altSource)) {
      return {
        shouldBlock: true,
        trigger: 'FAST_PATH_TEXT',
        reason: 'Social Feed Shield: Revealing media alt-text or trigger detected',
        zone: 'HARD_BLOCK',
        probabilities: probs,
        embedding: fallbackEmbedding,
        similarityScore: 0,
        evaluatedInMs: Math.round((performance.now() - start + 0.6) * 10) / 10,
        sourcePackage: input.scenario?.appPackage ?? 'browser.extension',
        whitelisted: false,
        nightOwlActive,
      };
    }
  }

  // 5. Core Parity Decision Engine
  const scenario: TestScenario = input.scenario ?? {
    id: 'browser_live',
    title: 'Browser Tab Evaluation',
    appPackage: 'browser.extension',
    appName: 'Browser Extension',
    type: 'safe',
    url: input.url,
    visibleText: combinedText,
    description: 'Live MV3 browser tab evaluation',
    mockProbabilities: probs,
    embeddingClusterKey: clusterKey,
    previewGraphic: 'custom',
    inWebView: input.inWebView ?? true,
  };

  const baseResult = evaluateSimulatorFrame(
    scenario,
    combinedText,
    vectorStore,
    input.customVector,
  );

  // 6. Night Owl threshold tightening (0.88 -> 0.82)
  if (
    nightOwlActive &&
    baseResult.zone === 'AMBIGUOUS' &&
    !baseResult.shouldBlock &&
    baseResult.similarityScore >= NIGHT_OWL_VECTOR_THRESHOLD
  ) {
    let bestMatch: StoredEmbedding | undefined;
    let maxSim = -1;
    for (const stored of vectorStore) {
      const sim = computeCosineSimilarity(baseResult.embedding, stored.vector);
      if (sim > maxSim) {
        maxSim = sim;
        bestMatch = stored;
      }
    }
    return {
      ...baseResult,
      shouldBlock: true,
      trigger: 'VECTOR_MEMORY_MATCH',
      reason: `Night Owl Mode (82% threshold): ${(baseResult.similarityScore * 100).toFixed(1)}% similarity to [${bestMatch?.label ?? 'Vector Memory'}]`,
      matchedVector: bestMatch,
      whitelisted: false,
      nightOwlActive: true,
    };
  }

  return {
    ...baseResult,
    whitelisted: false,
    nightOwlActive,
  };
}
