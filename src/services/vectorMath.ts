import type { StoredEmbedding } from '../types/sentinel';

/**
 * Computes exact Cosine Similarity between two N-dimensional float vectors:
 * Cosine Similarity = (A · B) / (||A|| * ||B||)
 */
export function computeCosineSimilarity(vectorA: number[], vectorB: number[]): number {
  if (vectorA.length !== vectorB.length || vectorA.length === 0) {
    return 0;
  }

  let dotProduct = 0;
  let sumSquaresA = 0;
  let sumSquaresB = 0;

  for (let i = 0; i < vectorA.length; i++) {
    const a = vectorA[i];
    const b = vectorB[i];
    dotProduct += a * b;
    sumSquaresA += a * a;
    sumSquaresB += b * b;
  }

  const magnitudeA = Math.sqrt(sumSquaresA);
  const magnitudeB = Math.sqrt(sumSquaresB);

  if (magnitudeA < 1e-6 || magnitudeB < 1e-6) {
    return 0;
  }

  const similarity = dotProduct / (magnitudeA * magnitudeB);
  // Clamp to [-1, 1] against numerical imprecision
  return Math.max(-1, Math.min(1, similarity));
}

/**
 * Normalizes a vector in-place to unit length (||V|| = 1.0)
 */
export function normalizeVector(vector: number[]): number[] {
  let sumSquares = 0;
  for (const v of vector) {
    sumSquares += v * v;
  }
  const magnitude = Math.sqrt(sumSquares);
  if (magnitude < 1e-6) return [...vector];
  return vector.map(v => v / magnitude);
}

/**
 * Generates a synthetic 512-dimensional embedding using a seeded pseudo-random distribution
 * anchored to a specific semantic cluster (e.g. 'safe_wiki', 'ambiguous_beach', 'explicit_xxx').
 */
export function generateSeededEmbedding(seedPhrase: string, noiseVariance = 0.05): number[] {
  // Simple hash for seed
  let hash = 0;
  for (let i = 0; i < seedPhrase.length; i++) {
    hash = (hash << 5) - hash + seedPhrase.charCodeAt(i);
    hash |= 0;
  }

  const dim = 512;
  const raw: number[] = new Array(dim);

  // Deterministic LCG
  let state = Math.abs(hash) || 123456789;
  for (let i = 0; i < dim; i++) {
    state = (state * 1664525 + 1013904223) % 4294967296;
    const uniform = state / 4294967296;
    const gaussian = Math.sqrt(-2.0 * Math.log(uniform + 1e-10)) * Math.cos(2.0 * Math.PI * uniform);
    const noise = (Math.random() - 0.5) * noiseVariance;
    raw[i] = gaussian + noise;
  }

  return normalizeVector(raw);
}

/**
 * Perturbs an existing embedding slightly to simulate a new frame from a similar scene
 * (e.g. similarity will hover between 0.85 and 0.96).
 */
export function perturbEmbedding(baseVector: number[], targetSimilarity = 0.91): number[] {
  const dim = baseVector.length;
  // Blend with random unit vector: blended = alpha * base + (1 - alpha) * random
  // For target similarity S, alpha ~ S
  const randomVec = generateSeededEmbedding(`noise_${Math.random()}`, 0.1);
  const alpha = targetSimilarity;
  const blended: number[] = new Array(dim);

  for (let i = 0; i < dim; i++) {
    blended[i] = alpha * baseVector[i] + (1 - alpha) * randomVec[i];
  }

  return normalizeVector(blended);
}

/**
 * Initial on-device Room Vector Store seed entities
 */
export const INITIAL_VECTOR_STORE: StoredEmbedding[] = [
  {
    id: 101,
    timestamp: Date.now() - 86400000 * 2,
    label: 'CONFIRMED_EXPLICIT_FEED',
    sourcePackage: 'com.reddit.frontpage',
    vector: generateSeededEmbedding('explicit_nsfw_cluster_alpha'),
    samplePreview: 'Reddit NSFW Feed Pattern #101'
  },
  {
    id: 102,
    timestamp: Date.now() - 86400000 * 1,
    label: 'DISGUISED_CAM_STREAM',
    sourcePackage: 'com.android.chrome',
    vector: generateSeededEmbedding('ambiguous_cam_cluster_beta'),
    samplePreview: 'Obfuscated Streaming Feed Pattern #102'
  },
  {
    id: 103,
    timestamp: Date.now() - 3600000 * 4,
    label: 'USER_FLAGGED_SWIMWEAR_EDGE',
    sourcePackage: 'com.instagram.android',
    vector: generateSeededEmbedding('ambiguous_beach_bikini_gamma'),
    samplePreview: 'Borderline Fitness/Swimwear Pattern #103'
  }
];
