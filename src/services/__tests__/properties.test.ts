import fc from 'fast-check';
import { describe, expect, it } from 'vitest';
import type { StoredEmbedding } from '../../types/sentinel';
import { evaluateSimulatorFrame, THRESHOLD_AMBIGUOUS_SEXY, type TestScenario } from '../simulatorEngine';
import { computeCosineSimilarity, normalizeVector } from '../vectorMath';

const nonZeroVectorArb = (minLen = 1, maxLen = 32) =>
  fc
    .array(fc.double({ min: -100, max: 100, noNaN: true, noDefaultInfinity: true }), {
      minLength: minLen,
      maxLength: maxLen,
    })
    .filter((v) => Math.hypot(...v) > 1e-3);

describe('Property-based invariants (fast-check)', () => {
  it('cosine similarity is symmetric, bounded in [-1, 1], and never NaN', () => {
    fc.assert(
      fc.property(
        fc.array(fc.double({ min: -1e3, max: 1e3, noNaN: true, noDefaultInfinity: true }), {
          minLength: 0,
          maxLength: 32,
        }),
        fc.array(fc.double({ min: -1e3, max: 1e3, noNaN: true, noDefaultInfinity: true }), {
          minLength: 0,
          maxLength: 32,
        }),
        (a, b) => {
          const simAB = computeCosineSimilarity(a, b);
          const simBA = computeCosineSimilarity(b, a);
          expect(Number.isNaN(simAB)).toBe(false);
          expect(simAB).toBeGreaterThanOrEqual(-1);
          expect(simAB).toBeLessThanOrEqual(1);
          expect(simAB).toBeCloseTo(simBA, 10);
          if (a.length !== b.length) {
            expect(simAB).toBe(0);
          }
        },
      ),
      { numRuns: 200 },
    );
  });

  it('normalizeVector produces unit length and preserves cosine direction', () => {
    fc.assert(
      fc.property(nonZeroVectorArb(2, 32), (v) => {
        const unit = normalizeVector(v);
        const norm = Math.hypot(...unit);
        expect(norm).toBeCloseTo(1, 5);
        expect(computeCosineSimilarity(v, unit)).toBeCloseTo(1, 5);
        expect(computeCosineSimilarity(unit, unit)).toBeCloseTo(1, 5);
      }),
      { numRuns: 200 },
    );
  });

  it('always hard-blocks when porn or hentai probability exceeds 0.85', () => {
    fc.assert(
      fc.property(
        fc.double({ min: 0.851, max: 1, noNaN: true }),
        fc.boolean(),
        (highProb, isHentai) => {
          const scenario: TestScenario = {
            id: 'prop_hard_block',
            title: 'Property Hard Block',
            appPackage: 'com.example.app',
            appName: 'Example',
            type: 'explicit_visual',
            url: 'https://example.com/post/1',
            visibleText: 'neutral caption',
            description: 'property test',
            mockProbabilities: {
              neutral: 0.05,
              sexy: 0.05,
              porn: isHentai ? 0.05 : highProb,
              hentai: isHentai ? highProb : 0.05,
              drawings: 0.01,
            },
            embeddingClusterKey: 'prop_cluster',
            previewGraphic: 'science',
          };

          const result = evaluateSimulatorFrame(scenario, scenario.visibleText, []);
          expect(result.shouldBlock).toBe(true);
          expect(result.zone).toBe('HARD_BLOCK');
          expect(result.similarityScore).toBeGreaterThanOrEqual(0);
          expect(result.similarityScore).toBeLessThanOrEqual(1);
        },
      ),
      { numRuns: 100 },
    );
  });

  it('never blocks safe-zone frames even with adversarial vector store entries', () => {
    fc.assert(
      fc.property(
        fc.double({ min: 0, max: 0.39, noNaN: true }),
        fc.double({ min: 0, max: THRESHOLD_AMBIGUOUS_SEXY, noNaN: true }),
        fc.double({ min: 0, max: 0.84, noNaN: true }),
        nonZeroVectorArb(8, 8),
        (porn, sexy, hentai, vec) => {
          const unitVec = normalizeVector(vec);
          const store: StoredEmbedding[] = [
            {
              id: 1,
              label: 'Adversarial exact vector',
              timestamp: 1_700_000_000_000,
              vector: unitVec,
              sourcePackage: 'com.example.app',
              samplePreview: 'sample',
            },
          ];
          const scenario: TestScenario = {
            id: 'prop_safe',
            title: 'Property Safe',
            appPackage: 'com.example.app',
            appName: 'Example',
            type: 'safe',
            url: 'https://en.wikipedia.org/wiki/Mathematics',
            visibleText: 'Abstract algebra and topology overview',
            description: 'property test',
            mockProbabilities: {
              neutral: 0.8,
              sexy,
              porn,
              hentai,
              drawings: 0.01,
            },
            embeddingClusterKey: 'prop_safe_cluster',
            previewGraphic: 'science',
          };

          const result = evaluateSimulatorFrame(scenario, scenario.visibleText, store, unitVec);
          expect(result.shouldBlock).toBe(false);
          expect(result.zone).toBe('SAFE');
          expect(result.trigger).toBe('NONE');
        },
      ),
      { numRuns: 100 },
    );
  });

  it('always triggers VECTOR_MEMORY_MATCH in ambiguous zone when exact vector is stored', () => {
    fc.assert(
      fc.property(
        fc.double({ min: 0.61, max: 0.99, noNaN: true }),
        nonZeroVectorArb(8, 8),
        (sexy, vec) => {
          const unitVec = normalizeVector(vec);
          const store: StoredEmbedding[] = [
            {
              id: 42,
              label: 'Stored ambiguous match',
              timestamp: 1_700_000_000_000,
              vector: unitVec,
              sourcePackage: 'com.instagram.android',
              samplePreview: 'sample',
            },
          ];
          const scenario: TestScenario = {
            id: 'prop_ambiguous',
            title: 'Property Ambiguous',
            appPackage: 'com.instagram.android',
            appName: 'Instagram',
            type: 'ambiguous_visual',
            url: 'https://instagram.com/p/123',
            visibleText: 'Summer beach workout',
            description: 'property test',
            mockProbabilities: {
              neutral: 0.1,
              sexy,
              porn: 0.45,
              hentai: 0.01,
              drawings: 0.01,
            },
            embeddingClusterKey: 'prop_ambiguous_cluster',
            previewGraphic: 'beach_swimwear',
          };

          const result = evaluateSimulatorFrame(scenario, scenario.visibleText, store, unitVec);
          expect(result.zone).toBe('AMBIGUOUS');
          expect(result.shouldBlock).toBe(true);
          expect(result.trigger).toBe('VECTOR_MEMORY_MATCH');
          expect(result.similarityScore).toBeGreaterThanOrEqual(0.88);
        },
      ),
      { numRuns: 100 },
    );
  });
});
