import { extractHostname } from './engine.ts';
import type { ExtensionMessage, GenericErrorResponse, StateResponse } from './types.ts';

function getEl<T extends HTMLElement>(id: string): T | null {
  return document.getElementById(id) as T | null;
}

async function sendMessage<TResponse>(message: ExtensionMessage): Promise<TResponse> {
  return chrome.runtime.sendMessage<ExtensionMessage, TResponse>(message);
}

async function renderPopup(): Promise<void> {
  const statusBadge = getEl<HTMLSpanElement>('status-badge');
  const blockedCountEl = getEl<HTMLSpanElement>('blocked-count');
  const streakEl = getEl<HTMLSpanElement>('zen-streak');
  const vectorCountEl = getEl<HTMLSpanElement>('vector-count');
  const currentHostEl = getEl<HTMLSpanElement>('current-host');
  const incognitoBadgeEl = getEl<HTMLSpanElement>('incognito-status');
  const toggleBtn = getEl<HTMLButtonElement>('toggle-shield-btn');
  const feedbackEl = getEl<HTMLParagraphElement>('popup-feedback');

  const res = await sendMessage<StateResponse>({ type: 'GET_STATE' });
  if (!res.ok) return;

  const { state } = res;
  const isUnlocked = state.unlockedUntilMs > Date.now();

  if (statusBadge) {
    if (!state.enabled) {
      statusBadge.textContent = 'Paused';
      statusBadge.className = 'badge badge-warn';
    } else if (isUnlocked) {
      statusBadge.textContent = 'Partner Unlocked';
      statusBadge.className = 'badge badge-info';
    } else {
      statusBadge.textContent = 'Zen Shield Active';
      statusBadge.className = 'badge badge-ok';
    }
  }

  if (blockedCountEl) blockedCountEl.textContent = String(state.blockedCount);
  if (streakEl) streakEl.textContent = `${state.zenStreakDays}d`;
  if (vectorCountEl) vectorCountEl.textContent = String(state.vectorCount);

  if (toggleBtn) {
    toggleBtn.textContent = state.enabled ? 'Pause Shield' : 'Resume Shield';
    const locked = state.partnerLockEnabled && !isUnlocked && state.enabled;
    toggleBtn.disabled = locked;
    if (locked && feedbackEl) {
      feedbackEl.textContent = 'Partner Lock active — unlock in Settings.';
    }
  }

  try {
    const tabs = await chrome.tabs.query({ active: true, currentWindow: true });
    const activeTab = tabs[0];
    if (currentHostEl) {
      currentHostEl.textContent = activeTab?.url ? extractHostname(activeTab.url) || 'New Tab' : 'New Tab';
    }
    if (incognitoBadgeEl) {
      const allowed =
        typeof chrome.extension?.isAllowedIncognitoAccess === 'function'
          ? await chrome.extension.isAllowedIncognitoAccess()
          : false;
      incognitoBadgeEl.textContent = allowed ? 'Incognito Allowed' : 'Enable in chrome://extensions';
    }
  } catch {
    if (currentHostEl) currentHostEl.textContent = 'Browser Tab';
  }
}

document.addEventListener('DOMContentLoaded', () => {
  void renderPopup();

  const toggleBtn = getEl<HTMLButtonElement>('toggle-shield-btn');
  const optionsBtn = getEl<HTMLButtonElement>('open-options-btn');
  const feedbackEl = getEl<HTMLParagraphElement>('popup-feedback');

  toggleBtn?.addEventListener('click', async () => {
    const current = await sendMessage<StateResponse>({ type: 'GET_STATE' });
    const nextEnabled = !current.state.enabled;
    const res = await sendMessage<StateResponse | GenericErrorResponse>({
      type: 'TOGGLE_SHIELD',
      enabled: nextEnabled,
    });
    if (!res.ok) {
      if (feedbackEl) feedbackEl.textContent = res.error;
      return;
    }
    if (feedbackEl) feedbackEl.textContent = '';
    await renderPopup();
  });

  optionsBtn?.addEventListener('click', () => {
    void chrome.runtime.openOptionsPage();
  });
});
