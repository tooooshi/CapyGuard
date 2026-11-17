import type { CapyGuardPolicySnapshot } from '../../src/services/partnerToken.ts';
import type {
  ExtensionMessage,
  GenericErrorResponse,
  PartnerTokenResponse,
  PolicyExportResponse,
  PolicyImportResponse,
  PublicExtensionState,
  StateResponse,
  VectorStoreResponse,
} from './types.ts';

function getEl<T extends HTMLElement>(id: string): T | null {
  return document.getElementById(id) as T | null;
}

async function sendMessage<TResponse>(message: ExtensionMessage): Promise<TResponse> {
  return chrome.runtime.sendMessage<ExtensionMessage, TResponse>(message);
}

function setStatus(id: string, text: string, isError = false): void {
  const el = getEl<HTMLElement>(id);
  if (!el) return;
  el.textContent = text;
  el.className = isError ? 'status-msg status-err' : 'status-msg status-ok';
}

function populateForm(state: PublicExtensionState): void {
  const blockedTermsEl = getEl<HTMLTextAreaElement>('custom-blocked-terms');
  const whitelistEl = getEl<HTMLTextAreaElement>('whitelisted-domains');
  const incognitoEl = getEl<HTMLInputElement>('guard-incognito');
  const socialEl = getEl<HTMLInputElement>('guard-social');
  const nightOwlEl = getEl<HTMLInputElement>('guard-night-owl');
  const nightStartEl = getEl<HTMLInputElement>('night-start-hour');
  const nightEndEl = getEl<HTMLInputElement>('night-end-hour');
  const partnerEnabledEl = getEl<HTMLInputElement>('partner-lock-enabled');
  const partnerSecretEl = getEl<HTMLInputElement>('partner-secret');
  const challengeEl = getEl<HTMLElement>('partner-challenge');
  const vectorCountEl = getEl<HTMLElement>('vector-memory-count');
  const unlockStatusEl = getEl<HTMLElement>('partner-unlock-status');

  if (blockedTermsEl) blockedTermsEl.value = state.policy.customBlockedTerms.join('\n');
  if (whitelistEl) whitelistEl.value = state.policy.whitelistedDomains.join('\n');
  if (incognitoEl) incognitoEl.checked = state.policy.guards.incognitoGuard;
  if (socialEl) socialEl.checked = state.policy.guards.socialFeedShield;
  if (nightOwlEl) nightOwlEl.checked = state.policy.guards.nightOwlMode;
  if (nightStartEl) nightStartEl.value = String(state.policy.guards.nightStartHour);
  if (nightEndEl) nightEndEl.value = String(state.policy.guards.nightEndHour);
  if (partnerEnabledEl) partnerEnabledEl.checked = state.partnerLockEnabled;
  if (partnerSecretEl) {
    partnerSecretEl.value = '';
    partnerSecretEl.placeholder = state.hasPartnerSecret
      ? 'Partner secret configured (enter unlock token to change)'
      : 'Min 4 characters (shared with partner)';
  }
  if (challengeEl) challengeEl.textContent = state.activeChallenge;
  if (vectorCountEl) vectorCountEl.textContent = String(state.vectorCount);

  if (unlockStatusEl) {
    if (!state.partnerLockEnabled) {
      unlockStatusEl.textContent = 'Partner Lock Disabled';
    } else if (state.unlockedUntilMs > Date.now()) {
      const mins = Math.max(1, Math.ceil((state.unlockedUntilMs - Date.now()) / 60_000));
      unlockStatusEl.textContent = `Unlocked (~${mins}m remaining)`;
    } else {
      unlockStatusEl.textContent = 'Locked (requires Partner Token)';
    }
  }
}

async function refreshAll(): Promise<void> {
  const res = await sendMessage<StateResponse>({ type: 'GET_STATE' });
  if (res.ok) {
    populateForm(res.state);
  }

  const vecRes = await sendMessage<VectorStoreResponse>({ type: 'GET_VECTOR_STORE' });
  const listEl = getEl<HTMLUListElement>('vector-list');
  if (vecRes.ok && listEl) {
    listEl.replaceChildren();
    for (const item of vecRes.embeddings) {
      const li = document.createElement('li');
      li.textContent = `#${item.id} [${item.label}] — ${item.samplePreview}`;
      listEl.appendChild(li);
    }
  }
}

function readPolicyFromForm(): CapyGuardPolicySnapshot {
  const blockedRaw = getEl<HTMLTextAreaElement>('custom-blocked-terms')?.value ?? '';
  const whitelistRaw = getEl<HTMLTextAreaElement>('whitelisted-domains')?.value ?? '';
  const incognitoGuard = getEl<HTMLInputElement>('guard-incognito')?.checked ?? true;
  const socialFeedShield = getEl<HTMLInputElement>('guard-social')?.checked ?? true;
  const nightOwlMode = getEl<HTMLInputElement>('guard-night-owl')?.checked ?? true;
  const nightStartHour = Number.parseInt(
    getEl<HTMLInputElement>('night-start-hour')?.value ?? '23',
    10,
  );
  const nightEndHour = Number.parseInt(
    getEl<HTMLInputElement>('night-end-hour')?.value ?? '6',
    10,
  );

  return {
    schema: 'capyguard-policy-v1',
    exportedAtMs: Date.now(),
    customBlockedTerms: blockedRaw
      .split(/[\n,]/)
      .map((s) => s.trim())
      .filter(Boolean),
    whitelistedDomains: whitelistRaw
      .split(/[\n,]/)
      .map((s) => s.trim())
      .filter(Boolean),
    guards: {
      incognitoGuard,
      settingsSelfDefense: true,
      nightOwlMode,
      socialFeedShield,
      nightStartHour: Number.isInteger(nightStartHour)
        ? Math.max(0, Math.min(23, nightStartHour))
        : 23,
      nightEndHour: Number.isInteger(nightEndHour)
        ? Math.max(0, Math.min(23, nightEndHour))
        : 6,
    },
  };
}

document.addEventListener('DOMContentLoaded', () => {
  void refreshAll();

  getEl<HTMLButtonElement>('save-policy-btn')?.addEventListener('click', async () => {
    const policy = readPolicyFromForm();
    const res = await sendMessage<StateResponse | GenericErrorResponse>({
      type: 'UPDATE_POLICY',
      policy,
    });
    if (!res.ok) {
      setStatus('policy-status', res.error, true);
      return;
    }
    setStatus('policy-status', 'Policy saved and synced.');
    await refreshAll();
  });

  getEl<HTMLButtonElement>('export-policy-btn')?.addEventListener('click', async () => {
    const res = await sendMessage<PolicyExportResponse>({ type: 'EXPORT_POLICY_JSON' });
    const jsonEl = getEl<HTMLTextAreaElement>('policy-json-box');
    if (res.ok && jsonEl) {
      jsonEl.value = res.json;
      setStatus('json-status', 'Exported capyguard-policy-v1 JSON.');
    }
  });

  getEl<HTMLButtonElement>('import-policy-btn')?.addEventListener('click', async () => {
    const json = getEl<HTMLTextAreaElement>('policy-json-box')?.value ?? '';
    const res = await sendMessage<PolicyImportResponse>({
      type: 'IMPORT_POLICY_JSON',
      json,
    });
    if (!res.ok) {
      setStatus('json-status', res.error ?? 'Failed to import policy JSON.', true);
      return;
    }
    setStatus('json-status', 'Imported capyguard-policy-v1 policy successfully.');
    await refreshAll();
  });

  getEl<HTMLButtonElement>('save-partner-btn')?.addEventListener('click', async () => {
    const enabled = getEl<HTMLInputElement>('partner-lock-enabled')?.checked ?? false;
    const secret = getEl<HTMLInputElement>('partner-secret')?.value ?? '';
    const res = await sendMessage<StateResponse | GenericErrorResponse>({
      type: 'SET_PARTNER_LOCK',
      enabled,
      secret,
    });
    if (!res.ok) {
      setStatus('partner-status', res.error, true);
      return;
    }
    setStatus('partner-status', enabled ? 'Partner Lock armed.' : 'Partner Lock disabled.');
    await refreshAll();
  });

  getEl<HTMLButtonElement>('refresh-challenge-btn')?.addEventListener('click', async () => {
    const res = await sendMessage<StateResponse>({ type: 'GENERATE_CHALLENGE' });
    if (res.ok) {
      populateForm(res.state);
    }
  });

  getEl<HTMLButtonElement>('verify-token-btn')?.addEventListener('click', async () => {
    const token = getEl<HTMLInputElement>('partner-token-input')?.value ?? '';
    const res = await sendMessage<PartnerTokenResponse>({
      type: 'VERIFY_PARTNER_TOKEN',
      token,
    });
    if (!res.ok || !res.valid) {
      setStatus('partner-status', `Token rejected: ${res.reason}`, true);
      return;
    }
    setStatus('partner-status', 'Partner Unlock granted for 10 minutes.');
    await refreshAll();
  });

  getEl<HTMLButtonElement>('reset-vectors-btn')?.addEventListener('click', async () => {
    const res = await sendMessage<StateResponse | GenericErrorResponse>({
      type: 'RESET_VECTOR_STORE',
    });
    if (!res.ok) {
      setStatus('vector-status', res.error, true);
      return;
    }
    setStatus('vector-status', 'Vector memory reset to baseline.');
    await refreshAll();
  });
});
