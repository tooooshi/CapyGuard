import {
  computePerceptualClassificationFromRgba,
  INPUT_HEIGHT,
  INPUT_WIDTH,
} from './core/perceptualEmbedding.ts';
import type { ClassificationProbabilities } from './core/sentinel.ts';
import type { EvaluatePageResponse, PageEvaluationPayload } from './types.ts';

const MAX_TEXT_LENGTH = 8000;
const DEBOUNCE_MS = 400;
const OVERLAY_ID = 'capyguard-zen-block-overlay';

let debounceTimer: number | undefined;
let lastEvaluatedSignature = '';

function extractMediaAltText(): string {
  const parts: string[] = [];
  const images = document.querySelectorAll('img[alt]');
  for (let i = 0; i < Math.min(images.length, 40); i++) {
    const alt = images[i].getAttribute('alt')?.trim();
    if (alt) parts.push(alt);
  }
  const ariaEls = document.querySelectorAll('[aria-label]');
  for (let i = 0; i < Math.min(ariaEls.length, 40); i++) {
    const label = ariaEls[i].getAttribute('aria-label')?.trim();
    if (label) parts.push(label);
  }
  return parts.join(' ').slice(0, 3000);
}

function samplePerceptualSignals(): {
  probabilities?: ClassificationProbabilities;
  vector?: number[];
  imageUrls: string[];
} {
  const images = document.querySelectorAll('img');
  if (images.length === 0) return { imageUrls: [] };

  const imageUrls: string[] = [];
  let bestProbs: ClassificationProbabilities | undefined;
  let bestVector: number[] | undefined;

  for (let i = 0; i < Math.min(images.length, 8); i++) {
    const img = images[i];
    if (!img.complete || img.naturalWidth < 48 || img.naturalHeight < 48) {
      continue;
    }

    const src = img.currentSrc || img.src || '';
    if (imageUrls.length < 3 && (src.startsWith('https://') || src.startsWith('http://'))) {
      imageUrls.push(src);
    }

    try {
      const canvas = document.createElement('canvas');
      canvas.width = INPUT_WIDTH;
      canvas.height = INPUT_HEIGHT;
      const ctx = canvas.getContext('2d');
      if (!ctx) continue;

      ctx.drawImage(img, 0, 0, INPUT_WIDTH, INPUT_HEIGHT);
      const pixels = ctx.getImageData(0, 0, INPUT_WIDTH, INPUT_HEIGHT).data;
      const result = computePerceptualClassificationFromRgba(pixels, INPUT_WIDTH, INPUT_HEIGHT);

      if (
        !bestProbs ||
        result.probabilities.porn > bestProbs.porn ||
        result.probabilities.sexy > bestProbs.sexy
      ) {
        bestProbs = result.probabilities;
        bestVector = result.embedding;
      }
    } catch {
      // Cross-origin image taints canvas; offscreen document will fetch & classify via imageUrls
    }
  }

  return {
    probabilities: bestProbs,
    vector: bestVector,
    imageUrls,
  };
}

function showImmediateBlockOverlay(reason: string): void {
  if (document.getElementById(OVERLAY_ID)) return;
  const overlay = document.createElement('div');
  overlay.id = OVERLAY_ID;
  overlay.setAttribute(
    'style',
    [
      'position:fixed',
      'inset:0',
      'z-index:2147483647',
      'background:#0f172a',
      'color:#f8fafc',
      'display:flex',
      'flex-direction:column',
      'align-items:center',
      'justify-content:center',
      'font-family:system-ui,-apple-system,sans-serif',
      'padding:24px',
      'text-align:center',
    ].join(';'),
  );

  const title = document.createElement('h1');
  title.textContent = 'Capybara Zen Guardian';
  title.setAttribute('style', 'font-size:24px;margin:0 0 12px;color:#34d399;');

  const desc = document.createElement('p');
  desc.textContent = reason;
  desc.setAttribute('style', 'font-size:15px;max-width:480px;color:#cbd5e1;margin:0;');

  overlay.append(title, desc);
  document.documentElement.appendChild(overlay);
}

async function evaluateCurrentPage(): Promise<void> {
  if (
    window.location.protocol === 'chrome-extension:' ||
    window.location.protocol === 'moz-extension:'
  ) {
    return;
  }

  const visibleText = (document.body?.textContent ?? '').slice(0, MAX_TEXT_LENGTH);
  const mediaAltText = extractMediaAltText();
  const signature = `${window.location.href}|${visibleText.length}|${mediaAltText.slice(0, 120)}`;

  if (signature === lastEvaluatedSignature) {
    return;
  }
  lastEvaluatedSignature = signature;

  const perceptual = samplePerceptualSignals();
  const payload: PageEvaluationPayload = {
    url: window.location.href,
    title: document.title,
    visibleText,
    mediaAltText,
    isIncognito: chrome.extension?.inIncognitoContext ?? false,
    perceptualProbabilities: perceptual.probabilities,
    perceptualVector: perceptual.vector,
    imageUrls: perceptual.imageUrls,
  };

  try {
    const response = (await chrome.runtime.sendMessage({
      type: 'EVALUATE_PAGE',
      payload,
    })) as EvaluatePageResponse | undefined;

    if (response?.ok && response.shouldBlock) {
      showImmediateBlockOverlay(response.reason);
    }
  } catch {
    // Extension context invalidated during reload/navigation
  }
}

function scheduleEvaluation(): void {
  if (debounceTimer !== undefined) {
    window.clearTimeout(debounceTimer);
  }
  debounceTimer = window.setTimeout(() => {
    void evaluateCurrentPage();
  }, DEBOUNCE_MS);
}

void evaluateCurrentPage();

if (document.body) {
  const observer = new MutationObserver(() => {
    scheduleEvaluation();
  });
  observer.observe(document.body, {
    childList: true,
    subtree: true,
  });
}
