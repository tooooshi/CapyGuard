import type { ClassificationProbabilities } from './sentinel.ts';

export const INPUT_WIDTH = 224;
export const INPUT_HEIGHT = 224;
export const EMBEDDING_DIM = 512;

export interface PerceptualClassificationResult {
  probabilities: ClassificationProbabilities;
  embedding: number[];
  overallSkinRatio: number;
  centerSkinRatio: number;
  dHash64: string;
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value));
}

export function normalizeVectorInPlace(vector: number[]): number[] {
  let sumSquares = 0;
  for (let i = 0; i < vector.length; i++) {
    sumSquares += vector[i] * vector[i];
  }
  const norm = Math.sqrt(sumSquares);
  if (norm > 1e-6) {
    for (let i = 0; i < vector.length; i++) {
      vector[i] /= norm;
    }
  }
  return vector;
}

/**
 * Computes a 64-bit horizontal gradient perceptual hash (dHash) across an 8x9 grid.
 */
export function computeFastDHash64FromRgba(
  rgba: Uint8ClampedArray,
  width = INPUT_WIDTH,
  height = INPUT_HEIGHT,
): string {
  if (width < 9 || height < 8 || rgba.length < width * height * 4) {
    return '0000000000000000';
  }
  let bits = 0n;
  let bitIdx = 0n;
  for (let gy = 0; gy < 8; gy++) {
    const y = Math.min(height - 1, Math.floor((gy * height) / 8 + height / 16));
    let prevLum = -1;
    for (let gx = 0; gx <= 8; gx++) {
      const x = Math.min(width - 1, Math.floor((gx * width) / 9 + width / 18));
      const offset = (y * width + x) * 4;
      const lum = (rgba[offset] * 77 + rgba[offset + 1] * 150 + rgba[offset + 2] * 29) >> 8;
      if (prevLum >= 0) {
        if (lum > prevLum) {
          bits |= 1n << bitIdx;
        }
        bitIdx += 1n;
      }
      prevLum = lum;
    }
  }
  return bits.toString(16).padStart(16, '0');
}

/**
 * 512-dimensional Spatial Perceptual Descriptor & YCbCr Skin-Cluster Estimator
 * matching Android's TFLiteEmbeddingEngine.computePerceptualClassification:
 * divides the 224x224 frame into an 8x8 spatial grid (64 cells x 8 features = 512 dims):
 *   [meanR, meanG, meanB, meanY, meanCb, meanCr, cellSkinRatio, lumStdDev]
 */
export function computePerceptualClassificationFromRgba(
  rgba: Uint8ClampedArray,
  width = INPUT_WIDTH,
  height = INPUT_HEIGHT,
): PerceptualClassificationResult {
  const embedding = new Array<number>(EMBEDDING_DIM).fill(0);
  const gridSize = 8;
  const cellW = Math.max(1, Math.floor(width / gridSize));
  const cellH = Math.max(1, Math.floor(height / gridSize));
  const pixelsPerCell = cellW * cellH;
  const totalPixels = Math.max(1, width * height);

  let totalSkinPixels = 0;
  let centerSkinPixels = 0;
  let highSkinCenterCells = 0;
  let veryHighSkinCenterCells = 0;
  let strapContrastCells = 0;
  const activeCenterRows = new Array<boolean>(gridSize).fill(false);

  for (let gy = 0; gy < gridSize; gy++) {
    for (let gx = 0; gx < gridSize; gx++) {
      let sumR = 0;
      let sumG = 0;
      let sumB = 0;
      let sumY = 0;
      let sumCb = 0;
      let sumCr = 0;
      let cellSkin = 0;
      let lumSqSum = 0;

      const startY = gy * cellH;
      const startX = gx * cellW;

      for (let py = startY; py < startY + cellH; py++) {
        const rowOffset = py * width;
        for (let px = startX; px < startX + cellW; px++) {
          const offset = (rowOffset + px) * 4;
          const r = rgba[offset] ?? 0;
          const g = rgba[offset + 1] ?? 0;
          const b = rgba[offset + 2] ?? 0;

          const y = 0.299 * r + 0.587 * g + 0.114 * b;
          const cb = 128 - 0.168736 * r - 0.331264 * g + 0.5 * b;
          const cr = 128 + 0.5 * r - 0.418688 * g - 0.081312 * b;

          sumR += r / 255;
          sumG += g / 255;
          sumB += b / 255;
          sumY += y / 255;
          sumCb += cb / 255;
          sumCr += cr / 255;
          lumSqSum += (y / 255) * (y / 255);

          const isSkin =
            y > 55 &&
            cb >= 75 &&
            cb <= 130 &&
            cr >= 131 &&
            cr <= 176 &&
            r > 85 &&
            g > 35 &&
            b > 18 &&
            r > g &&
            r > b &&
            r - Math.min(g, b) > 12;

          if (isSkin) {
            cellSkin += 1;
            totalSkinPixels += 1;
            if (gx >= 1 && gx <= 6 && gy >= 1 && gy <= 6) {
              centerSkinPixels += 1;
            }
          }
        }
      }

      const meanY = sumY / pixelsPerCell;
      const variance = Math.max(0, lumSqSum / pixelsPerCell - meanY * meanY);
      const stdDev = Math.sqrt(variance);
      const cellSkinRatio = cellSkin / pixelsPerCell;

      if (gx >= 1 && gx <= 6 && gy >= 1 && gy <= 6) {
        if (cellSkinRatio >= 0.3) {
          highSkinCenterCells += 1;
          activeCenterRows[gy] = true;
          if (stdDev >= 0.06) {
            strapContrastCells += 1;
          }
        }
        if (cellSkinRatio >= 0.5) {
          veryHighSkinCenterCells += 1;
        }
      }

      const baseIdx = (gy * gridSize + gx) * 8;
      embedding[baseIdx + 0] = sumR / pixelsPerCell;
      embedding[baseIdx + 1] = sumG / pixelsPerCell;
      embedding[baseIdx + 2] = sumB / pixelsPerCell;
      embedding[baseIdx + 3] = meanY;
      embedding[baseIdx + 4] = sumCb / pixelsPerCell;
      embedding[baseIdx + 5] = sumCr / pixelsPerCell;
      embedding[baseIdx + 6] = cellSkinRatio;
      embedding[baseIdx + 7] = stdDev;
    }
  }

  normalizeVectorInPlace(embedding);

  const overallSkinRatio = totalSkinPixels / totalPixels;
  const centerTotal = Math.max(1, 6 * 6 * cellW * cellH);
  const centerSkinRatio = centerSkinPixels / centerTotal;
  const skinActiveRows = activeCenterRows.filter(Boolean).length;

  const torsoClusterBoost =
    skinActiveRows >= 3 && highSkinCenterCells >= 4
      ? 0.22 + Math.min(16, highSkinCenterCells) * 0.025 + Math.min(6, strapContrastCells) * 0.015
      : 0;

  const exposureScore = clamp(overallSkinRatio * 0.35 + centerSkinRatio * 0.65, 0, 1);
  const sexy = clamp(exposureScore * 1.35 + torsoClusterBoost, 0, 0.96);
  const porn =
    veryHighSkinCenterCells >= 10 && skinActiveRows >= 4
      ? clamp(0.75 + (veryHighSkinCenterCells - 10) * 0.02, 0.75, 0.92)
      : clamp(Math.max(0, exposureScore - 0.15) * 1.35, 0, 0.88);
  const neutral = clamp(1 - Math.max(sexy, porn), 0.04, 1);

  return {
    probabilities: {
      neutral,
      sexy,
      porn,
      hentai: 0,
      drawings: 0,
    },
    embedding,
    overallSkinRatio,
    centerSkinRatio,
    dHash64: computeFastDHash64FromRgba(rgba, width, height),
  };
}
