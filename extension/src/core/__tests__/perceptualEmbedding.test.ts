import { describe, expect, it } from 'vitest';
import {
  computeFastDHash64FromRgba,
  computePerceptualClassificationFromRgba,
  EMBEDDING_DIM,
  INPUT_HEIGHT,
  INPUT_WIDTH,
} from '../perceptualEmbedding.ts';
import { computeCosineSimilarity } from '../vectorMath.ts';

function createSolidRgba(r: number, g: number, b: number): Uint8ClampedArray {
  const buf = new Uint8ClampedArray(INPUT_WIDTH * INPUT_HEIGHT * 4);
  for (let i = 0; i < INPUT_WIDTH * INPUT_HEIGHT; i++) {
    const offset = i * 4;
    buf[offset] = r;
    buf[offset + 1] = g;
    buf[offset + 2] = b;
    buf[offset + 3] = 255;
  }
  return buf;
}

describe('perceptualEmbedding (512-dim YCbCr spatial descriptor)', () => {
  it('produces an L2-normalized 512-dim vector with low NSFW scores on dark UI screens', () => {
    const darkUi = createSolidRgba(18, 24, 38);
    const result = computePerceptualClassificationFromRgba(darkUi);

    expect(result.embedding).toHaveLength(EMBEDDING_DIM);
    const norm = Math.sqrt(result.embedding.reduce((sum, v) => sum + v * v, 0));
    expect(norm).toBeCloseTo(1.0, 4);
    expect(result.overallSkinRatio).toBe(0);
    expect(result.probabilities.neutral).toBeGreaterThan(0.95);
    expect(result.probabilities.sexy).toBe(0);
    expect(result.probabilities.porn).toBe(0);
  });

  it('detects high center-viewport skin-tone exposure and distinguishes it from dark UI', () => {
    const darkUi = createSolidRgba(18, 24, 38);
    const centerSkin = createSolidRgba(18, 24, 38);

    // Paint a skin-tone region in the center 6x6 grid cells (x, y in 28..196)
    for (let y = 28; y < 196; y++) {
      for (let x = 28; x < 196; x++) {
        const offset = (y * INPUT_WIDTH + x) * 4;
        centerSkin[offset] = 215;
        centerSkin[offset + 1] = 160;
        centerSkin[offset + 2] = 130;
      }
    }

    const darkResult = computePerceptualClassificationFromRgba(darkUi);
    const skinResult = computePerceptualClassificationFromRgba(centerSkin);

    expect(skinResult.centerSkinRatio).toBeGreaterThan(0.9);
    expect(skinResult.probabilities.sexy).toBeGreaterThan(0.8);
    expect(skinResult.probabilities.porn).toBeGreaterThan(0.75);

    const selfSim = computeCosineSimilarity(skinResult.embedding, skinResult.embedding);
    const crossSim = computeCosineSimilarity(darkResult.embedding, skinResult.embedding);
    expect(selfSim).toBeCloseTo(1.0, 4);
    expect(crossSim).toBeLessThan(0.92);
  });

  it('computes deterministic 64-bit dHash strings', () => {
    const gradient = new Uint8ClampedArray(INPUT_WIDTH * INPUT_HEIGHT * 4);
    for (let y = 0; y < INPUT_HEIGHT; y++) {
      for (let x = 0; x < INPUT_WIDTH; x++) {
        const offset = (y * INPUT_WIDTH + x) * 4;
        const val = Math.floor((x / INPUT_WIDTH) * 255);
        gradient[offset] = val;
        gradient[offset + 1] = val;
        gradient[offset + 2] = val;
        gradient[offset + 3] = 255;
      }
    }

    const hashA = computeFastDHash64FromRgba(gradient);
    const hashB = computeFastDHash64FromRgba(gradient);
    expect(hashA).toHaveLength(16);
    expect(hashA).toBe(hashB);
    expect(hashA).not.toBe('0000000000000000');
  });
});
