import type { ClassificationProbabilities } from '../../src/types/sentinel.ts';
import { DEFAULT_PROBABILITIES, generateSeededEmbedding } from './engine.ts';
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
} {
  const images = document.querySelectorAll('img');
  if (images.length === 0) return {};

  for (let i = 0; i < Math.min(images.length, 5); i++) {
    const img = images[i];
    if (!img.complete || img.naturalWidth < 48 || img.naturalHeight < 48) {
      continue;
    }
    try {
      const canvas = document.createElement('canvas');
      canvas.width = 16;
      canvas.height = 16;
      const ctx = canvas.getContext('2d');
      if (!ctx) continue;

      ctx.drawImage(img, 0, 0, 16, 16);
      const pixels = ctx.getImageData(0, 0, 16, 16).data;

      let skinPixels = 0;
      const total = 16 * 16;
      let dhashBits = '';

      for (let p = 0; p < total; p++) {
        const r = pixels[p * 4];
        const g = pixels[p * 4 + 1];
        const b = pixels[p * 4 + 2];

        // YCbCr skin-tone heuristic matching TFLiteEmbeddingEngine pre-filter
        const cb = 128 - 0.168736 * r - 0.331264 * g + 0.5 * b;
        const cr = 128 + 0.5 * r - 0.418688 * g - 0.081312 * b;
        if (cb >= 77 && cb <= 127 && cr >= 133 && cr <= 173) {
          skinPixels += 1;
        }

        if (p % 4 === 0 && p + 1 < total) {
          const lumaA = 0.299 * r + 0.587 * g + 0.114 * b;
          const lumaB =
            0.299 * pixels[(p + 1) * 4] +
            0.587 * pixels[(p + 1) * 4 + 1] +
            0.114 * pixels[(p + 1) * 4 + 2];
          dhashBits += lumaA > lumaB ? '1' : '0';
        }
      }

      const skinRatio = skinPixels / total;
      const probs: ClassificationProbabilities =
        skinRatio > 0.65
          ? { neutral: 0.22, sexy: 0.71, porn: 0.05, hentai: 0.01, drawings: 0.01 }
          : DEFAULT_PROBABILITIES;

      return {
        probabilities: probs,
        vector: generateSeededEmbedding(`dhash_${dhashBits}_${img.naturalWidth}x${img.naturalHeight}`, 0),
      };
    } catch {
      // Cross-origin image taints canvas; skip gracefully
    }
  }

  return {};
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
