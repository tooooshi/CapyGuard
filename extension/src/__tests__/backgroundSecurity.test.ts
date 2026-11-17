import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { generateUnlockToken } from '../../../src/services/partnerToken.ts';
import { handleMessage, isValidDnrDomain, syncDeclarativeNetRequestRules } from '../background.ts';
import { DEFAULT_POLICY } from '../engine.ts';

interface MockDnrRule {
  id: number;
  priority: number;
  action: { type: string; redirect?: { extensionPath: string } };
  condition: { urlFilter: string; resourceTypes: string[] };
}

function installMockChrome() {
  const storageMap = new Map<string, unknown>();
  let dnrRules: MockDnrRule[] = [];

  const mockChrome = {
    storage: {
      local: {
        async get(key: string) {
          return { [key]: storageMap.get(key) };
        },
        async set(items: Record<string, unknown>) {
          for (const [k, v] of Object.entries(items)) {
            storageMap.set(k, v);
          }
        },
      },
    },
    declarativeNetRequest: {
      async getDynamicRules() {
        return dnrRules;
      },
      async updateDynamicRules(opts: { removeRuleIds?: number[]; addRules?: MockDnrRule[] }) {
        const removeSet = new Set(opts.removeRuleIds ?? []);
        dnrRules = dnrRules.filter((r) => !removeSet.has(r.id));
        if (opts.addRules) {
          dnrRules = [...dnrRules, ...opts.addRules];
        }
      },
    },
    runtime: {
      getURL(path: string) {
        return `chrome-extension://mock-id/${path}`;
      },
    },
    tabs: {
      async update() {
        return undefined;
      },
    },
  };

  Object.defineProperty(globalThis, 'chrome', {
    value: mockChrome,
    configurable: true,
    writable: true,
  });

  return {
    getDnrRules: () => dnrRules,
    getRawStorage: (key: string) => storageMap.get(key),
  };
}

const dummySender = {} as chrome.runtime.MessageSender;

describe('Extension Background Security & DNR Validation', () => {
  let mockApi: ReturnType<typeof installMockChrome>;

  beforeEach(() => {
    mockApi = installMockChrome();
  });

  afterEach(() => {
    Reflect.deleteProperty(globalThis, 'chrome');
  });

  it('redacts partnerSecret in GET_STATE and SET_PARTNER_LOCK responses while keeping hasPartnerSecret', async () => {
    const initial = await handleMessage({ type: 'GET_STATE' }, dummySender);
    expect(initial.ok).toBe(true);
    if (!initial.ok || !('state' in initial) || !initial.state) {
      throw new Error('Expected state in GET_STATE');
    }
    expect(initial.state.partnerSecret).toBe('');
    expect(initial.state.hasPartnerSecret).toBe(false);

    const armed = await handleMessage(
      { type: 'SET_PARTNER_LOCK', enabled: true, secret: 'partner-secret-2026' },
      dummySender,
    );
    expect(armed.ok).toBe(true);
    if (!armed.ok || !('state' in armed) || !armed.state) {
      throw new Error('Expected state in SET_PARTNER_LOCK');
    }
    expect(armed.state.partnerLockEnabled).toBe(true);
    expect(armed.state.partnerSecret).toBe('');
    expect(armed.state.hasPartnerSecret).toBe(true);

    const fetched = await handleMessage({ type: 'GET_STATE' }, dummySender);
    expect(fetched.ok).toBe(true);
    if (!fetched.ok || !('state' in fetched) || !fetched.state) {
      throw new Error('Expected state in GET_STATE');
    }
    expect(fetched.state.partnerSecret).toBe('');
    expect(fetched.state.hasPartnerSecret).toBe(true);
  });

  it('rejects SET_PARTNER_LOCK secret overwrite and disable while locked, but allows after valid unlock', async () => {
    const armed = await handleMessage(
      { type: 'SET_PARTNER_LOCK', enabled: true, secret: 'original-secret-123' },
      dummySender,
    );
    expect(armed.ok).toBe(true);
    if (!armed.ok || !('state' in armed) || !armed.state) {
      throw new Error('Expected state in SET_PARTNER_LOCK');
    }

    // Attempt to overwrite partnerSecret while locked
    const overwriteAttempt = await handleMessage(
      { type: 'SET_PARTNER_LOCK', enabled: true, secret: 'evil1234' },
      dummySender,
    );
    expect(overwriteAttempt.ok).toBe(false);

    // Attempt to disable Partner Lock while locked
    const disableAttempt = await handleMessage(
      { type: 'SET_PARTNER_LOCK', enabled: false, secret: '' },
      dummySender,
    );
    expect(disableAttempt.ok).toBe(false);

    // Verify attacker secret cannot unlock
    const evilToken = generateUnlockToken('evil1234', armed.state.activeChallenge);
    expect(evilToken).not.toBeNull();
    const evilVerify = await handleMessage(
      { type: 'VERIFY_PARTNER_TOKEN', token: evilToken ?? '' },
      dummySender,
    );
    expect(evilVerify.ok).toBe(false);

    // Verify original secret unlocks
    const validToken = generateUnlockToken('original-secret-123', armed.state.activeChallenge);
    expect(validToken).not.toBeNull();
    const validVerify = await handleMessage(
      { type: 'VERIFY_PARTNER_TOKEN', token: validToken ?? '' },
      dummySender,
    );
    expect(validVerify.ok).toBe(true);

    // Now rotating secret and disabling are permitted
    const rotated = await handleMessage(
      { type: 'SET_PARTNER_LOCK', enabled: true, secret: 'new-rotated-secret' },
      dummySender,
    );
    expect(rotated.ok).toBe(true);

    const disabled = await handleMessage(
      { type: 'SET_PARTNER_LOCK', enabled: false, secret: '' },
      dummySender,
    );
    expect(disabled.ok).toBe(true);
  });

  it('gates REPORT_FALSE_POSITIVE and RESET_VECTOR_STORE behind Partner Unlock when locked', async () => {
    const armed = await handleMessage(
      { type: 'SET_PARTNER_LOCK', enabled: true, secret: 'partner-secret-2026' },
      dummySender,
    );
    expect(armed.ok).toBe(true);
    if (!armed.ok || !('state' in armed) || !armed.state) {
      throw new Error('Expected state in SET_PARTNER_LOCK');
    }

    await syncDeclarativeNetRequestRules({
      ...armed.state,
      partnerSecret: 'partner-secret-2026',
    });

    // Trigger block on pornhub.com to populate lastBlocked
    const evalRes = await handleMessage(
      {
        type: 'EVALUATE_PAGE',
        payload: {
          url: 'https://pornhub.com/video',
          title: 'Test',
          visibleText: 'explicit content',
          mediaAltText: '',
        },
      },
      dummySender,
    );
    expect(evalRes.ok).toBe(true);
    if (evalRes.ok && 'shouldBlock' in evalRes) {
      expect(evalRes.shouldBlock).toBe(true);
    }

    // Attempt whitelist bypass via REPORT_FALSE_POSITIVE while locked
    const fpWhitelistAttempt = await handleMessage(
      { type: 'REPORT_FALSE_POSITIVE', addDomainToWhitelist: true },
      dummySender,
    );
    expect(fpWhitelistAttempt.ok).toBe(false);

    // Attempt unlearn via REPORT_FALSE_POSITIVE while locked
    const fpUnlearnAttempt = await handleMessage(
      { type: 'REPORT_FALSE_POSITIVE', addDomainToWhitelist: false },
      dummySender,
    );
    expect(fpUnlearnAttempt.ok).toBe(false);

    // Attempt RESET_VECTOR_STORE while locked
    const resetAttempt = await handleMessage({ type: 'RESET_VECTOR_STORE' }, dummySender);
    expect(resetAttempt.ok).toBe(false);

    // Confirm pornhub.com was NOT whitelisted and remains in DNR rules
    const stateAfter = await handleMessage({ type: 'GET_STATE' }, dummySender);
    expect(stateAfter.ok).toBe(true);
    if (!stateAfter.ok || !('state' in stateAfter) || !stateAfter.state) {
      throw new Error('Expected state in GET_STATE');
    }
    expect(stateAfter.state.policy.whitelistedDomains).not.toContain('pornhub.com');
    expect(mockApi.getDnrRules().some((r) => r.condition.urlFilter === '||pornhub.com')).toBe(true);

    // Unlock and verify RESET_VECTOR_STORE succeeds
    const token = generateUnlockToken('partner-secret-2026', armed.state.activeChallenge);
    const unlocked = await handleMessage(
      { type: 'VERIFY_PARTNER_TOKEN', token: token ?? '' },
      dummySender,
    );
    expect(unlocked.ok).toBe(true);

    const resetOk = await handleMessage({ type: 'RESET_VECTOR_STORE' }, dummySender);
    expect(resetOk.ok).toBe(true);
  });

  it('rejects malformed DNR domain filters and only emits valid hostnames', async () => {
    expect(isValidDnrDomain('valid-term.org')).toBe(true);
    expect(isValidDnrDomain('sub.domain.co.uk')).toBe(true);
    expect(isValidDnrDomain('..com')).toBe(false);
    expect(isValidDnrDomain('-bad.com')).toBe(false);
    expect(isValidDnrDomain('bad-.com')).toBe(false);
    expect(isValidDnrDomain('a..b.com')).toBe(false);
    expect(isValidDnrDomain('.example.com')).toBe(false);
    expect(isValidDnrDomain('example.com.')).toBe(false);
    expect(isValidDnrDomain('not-a-domain')).toBe(false);

    await syncDeclarativeNetRequestRules({
      enabled: true,
      policy: {
        ...DEFAULT_POLICY,
        customBlockedTerms: ['..com', '-bad.com', 'a..b.com', 'valid-term.org'],
        whitelistedDomains: [],
      },
      partnerLockEnabled: false,
      partnerSecret: '',
      activeChallenge: 'CG1-00000000-0000000',
      unlockedUntilMs: 0,
      blockedCount: 0,
      zenStreakDays: 1,
      lastBlocked: null,
      vectorCount: 3,
    });

    const filters = mockApi.getDnrRules().map((r) => r.condition.urlFilter);
    expect(filters).toContain('||valid-term.org');
    expect(filters).not.toContain('||..com');
    expect(filters).not.toContain('||-bad.com');
    expect(filters).not.toContain('||a..b.com');
  });
});
