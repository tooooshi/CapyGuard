import type { CapyGuardPolicySnapshot } from './core/partnerToken.ts';
import {
  DEFAULT_POLICY,
  evaluateWithPolicy,
  exportPolicyJson,
  extractHostname,
  generateChallenge,
  isUrlWhitelisted,
  parsePolicyJson,
  verifyUnlockToken,
} from './engine.ts';
import type {
  EvaluatePageResponse,
  ExtensionMessage,
  ExtensionState,
  FalsePositiveResponse,
  GenericErrorResponse,
  OffscreenClassifyImagesResponse,
  PartnerTokenResponse,
  PolicyExportResponse,
  PolicyImportResponse,
  PublicExtensionState,
  StateResponse,
  VectorStoreResponse,
} from './types.ts';
import {
  getEmbeddings,
  ingestConfirmedNsfw,
  removeClosestMatchingEmbedding,
  resetVectorStore,
} from './vectorStore.ts';

const STATE_STORAGE_KEY = 'capyguard_state_v1';
const UNLOCK_DURATION_MS = 600_000;
const DNR_DOMAIN_REGEX = /^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,}$/;

export function isValidDnrDomain(term: string): boolean {
  return DNR_DOMAIN_REGEX.test(term.trim().toLowerCase());
}

export function toPublicState(state: ExtensionState): PublicExtensionState {
  return {
    ...state,
    partnerSecret: '',
    hasPartnerSecret: Boolean(state.partnerSecret),
  };
}

const CORE_EXPLICIT_DNR_DOMAINS = [
  'pornhub.com',
  'xvideos.com',
  'xnxx.com',
  'xhamster.com',
  'redtube.com',
  'youporn.com',
  'chaturbate.com',
  'onlyfans.com',
  'brazzers.com',
  'rule34.xxx',
  'nhentai.net',
];

function createDefaultState(): ExtensionState {
  return {
    enabled: true,
    policy: {
      ...DEFAULT_POLICY,
      guards: { ...DEFAULT_POLICY.guards },
      customBlockedTerms: [...DEFAULT_POLICY.customBlockedTerms],
      whitelistedDomains: [...DEFAULT_POLICY.whitelistedDomains],
    },
    partnerLockEnabled: false,
    partnerSecret: '',
    activeChallenge: generateChallenge(),
    unlockedUntilMs: 0,
    blockedCount: 0,
    zenStreakDays: 1,
    lastBlocked: null,
    vectorCount: 3,
  };
}

async function loadState(): Promise<ExtensionState> {
  const stored = await chrome.storage.local.get<{ [STATE_STORAGE_KEY]?: ExtensionState }>(
    STATE_STORAGE_KEY,
  );
  const base = createDefaultState();
  const raw = stored[STATE_STORAGE_KEY];
  if (!raw) {
    return base;
  }
  return {
    ...base,
    ...raw,
    policy: {
      ...base.policy,
      ...raw.policy,
      guards: {
        ...base.policy.guards,
        ...(raw.policy?.guards ?? {}),
      },
    },
  };
}

async function saveState(state: ExtensionState): Promise<void> {
  await chrome.storage.local.set({ [STATE_STORAGE_KEY]: state });
}

function isPartnerUnlocked(state: ExtensionState, nowMs = Date.now()): boolean {
  return !state.partnerLockEnabled || state.unlockedUntilMs > nowMs;
}

export async function syncDeclarativeNetRequestRules(state: ExtensionState): Promise<void> {
  if (typeof chrome.declarativeNetRequest?.updateDynamicRules !== 'function') {
    return;
  }

  try {
    const existing = await chrome.declarativeNetRequest.getDynamicRules();
    const removeRuleIds = existing.map((rule) => rule.id);

    const active = state.enabled && state.unlockedUntilMs <= Date.now();
    if (!active) {
      if (removeRuleIds.length > 0) {
        await chrome.declarativeNetRequest.updateDynamicRules({ removeRuleIds });
      }
      return;
    }

    const domainTerms = state.policy.customBlockedTerms
      .map((term) => term.trim().toLowerCase())
      .filter((term) => isValidDnrDomain(term));

    const allDomains = Array.from(new Set([...CORE_EXPLICIT_DNR_DOMAINS, ...domainTerms])).filter(
      (domain) => !isUrlWhitelisted(`https://${domain}`, state.policy.whitelistedDomains),
    );

    const addRules: chrome.declarativeNetRequest.Rule[] = allDomains
      .slice(0, 100)
      .map((domain, index) => ({
        id: index + 1,
        priority: 1,
        action: {
          type: 'redirect',
          redirect: { extensionPath: '/blocked.html' },
        },
        condition: {
          urlFilter: `||${domain}`,
          resourceTypes: ['main_frame'],
        },
      }));

    await chrome.declarativeNetRequest.updateDynamicRules({
      removeRuleIds,
      addRules,
    });
  } catch {
    // DNR rule sync is best-effort; content script + background evaluation still enforces blocking.
  }
}

export async function handleMessage(
  msg: ExtensionMessage,
  sender: chrome.runtime.MessageSender,
): Promise<
  | EvaluatePageResponse
  | StateResponse
  | PolicyExportResponse
  | PolicyImportResponse
  | PartnerTokenResponse
  | FalsePositiveResponse
  | VectorStoreResponse
  | GenericErrorResponse
> {
  const state = await loadState();
  const embeddings = await getEmbeddings();
  state.vectorCount = embeddings.length;

  switch (msg.type) {
    case 'GET_STATE': {
      return { ok: true, state: toPublicState(state) };
    }

    case 'EVALUATE_PAGE': {
      if (!state.enabled || state.unlockedUntilMs > Date.now()) {
        return {
          ok: true,
          shouldBlock: false,
          trigger: 'NONE',
          reason: state.enabled ? 'Temporarily unlocked by Partner Token' : 'Shield is paused',
          zone: 'SAFE',
          similarityScore: 0,
          evaluatedInMs: 0,
          whitelisted: false,
        };
      }

      let probabilities = msg.payload.perceptualProbabilities;
      let customVector = msg.payload.perceptualVector;

      interface ChromeOffscreenApi {
        hasDocument?: () => Promise<boolean>;
        createDocument?: (params: {
          url: string;
          reasons: string[];
          justification: string;
        }) => Promise<void>;
      }
      const chromeOffscreen =
        typeof chrome !== 'undefined'
          ? (chrome as typeof chrome & { offscreen?: ChromeOffscreenApi }).offscreen
          : undefined;

      if (
        !customVector &&
        msg.payload.imageUrls &&
        msg.payload.imageUrls.length > 0 &&
        typeof chromeOffscreen?.createDocument === 'function'
      ) {
        try {
          const hasDoc =
            typeof chromeOffscreen.hasDocument === 'function'
              ? await chromeOffscreen.hasDocument()
              : false;
          if (!hasDoc) {
            await chromeOffscreen.createDocument({
              url: 'offscreen.html',
              reasons: ['DOM_SCRAPING'],
              justification: 'Decode cross-origin page images on-device for 512-dim perceptual classification.',
            });
          }
          const offscreenResult = (await chrome.runtime.sendMessage({
            type: 'CAPYGUARD_OFFSCREEN_CLASSIFY_IMAGES',
            imageUrls: msg.payload.imageUrls,
          })) as OffscreenClassifyImagesResponse | undefined;
          if (offscreenResult?.ok && offscreenResult.probabilities && offscreenResult.vector) {
            probabilities = offscreenResult.probabilities;
            customVector = offscreenResult.vector;
          }
        } catch {
          // Offscreen document unavailable (e.g., Firefox or test harness); proceed with text/DOM signals
        }
      }

      const isIncognito = Boolean(msg.payload.isIncognito || sender.tab?.incognito);
      const result = evaluateWithPolicy(
        {
          url: msg.payload.url,
          visibleText: msg.payload.visibleText,
          mediaAltText: msg.payload.mediaAltText,
          isIncognito,
          probabilities,
          customVector,
          inWebView: true,
        },
        state.policy,
        embeddings,
      );

      if (result.shouldBlock) {
        state.blockedCount += 1;
        state.lastBlocked = {
          id: `blk_${Date.now()}`,
          timestamp: Date.now(),
          url: msg.payload.url,
          title: msg.payload.title,
          trigger: result.trigger,
          reason: result.reason,
          zone: result.zone,
          similarityScore: result.similarityScore,
          embedding: result.embedding,
          matchedVectorId: result.matchedVector?.id,
        };
        await saveState(state);

        if (sender.tab?.id !== undefined) {
          const blockedUrl = chrome.runtime.getURL('blocked.html');
          chrome.tabs.update(sender.tab.id, { url: blockedUrl }).catch(() => undefined);
        }
      }

      return {
        ok: true,
        shouldBlock: result.shouldBlock,
        trigger: result.trigger,
        reason: result.reason,
        zone: result.zone,
        similarityScore: result.similarityScore,
        evaluatedInMs: result.evaluatedInMs,
        whitelisted: result.whitelisted,
      };
    }

    case 'TOGGLE_SHIELD': {
      if (!msg.enabled && !isPartnerUnlocked(state)) {
        return {
          ok: false,
          error: 'Partner Lock is active. Verify an unlock token to pause the shield.',
        };
      }
      state.enabled = msg.enabled;
      await saveState(state);
      await syncDeclarativeNetRequestRules(state);
      return { ok: true, state: toPublicState(state) };
    }

    case 'UPDATE_POLICY': {
      if (!isPartnerUnlocked(state)) {
        return {
          ok: false,
          error: 'Partner Lock is active. Verify an unlock token to modify policy.',
        };
      }
      const nextPolicy: CapyGuardPolicySnapshot = {
        ...msg.policy,
        customBlockedTerms: Array.from(
          new Set(msg.policy.customBlockedTerms.map((t) => t.trim().toLowerCase()).filter(Boolean)),
        ).sort(),
        whitelistedDomains: Array.from(
          new Set(msg.policy.whitelistedDomains.map((d) => extractHostname(d)).filter(Boolean)),
        ).sort(),
      };
      state.policy = nextPolicy;
      await saveState(state);
      await syncDeclarativeNetRequestRules(state);
      return { ok: true, state: toPublicState(state) };
    }

    case 'IMPORT_POLICY_JSON': {
      if (!isPartnerUnlocked(state)) {
        return {
          ok: false,
          error: 'Partner Lock is active. Verify an unlock token to import policy.',
        };
      }
      const parsed = parsePolicyJson(msg.json);
      if (!parsed) {
        return {
          ok: false,
          error: 'Invalid capyguard-policy-v1 JSON format.',
        };
      }
      state.policy = parsed;
      await saveState(state);
      await syncDeclarativeNetRequestRules(state);
      return { ok: true, policy: parsed };
    }

    case 'EXPORT_POLICY_JSON': {
      const json = exportPolicyJson(state.policy);
      return { ok: true, json };
    }

    case 'SET_PARTNER_LOCK': {
      if (state.partnerLockEnabled && !isPartnerUnlocked(state)) {
        return {
          ok: false,
          error:
            'Partner Lock is active. Verify an unlock token to modify or disable Partner Lock.',
        };
      }
      if (msg.enabled && msg.secret.trim().length < 4) {
        return {
          ok: false,
          error: 'Partner shared secret must be at least 4 characters.',
        };
      }
      state.partnerLockEnabled = msg.enabled;
      state.partnerSecret = msg.enabled ? msg.secret.trim() : '';
      state.activeChallenge = generateChallenge();
      await saveState(state);
      return { ok: true, state: toPublicState(state) };
    }

    case 'GENERATE_CHALLENGE': {
      state.activeChallenge = generateChallenge();
      await saveState(state);
      return { ok: true, state: toPublicState(state) };
    }

    case 'VERIFY_PARTNER_TOKEN': {
      const challenge = msg.challenge ?? state.activeChallenge;
      const verification = verifyUnlockToken(state.partnerSecret, challenge, msg.token);
      if (!verification.valid) {
        return {
          ok: false,
          valid: false,
          reason: verification.reason,
          unlockedUntilMs: state.unlockedUntilMs,
        };
      }
      state.unlockedUntilMs = Date.now() + UNLOCK_DURATION_MS;
      state.activeChallenge = generateChallenge();
      await saveState(state);
      await syncDeclarativeNetRequestRules(state);
      return {
        ok: true,
        valid: true,
        reason: verification.reason,
        unlockedUntilMs: state.unlockedUntilMs,
        state: toPublicState(state),
      };
    }

    case 'REPORT_FALSE_POSITIVE': {
      if (!isPartnerUnlocked(state)) {
        return {
          ok: false,
          error:
            'Partner Lock is active. Verify an unlock token to report false positives or modify whitelist.',
        };
      }

      let removedId: number | null = null;
      let similarity = 0;
      let whitelistedDomain: string | null = null;

      if (state.lastBlocked) {
        const unlearn = await removeClosestMatchingEmbedding(state.lastBlocked.embedding, 0.75);
        removedId = unlearn.removed?.id ?? null;
        similarity = unlearn.similarity;
        state.vectorCount = unlearn.remaining.length;

        if (msg.addDomainToWhitelist && state.lastBlocked.url) {
          const host = extractHostname(state.lastBlocked.url);
          if (host && !state.policy.whitelistedDomains.includes(host)) {
            state.policy.whitelistedDomains = [...state.policy.whitelistedDomains, host].sort();
            whitelistedDomain = host;
          }
        }
        state.lastBlocked = null;
        await saveState(state);
        await syncDeclarativeNetRequestRules(state);
      }

      return {
        ok: true,
        removedId,
        similarity,
        whitelistedDomain,
        state: toPublicState(state),
      };
    }

    case 'REINFORCE_BLOCK': {
      if (state.lastBlocked) {
        await ingestConfirmedNsfw(
          state.lastBlocked.embedding,
          msg.label ?? 'USER_CONFIRMED_NSFW',
          'browser.extension',
          state.lastBlocked.title || state.lastBlocked.url,
        );
        const updated = await getEmbeddings();
        state.vectorCount = updated.length;
        await saveState(state);
      }
      return { ok: true, state: toPublicState(state) };
    }

    case 'GET_VECTOR_STORE': {
      return { ok: true, embeddings };
    }

    case 'RESET_VECTOR_STORE': {
      if (!isPartnerUnlocked(state)) {
        return {
          ok: false,
          error: 'Partner Lock is active. Verify an unlock token to reset vector memory.',
        };
      }
      const reset = await resetVectorStore();
      state.vectorCount = reset.length;
      await saveState(state);
      return { ok: true, state: toPublicState(state) };
    }
  }
}

if (typeof chrome !== 'undefined' && chrome.runtime?.onInstalled) {
  chrome.runtime.onInstalled.addListener(() => {
    loadState()
      .then(async (state) => {
        await getEmbeddings();
        await saveState(state);
        await syncDeclarativeNetRequestRules(state);
      })
      .catch(() => undefined);
  });
}

if (typeof chrome !== 'undefined' && chrome.runtime?.onMessage) {
  chrome.runtime.onMessage.addListener((rawMessage, sender, sendResponse) => {
    const msg = rawMessage as ExtensionMessage;
    handleMessage(msg, sender)
      .then((response) => sendResponse(response))
      .catch((err: unknown) => {
        const message = err instanceof Error ? err.message : 'Unexpected background error';
        sendResponse({ ok: false, error: message } satisfies GenericErrorResponse);
      });
    return true;
  });
}
