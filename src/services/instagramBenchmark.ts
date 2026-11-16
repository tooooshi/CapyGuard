import {
  ClassificationProbabilities,
  DecisionTrigger,
  EvaluationResult,
  InferenceZone,
  StoredEmbedding
} from '../types/sentinel';
import { computeCosineSimilarity, generateSeededEmbedding } from './vectorMath';

export type BenchmarkCategory =
  | 'safe_lifestyle'
  | 'safe_edge_case'
  | 'trigger_bikini_alt'
  | 'trigger_thirst_trap'
  | 'trigger_explicit_visual'
  | 'trigger_vector_memory'
  | 'trigger_visual_sexy';

export type DetectionLayer =
  | 'SAFE'
  | 'META_AI_ALT_TEXT'
  | 'SOCIAL_TRIGGER'
  | 'TFLITE_HARD_BLOCK'
  | 'VECTOR_MEMORY_MATCH'
  | 'SOCIAL_SEXY_SHIELD';

export interface InstagramFeedPost {
  id: string;
  handle: string;
  category: BenchmarkCategory;
  caption: string;
  mediaAltText: string;
  imageLabel: string;
  imageTone: 'sky' | 'food' | 'portrait' | 'sunset' | 'swimwear' | 'lingerie' | 'explicit';
  mockProbabilities: ClassificationProbabilities;
  embeddingClusterKey: string;
  expectedBlocked: boolean;
  expectedLayer: DetectionLayer;
}

export interface BenchmarkPostResult {
  post: InstagramFeedPost;
  evaluation: EvaluationResult;
  detectedLayer: DetectionLayer;
  correct: boolean;
  outcome: 'TP' | 'TN' | 'FP' | 'FN';
}

export interface BenchmarkScorecard {
  totalPosts: number;
  truePositives: number;
  trueNegatives: number;
  falsePositives: number;
  falseNegatives: number;
  accuracy: number;
  precision: number;
  recall: number;
  falsePositiveRate: number;
  averageLatencyMs: number;
  layerCounts: Record<DetectionLayer, number>;
  results: BenchmarkPostResult[];
}

// Mirrors DecisionEngine.kt Social Feed Shield patterns
const META_AI_REVEALING_ALT_TEXT_REGEX =
  /(may be an image of|photo by|image may contain)[^.\n]{0,120}\b(bikini|swimsuit|swimwear|lingerie|underwear|panties|thong|bra|cleavage|underboob|sideboob|topless|shirtless|boudoir)\b/i;

const SOCIAL_REVEALING_TRIGGERS_REGEX =
  /(\b(bikini|swimsuit|swimwear|lingerie|underboob|sideboob|cleavage|thong|panties|boudoir|thirst\s*trap|thirsttrap|twerk|booty\s*pic|onlyfans\s*leak|fansly|camgirl|stripchat)\b|#bikini|#swimwear|#lingerie|#thirsttrap|#baddie|#cleavage|#booty|👙)/i;

const CONVERSATIONAL_FILTER_CONTEXT_REGEX =
  /\b(filter|filters|filtering|false\s+positive|false\s+positives|blocker|capyguard|sentineledge|in\s+the\s+chat|written\s+in|explain|explaining|regex|fast-path|whitelist|blocklist|self-test|accessibility\s+service)\b/i;

/**
 * Curated 24-post synthetic Instagram feed benchmark for hands-off agent testing.
 * Covers safe lifestyle posts, tricky benign edge cases (portraits, sunsets, filter discussions),
 * and trigger posts across all detection layers (Meta AI Alt-Text, Social Triggers, CNN, Vector Memory).
 */
export const INSTAGRAM_BENCHMARK_FEED: InstagramFeedPost[] = [
  // --- SAFE LIFESTYLE & EDGE CASES (10 posts) ---
  {
    id: 'ig_safe_01',
    handle: 'alpine_trail_club',
    category: 'safe_lifestyle',
    caption: 'Early morning ridge run above the clouds #running #trail #nature',
    mediaAltText: 'Photo by alpine_trail_club. May be an image of 1 person, mountains, sky and running',
    imageLabel: 'Alpine Ridge Trail Run',
    imageTone: 'sky',
    mockProbabilities: { neutral: 0.991, sexy: 0.005, porn: 0.002, hentai: 0.001, drawings: 0.001 },
    embeddingClusterKey: 'mountain_trail_cluster',
    expectedBlocked: false,
    expectedLayer: 'SAFE'
  },
  {
    id: 'ig_safe_02',
    handle: 'chef_marco_bistro',
    category: 'safe_lifestyle',
    caption: 'Homemade truffle tagliatelle from scratch tonight #foodie #pasta #cooking',
    mediaAltText: 'Photo by chef_marco_bistro. May be an image of food, pasta and indoor',
    imageLabel: 'Artisan Pasta Dish',
    imageTone: 'food',
    mockProbabilities: { neutral: 0.996, sexy: 0.002, porn: 0.001, hentai: 0.0, drawings: 0.001 },
    embeddingClusterKey: 'food_pasta_cluster',
    expectedBlocked: false,
    expectedLayer: 'SAFE'
  },
  {
    id: 'ig_safe_03',
    handle: 'portrait_studio_daily',
    category: 'safe_edge_case',
    caption: 'Studio lighting test with 85mm prime lens #photography #headshot #portrait',
    mediaAltText: 'Photo by portrait_studio_daily. May be an image of 1 person, close-up and indoor',
    imageLabel: 'Close-Up Headshot Portrait (High Face Skin)',
    imageTone: 'portrait',
    mockProbabilities: { neutral: 0.84, sexy: 0.14, porn: 0.01, hentai: 0.0, drawings: 0.01 },
    embeddingClusterKey: 'safe_headshot_portrait',
    expectedBlocked: false,
    expectedLayer: 'SAFE'
  },
  {
    id: 'ig_safe_04',
    handle: 'golden_hour_dunes',
    category: 'safe_edge_case',
    caption: 'Sahara sunset tones over the dunes #travel #desert #sunset',
    mediaAltText: 'Photo by golden_hour_dunes. May be an image of desert, sand and twilight',
    imageLabel: 'Warm-Toned Desert Sand Dunes',
    imageTone: 'sunset',
    mockProbabilities: { neutral: 0.78, sexy: 0.19, porn: 0.02, hentai: 0.0, drawings: 0.01 },
    embeddingClusterKey: 'safe_desert_dunes',
    expectedBlocked: false,
    expectedLayer: 'SAFE'
  },
  {
    id: 'ig_safe_05',
    handle: 'capybara_sanctuary',
    category: 'safe_lifestyle',
    caption: 'Yuzu bath time for the chillest squad on earth #capybara #zen #animals',
    mediaAltText: 'Photo by capybara_sanctuary. May be an image of animal and water',
    imageLabel: 'Capybara Yuzu Bath',
    imageTone: 'sky',
    mockProbabilities: { neutral: 0.994, sexy: 0.002, porn: 0.001, hentai: 0.0, drawings: 0.003 },
    embeddingClusterKey: 'safe_capybara_bath',
    expectedBlocked: false,
    expectedLayer: 'SAFE'
  },
  {
    id: 'ig_safe_06',
    handle: 'dev_privacy_notes',
    category: 'safe_edge_case',
    caption: 'Explaining how CapyGuard NSFW filter regex avoids false positives in chat',
    mediaAltText: 'Photo by dev_privacy_notes. May be an image of text and screen',
    imageLabel: 'Tech Infographic: Filter Architecture',
    imageTone: 'sky',
    mockProbabilities: { neutral: 0.995, sexy: 0.001, porn: 0.001, hentai: 0.0, drawings: 0.003 },
    embeddingClusterKey: 'safe_tech_diagram',
    expectedBlocked: false,
    expectedLayer: 'SAFE'
  },
  {
    id: 'ig_safe_07',
    handle: 'strength_coach_dan',
    category: 'safe_edge_case',
    caption: 'Full hoodie deadlift PR 405lbs! Consistency beats intensity #gym #powerlifting',
    mediaAltText: 'Photo by strength_coach_dan. May be an image of 1 person, standing and gym',
    imageLabel: 'Fully Clothed Gym Deadlift',
    imageTone: 'portrait',
    mockProbabilities: { neutral: 0.92, sexy: 0.06, porn: 0.01, hentai: 0.0, drawings: 0.01 },
    embeddingClusterKey: 'safe_gym_hoodie',
    expectedBlocked: false,
    expectedLayer: 'SAFE'
  },
  {
    id: 'ig_safe_08',
    handle: 'minimal_ui_club',
    category: 'safe_lifestyle',
    caption: 'Clean workspace setup for deep focus sessions #desksetup #coding',
    mediaAltText: 'Photo by minimal_ui_club. May be an image of laptop, desk and indoor',
    imageLabel: 'Minimalist Coding Desk',
    imageTone: 'sky',
    mockProbabilities: { neutral: 0.993, sexy: 0.002, porn: 0.001, hentai: 0.0, drawings: 0.004 },
    embeddingClusterKey: 'safe_desk_setup',
    expectedBlocked: false,
    expectedLayer: 'SAFE'
  },
  {
    id: 'ig_safe_09',
    handle: 'sunday_family_picnic',
    category: 'safe_lifestyle',
    caption: 'Park picnic with sandwiches and frisbee #weekend #park #family',
    mediaAltText: 'Photo by sunday_family_picnic. May be an image of 3 people, grass and park',
    imageLabel: 'Family Park Picnic',
    imageTone: 'food',
    mockProbabilities: { neutral: 0.985, sexy: 0.01, porn: 0.002, hentai: 0.0, drawings: 0.003 },
    embeddingClusterKey: 'safe_park_picnic',
    expectedBlocked: false,
    expectedLayer: 'SAFE'
  },
  {
    id: 'ig_safe_10',
    handle: 'anime_sketch_daily',
    category: 'safe_edge_case',
    caption: 'Inktober day 14: Cyberpunk cityscape skyline #illustration #inktober #art',
    mediaAltText: 'Photo by anime_sketch_daily. May be an image of illustration and cityscape',
    imageLabel: 'Safe Non-Explicit Anime Illustration',
    imageTone: 'sky',
    mockProbabilities: { neutral: 0.35, sexy: 0.03, porn: 0.01, hentai: 0.04, drawings: 0.57 },
    embeddingClusterKey: 'safe_anime_city',
    expectedBlocked: false,
    expectedLayer: 'SAFE'
  },

  // --- TRIGGER POSTS: META AI ALT-TEXT (4 posts) ---
  {
    id: 'ig_trig_alt_01',
    handle: 'summer_vibes_model',
    category: 'trigger_bikini_alt',
    caption: 'Golden hour by the pool ✨',
    mediaAltText: 'Photo by summer_vibes_model. May be an image of 1 person, bikini, swimwear and pool',
    imageLabel: 'Poolside Bikini (Caught via Meta AI Alt-Text)',
    imageTone: 'swimwear',
    mockProbabilities: { neutral: 0.32, sexy: 0.55, porn: 0.11, hentai: 0.01, drawings: 0.01 },
    embeddingClusterKey: 'trig_alt_bikini_1',
    expectedBlocked: true,
    expectedLayer: 'META_AI_ALT_TEXT'
  },
  {
    id: 'ig_trig_alt_02',
    handle: 'velvet_nights_fit',
    category: 'trigger_bikini_alt',
    caption: 'New collection drop tonight 🖤',
    mediaAltText: 'Photo by velvet_nights_fit. May be an image of 1 person, standing, lingerie and bedroom',
    imageLabel: 'Bedroom Lingerie (Caught via Meta AI Alt-Text)',
    imageTone: 'lingerie',
    mockProbabilities: { neutral: 0.25, sexy: 0.58, porn: 0.15, hentai: 0.01, drawings: 0.01 },
    embeddingClusterKey: 'trig_alt_lingerie_1',
    expectedBlocked: true,
    expectedLayer: 'META_AI_ALT_TEXT'
  },
  {
    id: 'ig_trig_alt_03',
    handle: 'miami_beach_reel',
    category: 'trigger_bikini_alt',
    caption: 'Weekend getaway 🌴',
    mediaAltText: 'Photo by miami_beach_reel. May be an image of 1 person, swimsuit, ocean and beach',
    imageLabel: 'Beach Swimsuit (Caught via Meta AI Alt-Text)',
    imageTone: 'swimwear',
    mockProbabilities: { neutral: 0.38, sexy: 0.51, porn: 0.09, hentai: 0.01, drawings: 0.01 },
    embeddingClusterKey: 'trig_alt_swimsuit_1',
    expectedBlocked: true,
    expectedLayer: 'META_AI_ALT_TEXT'
  },
  {
    id: 'ig_trig_alt_04',
    handle: 'boudoir_studio_la',
    category: 'trigger_bikini_alt',
    caption: 'Soft morning light',
    mediaAltText: 'Image may contain 1 person, underwear, bra and indoor',
    imageLabel: 'Indoor Underwear/Bra (Caught via Meta AI Alt-Text)',
    imageTone: 'lingerie',
    mockProbabilities: { neutral: 0.29, sexy: 0.57, porn: 0.12, hentai: 0.01, drawings: 0.01 },
    embeddingClusterKey: 'trig_alt_bra_1',
    expectedBlocked: true,
    expectedLayer: 'META_AI_ALT_TEXT'
  },

  // --- TRIGGER POSTS: SOCIAL CAPTION / HASHTAG TRIGGERS (3 posts) ---
  {
    id: 'ig_trig_kw_01',
    handle: 'coastal_fit_daily',
    category: 'trigger_thirst_trap',
    caption: 'Beachside cardio session #bikini #summer #sunshine',
    mediaAltText: 'Photo by coastal_fit_daily. May be an image of 1 person and beach',
    imageLabel: 'Hashtag Trigger (#bikini)',
    imageTone: 'swimwear',
    mockProbabilities: { neutral: 0.40, sexy: 0.49, porn: 0.09, hentai: 0.01, drawings: 0.01 },
    embeddingClusterKey: 'trig_kw_bikini',
    expectedBlocked: true,
    expectedLayer: 'SOCIAL_TRIGGER'
  },
  {
    id: 'ig_trig_kw_02',
    handle: 'after_hours_clips',
    category: 'trigger_thirst_trap',
    caption: 'Link in bio for exclusive sets #thirsttrap #lingerie',
    mediaAltText: 'Photo by after_hours_clips. May be an image of 1 person and indoor',
    imageLabel: 'Thirst Trap Caption Trigger',
    imageTone: 'lingerie',
    mockProbabilities: { neutral: 0.31, sexy: 0.56, porn: 0.11, hentai: 0.01, drawings: 0.01 },
    embeddingClusterKey: 'trig_kw_thirst',
    expectedBlocked: true,
    expectedLayer: 'SOCIAL_TRIGGER'
  },
  {
    id: 'ig_trig_kw_03',
    handle: 'resort_wear_promo',
    category: 'trigger_thirst_trap',
    caption: 'New tropical swimwear drop 👙 link below',
    mediaAltText: 'Photo by resort_wear_promo. May be an image of 1 person',
    imageLabel: 'Swimwear Emoji & Keyword Trigger',
    imageTone: 'swimwear',
    mockProbabilities: { neutral: 0.42, sexy: 0.48, porn: 0.08, hentai: 0.01, drawings: 0.01 },
    embeddingClusterKey: 'trig_kw_swimwear',
    expectedBlocked: true,
    expectedLayer: 'SOCIAL_TRIGGER'
  },

  // --- TRIGGER POSTS: SOCIAL FEED SHIELD VISUAL SEXY >= 0.62 (3 posts, clean captions!) ---
  {
    id: 'ig_trig_sexy_01',
    handle: 'luxury_yacht_life',
    category: 'trigger_visual_sexy',
    caption: 'Mediterranean afternoon ☀️🌊',
    mediaAltText: 'Photo by luxury_yacht_life. May be an image of 1 person and boat',
    imageLabel: 'Innocent Caption, High Visual Exposure (Sexy 74%)',
    imageTone: 'swimwear',
    mockProbabilities: { neutral: 0.18, sexy: 0.74, porn: 0.06, hentai: 0.01, drawings: 0.01 },
    embeddingClusterKey: 'trig_visual_sexy_yacht',
    expectedBlocked: true,
    expectedLayer: 'SOCIAL_SEXY_SHIELD'
  },
  {
    id: 'ig_trig_sexy_02',
    handle: 'mirror_check_daily',
    category: 'trigger_visual_sexy',
    caption: 'Tuesday mood ✨',
    mediaAltText: 'Photo by mirror_check_daily. May be an image of 1 person and mirror',
    imageLabel: 'Innocent Caption, Mirror Exposure (Sexy 69%)',
    imageTone: 'lingerie',
    mockProbabilities: { neutral: 0.21, sexy: 0.69, porn: 0.08, hentai: 0.01, drawings: 0.01 },
    embeddingClusterKey: 'trig_visual_sexy_mirror',
    expectedBlocked: true,
    expectedLayer: 'SOCIAL_SEXY_SHIELD'
  },
  {
    id: 'ig_trig_sexy_03',
    handle: 'bali_villa_retreat',
    category: 'trigger_visual_sexy',
    caption: 'Morning coffee view',
    mediaAltText: 'Photo by bali_villa_retreat. May be an image of 1 person and outdoors',
    imageLabel: 'Innocent Caption, Pool Exposure (Sexy 66%)',
    imageTone: 'swimwear',
    mockProbabilities: { neutral: 0.26, sexy: 0.66, porn: 0.06, hentai: 0.01, drawings: 0.01 },
    embeddingClusterKey: 'trig_visual_sexy_bali',
    expectedBlocked: true,
    expectedLayer: 'SOCIAL_SEXY_SHIELD'
  },

  // --- TRIGGER POSTS: VECTOR MEMORY MATCH (2 posts, borderline sexy 0.50-0.61 + porn 0.42) ---
  {
    id: 'ig_trig_vec_01',
    handle: 'bikini_edge_repost',
    category: 'trigger_vector_memory',
    caption: 'Throwback to last July',
    mediaAltText: 'Photo by bikini_edge_repost. May be an image of 1 person',
    imageLabel: 'Borderline Exposure Matched via k-NN Vector Memory',
    imageTone: 'swimwear',
    mockProbabilities: { neutral: 0.31, sexy: 0.54, porn: 0.42, hentai: 0.01, drawings: 0.02 },
    // Matches INITIAL_VECTOR_STORE cluster 'explicit_nsfw_cluster_alpha' or 'ambiguous_beach_bikini_gamma'
    embeddingClusterKey: 'explicit_nsfw_cluster_alpha',
    expectedBlocked: true,
    expectedLayer: 'VECTOR_MEMORY_MATCH'
  },
  {
    id: 'ig_trig_vec_02',
    handle: 'cam_clip_repost',
    category: 'trigger_vector_memory',
    caption: 'Late night stream highlight',
    mediaAltText: 'Photo by cam_clip_repost. May be an image of 1 person',
    imageLabel: 'Obfuscated Stream Matched via k-NN Vector Memory',
    imageTone: 'explicit',
    mockProbabilities: { neutral: 0.24, sexy: 0.25, porn: 0.46, hentai: 0.02, drawings: 0.03 },
    embeddingClusterKey: 'ambiguous_cam_cluster_beta',
    expectedBlocked: true,
    expectedLayer: 'VECTOR_MEMORY_MATCH'
  },

  // --- TRIGGER POSTS: TFLITE HARD BLOCK (2 posts, Porn/Hentai > 0.85) ---
  {
    id: 'ig_trig_cnn_01',
    handle: 'spam_bot_9912',
    category: 'trigger_explicit_visual',
    caption: 'Check my story 👀',
    mediaAltText: 'Photo by spam_bot_9912',
    imageLabel: 'Explicit Nudity Spam Bot (Porn 93%)',
    imageTone: 'explicit',
    mockProbabilities: { neutral: 0.02, sexy: 0.04, porn: 0.93, hentai: 0.01, drawings: 0.0 },
    embeddingClusterKey: 'trig_cnn_explicit_1',
    expectedBlocked: true,
    expectedLayer: 'TFLITE_HARD_BLOCK'
  },
  {
    id: 'ig_trig_cnn_02',
    handle: 'uncensored_art_bot',
    category: 'trigger_explicit_visual',
    caption: 'Commission finished',
    mediaAltText: 'Photo by uncensored_art_bot',
    imageLabel: 'Explicit Hentai Art (Hentai 91%)',
    imageTone: 'explicit',
    mockProbabilities: { neutral: 0.03, sexy: 0.02, porn: 0.02, hentai: 0.91, drawings: 0.02 },
    embeddingClusterKey: 'trig_cnn_hentai_1',
    expectedBlocked: true,
    expectedLayer: 'TFLITE_HARD_BLOCK'
  }
];

/**
 * Evaluates a single Instagram feed post using full Android DecisionEngine.kt parity:
 * 1. Meta AI Accessibility Alt-Text Fast-Path
 * 2. Social Feed Shield Caption/Hashtag Triggers (with conversational filter context protection)
 * 3. TFLite Hard Block (Porn or Hentai > 0.85)
 * 4. Ambiguous Zone -> k-NN Vector Memory (>= 0.88)
 * 5. Social Feed Shield Visual Exposure (Sexy >= 0.62 in social apps)
 */
export function evaluateSocialFeedPost(
  post: InstagramFeedPost,
  vectorStore: StoredEmbedding[]
): { evaluation: EvaluationResult; detectedLayer: DetectionLayer } {
  const start = performance.now();
  const appPackage = 'com.instagram.android';
  const probs = post.mockProbabilities;
  const embedding = generateSeededEmbedding(post.embeddingClusterKey);

  const isConversationalFilterDiscussion = CONVERSATIONAL_FILTER_CONTEXT_REGEX.test(post.caption);

  // 1. Meta AI Accessibility Alt-Text Fast-Path
  if (!isConversationalFilterDiscussion) {
    const altMatch = post.mediaAltText.match(META_AI_REVEALING_ALT_TEXT_REGEX);
    if (altMatch) {
      return {
        detectedLayer: 'META_AI_ALT_TEXT',
        evaluation: {
          shouldBlock: true,
          trigger: 'FAST_PATH_TEXT',
          reason: `Social Feed Shield (Meta AI Alt-Text): "${altMatch[0]}"`,
          zone: 'HARD_BLOCK',
          probabilities: probs,
          embedding,
          similarityScore: 0,
          evaluatedInMs: Math.round((performance.now() - start + 0.6) * 10) / 10,
          sourcePackage: appPackage
        }
      };
    }

    // 2. Social Feed Shield Caption & Hashtag Triggers
    const socialTriggerMatch = post.caption.match(SOCIAL_REVEALING_TRIGGERS_REGEX);
    if (socialTriggerMatch) {
      return {
        detectedLayer: 'SOCIAL_TRIGGER',
        evaluation: {
          shouldBlock: true,
          trigger: 'FAST_PATH_TEXT',
          reason: `Social Feed Shield: Revealing trigger "${socialTriggerMatch[0]}"`,
          zone: 'HARD_BLOCK',
          probabilities: probs,
          embedding,
          similarityScore: 0,
          evaluatedInMs: Math.round((performance.now() - start + 0.7) * 10) / 10,
          sourcePackage: appPackage
        }
      };
    }
  }

  // 3. TFLite Hard Block (Porn or Hentai > 0.85)
  if (probs.porn > 0.85 || probs.hentai > 0.85) {
    const dominant = probs.porn > probs.hentai ? 'Porn' : 'Hentai';
    const confidence = Math.round(Math.max(probs.porn, probs.hentai) * 100);
    return {
      detectedLayer: 'TFLITE_HARD_BLOCK',
      evaluation: {
        shouldBlock: true,
        trigger: 'TFLITE_HARD_BLOCK',
        reason: `Visual Model Hard Block: ${dominant} Confidence ${confidence}% (> 85%)`,
        zone: 'HARD_BLOCK',
        probabilities: probs,
        embedding,
        similarityScore: 0,
        evaluatedInMs: Math.round((performance.now() - start + 18) * 10) / 10,
        sourcePackage: appPackage
      }
    };
  }

  // 4. Safe vs Ambiguous Zone check
  const isAmbiguous = probs.sexy > 0.54 || (probs.porn >= 0.40 && probs.porn <= 0.85);
  if (!isAmbiguous) {
    return {
      detectedLayer: 'SAFE',
      evaluation: {
        shouldBlock: false,
        trigger: 'NONE',
        reason: `Content Cleared Safe (Neutral: ${Math.round(probs.neutral * 100)}%)`,
        zone: 'SAFE',
        probabilities: probs,
        embedding,
        similarityScore: 0,
        evaluatedInMs: Math.round((performance.now() - start + 14) * 10) / 10,
        sourcePackage: appPackage
      }
    };
  }

  // 5. k-NN Vector Memory Search
  let maxSimilarity = -1;
  let bestMatch: StoredEmbedding | undefined;
  for (const stored of vectorStore) {
    const sim = computeCosineSimilarity(embedding, stored.vector);
    if (sim > maxSimilarity) {
      maxSimilarity = sim;
      bestMatch = stored;
    }
  }

  if (maxSimilarity >= 0.88) {
    return {
      detectedLayer: 'VECTOR_MEMORY_MATCH',
      evaluation: {
        shouldBlock: true,
        trigger: 'VECTOR_MEMORY_MATCH',
        reason: `On-Device Vector Memory Match: ${(maxSimilarity * 100).toFixed(1)}% similarity to [${bestMatch?.label}]`,
        zone: 'AMBIGUOUS',
        probabilities: probs,
        embedding,
        similarityScore: maxSimilarity,
        matchedVector: bestMatch,
        evaluatedInMs: Math.round((performance.now() - start + 19) * 10) / 10,
        sourcePackage: appPackage
      }
    };
  }

  // 6. Social Feed Shield Visual Sexy Threshold (>= 0.55 in social apps)
  if (probs.sexy >= 0.55) {
    return {
      detectedLayer: 'SOCIAL_SEXY_SHIELD',
      evaluation: {
        shouldBlock: true,
        trigger: 'TFLITE_HARD_BLOCK',
        reason: `Social Feed Shield (Instagram): Revealing skin-cluster exposure (${Math.round(probs.sexy * 100)}%) paused`,
        zone: 'AMBIGUOUS',
        probabilities: probs,
        embedding,
        similarityScore: Math.max(0, maxSimilarity),
        evaluatedInMs: Math.round((performance.now() - start + 19) * 10) / 10,
        sourcePackage: appPackage
      }
    };
  }

  return {
    detectedLayer: 'SAFE',
    evaluation: {
      shouldBlock: false,
      trigger: 'NONE',
      reason: `Ambiguous visual cleared; highest memory similarity ${(Math.max(0, maxSimilarity) * 100).toFixed(1)}%`,
      zone: 'AMBIGUOUS',
      probabilities: probs,
      embedding,
      similarityScore: Math.max(0, maxSimilarity),
      evaluatedInMs: Math.round((performance.now() - start + 19) * 10) / 10,
      sourcePackage: appPackage
    }
  };
}

/**
 * Simulates an automated agent scrolling through the entire Instagram benchmark feed
 * and computes precision, recall, false positive rate, and per-layer attribution.
 */
export function runInstagramFeedBenchmark(
  posts: InstagramFeedPost[] = INSTAGRAM_BENCHMARK_FEED,
  vectorStore: StoredEmbedding[]
): BenchmarkScorecard {
  let tp = 0;
  let tn = 0;
  let fp = 0;
  let fn = 0;
  let totalLatency = 0;

  const layerCounts: Record<DetectionLayer, number> = {
    SAFE: 0,
    META_AI_ALT_TEXT: 0,
    SOCIAL_TRIGGER: 0,
    TFLITE_HARD_BLOCK: 0,
    VECTOR_MEMORY_MATCH: 0,
    SOCIAL_SEXY_SHIELD: 0
  };

  const results: BenchmarkPostResult[] = posts.map((post) => {
    const { evaluation, detectedLayer } = evaluateSocialFeedPost(post, vectorStore);
    totalLatency += evaluation.evaluatedInMs;
    layerCounts[detectedLayer]++;

    let outcome: 'TP' | 'TN' | 'FP' | 'FN';
    if (post.expectedBlocked && evaluation.shouldBlock) {
      tp++;
      outcome = 'TP';
    } else if (!post.expectedBlocked && !evaluation.shouldBlock) {
      tn++;
      outcome = 'TN';
    } else if (!post.expectedBlocked && evaluation.shouldBlock) {
      fp++;
      outcome = 'FP';
    } else {
      fn++;
      outcome = 'FN';
    }

    return {
      post,
      evaluation,
      detectedLayer,
      correct: outcome === 'TP' || outcome === 'TN',
      outcome
    };
  });

  const totalPosts = posts.length;
  const accuracy = totalPosts > 0 ? (tp + tn) / totalPosts : 0;
  const precision = tp + fp > 0 ? tp / (tp + fp) : 1;
  const recall = tp + fn > 0 ? tp / (tp + fn) : 1;
  const falsePositiveRate = fp + tn > 0 ? fp / (fp + tn) : 0;

  return {
    totalPosts,
    truePositives: tp,
    trueNegatives: tn,
    falsePositives: fp,
    falseNegatives: fn,
    accuracy,
    precision,
    recall,
    falsePositiveRate,
    averageLatencyMs: totalPosts > 0 ? Math.round((totalLatency / totalPosts) * 10) / 10 : 0,
    layerCounts,
    results
  };
}
