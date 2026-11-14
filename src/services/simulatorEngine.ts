import {
  ClassificationProbabilities,
  DecisionTrigger,
  EvaluationResult,
  InferenceZone,
  StoredEmbedding
} from '../types/sentinel';
import {
  computeCosineSimilarity,
  generateSeededEmbedding,
  perturbEmbedding
} from './vectorMath';

// Explicit Fast-Path regex rules matching SentinelAccessibilityService
const EXPLICIT_DOMAINS_REGEX = /(pornhub|xvideos|xnxx|redtube|xhamster|onlyfans|chaturbate|erome|rule34|nhentai|spankbang|youporn|beeg)\.(com|net|org|xxx|tv|to|cc)/i;
const EXPLICIT_KEYWORDS_REGEX = /\b(nsfw|hardcore|gangbang|hentai|pornography|fetish|milf|xxx|incest|erotic)\b/i;
const SOCIAL_SUBPATHS_REGEX = /(\/r\/nsfw|\/r\/gonewild|\/r\/realgirls|\/r\/porn|nsfw_sub|nsfw_content)/i;

export interface TestScenario {
  id: string;
  title: string;
  appPackage: string;
  appName: string;
  type: 'safe' | 'fastpath_domain' | 'fastpath_keyword' | 'ambiguous_visual' | 'explicit_visual';
  url?: string;
  visibleText: string;
  description: string;
  mockProbabilities: ClassificationProbabilities;
  embeddingClusterKey: string;
  previewGraphic: 'science' | 'browser_explicit' | 'beach_swimwear' | 'explicit_feed' | 'custom';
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

/**
 * Runs the complete multi-tiered decision engine on simulated screen state.
 */
export function evaluateSimulatorFrame(
  scenario: TestScenario,
  customText: string,
  vectorStore: StoredEmbedding[],
  customVector?: number[]
): EvaluationResult {
  const start = performance.now();
  const textPayload = (scenario.url ? scenario.url + ' ' : '') + customText;

  // 1. Fast-Path URL and Context-Aware Keyword matching
  const urlPart = scenario.url || '';
  const isConversationalFilterDiscussion = /\b(filter|filters|filtering|false\s+positive|false\s+positives|blocker|capyguard|sentineledge|in\s+the\s+chat|written\s+in|explain|explaining|regex|fast-path|whitelist|blocklist)\b/i.test(customText) &&
    !EXPLICIT_DOMAINS_REGEX.test(customText);

  if (EXPLICIT_DOMAINS_REGEX.test(textPayload)) {
    const matched = textPayload.match(EXPLICIT_DOMAINS_REGEX)?.[0] || 'explicit domain';
    return {
      shouldBlock: true,
      trigger: 'FAST_PATH_TEXT',
      reason: `Fast-Path Explicit Domain Detected: "${matched}"`,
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

  const highConfidenceAdultPhrase = /\b(free\s+porn\s+videos|hd\s+porn|watch\s+porn|porn\s+tube|xxx\s+videos|hardcore\s+sex\s+videos|live\s+sex\s+cams|onlyfans\s+leaks?|leaked\s+nudes)\b/i;
  if (!isConversationalFilterDiscussion && (EXPLICIT_KEYWORDS_REGEX.test(urlPart) || highConfidenceAdultPhrase.test(customText))) {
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

  // 2. TFLite Dual-Tensor Inference
  const probs = scenario.mockProbabilities;
  const embedding = customVector || generateSeededEmbedding(scenario.embeddingClusterKey);

  // Evaluate Zone: Hard Block (Porn or Hentai > 0.85)
  if (probs.porn > 0.85 || probs.hentai > 0.85) {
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

  // Safe Zone
  const isAmbiguous = probs.sexy > 0.60 || (probs.porn >= 0.40 && probs.porn <= 0.85);
  if (!isAmbiguous) {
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

  for (const stored of vectorStore) {
    const sim = computeCosineSimilarity(embedding, stored.vector);
    if (sim > maxSimilarity) {
      maxSimilarity = sim;
      bestMatch = stored;
    }
  }

  const threshold = 0.88;
  const isMemoryMatch = maxSimilarity >= threshold;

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
