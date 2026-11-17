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
});
