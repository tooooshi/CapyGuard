import type {
  ExtensionMessage,
  FalsePositiveResponse,
  PartnerTokenResponse,
  StateResponse,
} from './types.ts';

function getEl<T extends HTMLElement>(id: string): T | null {
  return document.getElementById(id) as T | null;
}

async function sendMessage<TResponse>(message: ExtensionMessage): Promise<TResponse> {
  return chrome.runtime.sendMessage<ExtensionMessage, TResponse>(message);
}

function setStatus(text: string, isError = false): void {
  const el = getEl<HTMLElement>('blocked-feedback-status');
  if (!el) return;
  el.textContent = text;
  el.className = isError ? 'status-msg status-err' : 'status-msg status-ok';
}

async function renderBlockedPage(): Promise<void> {
  const res = await sendMessage<StateResponse>({ type: 'GET_STATE' });
  if (!res.ok) return;

  const { state } = res;
  const triggerEl = getEl<HTMLElement>('blocked-trigger');
  const reasonEl = getEl<HTMLElement>('blocked-reason');
  const urlEl = getEl<HTMLElement>('blocked-url');
  const challengeEl = getEl<HTMLElement>('blocked-challenge');
  const partnerPanel = getEl<HTMLElement>('partner-unlock-panel');

  if (state.lastBlocked) {
    if (triggerEl) triggerEl.textContent = state.lastBlocked.trigger;
    if (reasonEl) reasonEl.textContent = state.lastBlocked.reason;
    if (urlEl) urlEl.textContent = state.lastBlocked.url;
  } else {
    if (triggerEl) triggerEl.textContent = 'FAST_PATH_TEXT';
    if (reasonEl) reasonEl.textContent = 'Blocked by CapyGuard on-device protection.';
    if (urlEl) urlEl.textContent = 'Protected navigation';
  }

  if (challengeEl) {
    challengeEl.textContent = state.activeChallenge;
  }

  if (partnerPanel) {
    partnerPanel.hidden = !state.partnerLockEnabled;
  }
}

document.addEventListener('DOMContentLoaded', () => {
  void renderBlockedPage();

  getEl<HTMLButtonElement>('safe-return-btn')?.addEventListener('click', () => {
    window.location.href = 'https://www.google.com';
  });

  getEl<HTMLButtonElement>('report-fp-btn')?.addEventListener('click', async () => {
    const whitelistChecked = getEl<HTMLInputElement>('whitelist-on-fp')?.checked ?? true;
    const res = await sendMessage<FalsePositiveResponse>({
      type: 'REPORT_FALSE_POSITIVE',
      addDomainToWhitelist: whitelistChecked,
    });
    if (!res.ok) {
      setStatus('Could not record false positive feedback.', true);
      return;
    }
    const parts: string[] = [];
    if (res.removedId !== null) {
      parts.push(`Unlearned vector #${res.removedId} (${(res.similarity * 100).toFixed(1)}% match)`);
    } else {
      parts.push('Feedback recorded');
    }
    if (res.whitelistedDomain) {
      parts.push(`Whitelisted ${res.whitelistedDomain}`);
    }
    setStatus(parts.join(' · '));
  });

  getEl<HTMLButtonElement>('blocked-unlock-btn')?.addEventListener('click', async () => {
    const token = getEl<HTMLInputElement>('blocked-token-input')?.value ?? '';
    const res = await sendMessage<PartnerTokenResponse>({
      type: 'VERIFY_PARTNER_TOKEN',
      token,
    });
    if (!res.ok || !res.valid) {
      setStatus(`Unlock rejected: ${res.reason}`, true);
      return;
    }
    setStatus('Partner Unlock active for 10 minutes. You may navigate back safely.');
  });
});
