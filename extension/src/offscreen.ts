import {
  computePerceptualClassificationFromRgba,
  INPUT_HEIGHT,
  INPUT_WIDTH,
} from './core/perceptualEmbedding.ts';
import type { ClassificationProbabilities } from './core/sentinel.ts';
import type {
  OffscreenClassifyImagesMessage,
  OffscreenClassifyImagesResponse,
} from './types.ts';

async function decodeImageRgba(imageUrl: string): Promise<Uint8ClampedArray | null> {
  try {
    const response = await fetch(imageUrl, { credentials: 'omit' });
    if (!response.ok) return null;
    const blob = await response.blob();
    if (!blob.type.startsWith('image/')) return null;

    const bitmap = await createImageBitmap(blob);
    try {
      const canvas = document.createElement('canvas');
      canvas.width = INPUT_WIDTH;
      canvas.height = INPUT_HEIGHT;
      const ctx = canvas.getContext('2d');
      if (!ctx) return null;

      ctx.drawImage(bitmap, 0, 0, INPUT_WIDTH, INPUT_HEIGHT);
      return ctx.getImageData(0, 0, INPUT_WIDTH, INPUT_HEIGHT).data;
    } finally {
      bitmap.close();
    }
  } catch {
    return null;
  }
}

export async function classifyImageUrls(
  imageUrls: string[],
): Promise<OffscreenClassifyImagesResponse> {
  let bestProbs: ClassificationProbabilities | undefined;
  let bestVector: number[] | undefined;
  let bestUrl: string | undefined;

  for (const url of imageUrls.slice(0, 3)) {
    const rgba = await decodeImageRgba(url);
    if (!rgba) continue;

    const result = computePerceptualClassificationFromRgba(rgba, INPUT_WIDTH, INPUT_HEIGHT);
    if (
      !bestProbs ||
      result.probabilities.porn > bestProbs.porn ||
      result.probabilities.sexy > bestProbs.sexy
    ) {
      bestProbs = result.probabilities;
      bestVector = result.embedding;
      bestUrl = url;
    }
  }

  return {
    ok: Boolean(bestProbs),
    probabilities: bestProbs,
    vector: bestVector,
    sourceImageUrl: bestUrl,
  };
}

function isOffscreenClassifyMessage(value: unknown): value is OffscreenClassifyImagesMessage {
  return (
    typeof value === 'object' &&
    value !== null &&
    'type' in value &&
    (value as { type?: unknown }).type === 'CAPYGUARD_OFFSCREEN_CLASSIFY_IMAGES'
  );
}

if (typeof chrome !== 'undefined' && chrome.runtime?.onMessage) {
  chrome.runtime.onMessage.addListener((message: unknown, _sender, sendResponse) => {
    if (!isOffscreenClassifyMessage(message)) {
      return false;
    }
    void classifyImageUrls(Array.isArray(message.imageUrls) ? message.imageUrls : []).then(
      sendResponse,
    );
    return true;
  });
}
