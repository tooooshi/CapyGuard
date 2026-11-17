import { describe, expect, it } from 'vitest';
import decisionParity from '../../../fixtures/decision-parity.json';
import partnerTokenParity from '../../../fixtures/partner-token-parity.json';
import type { CapyGuardPolicySnapshot } from '../../../src/services/partnerToken.ts';
import { generateUnlockToken } from '../../../src/services/partnerToken.ts';
import {
  DEFAULT_POLICY,
  evaluateWithPolicy,
  exportPolicyJson,
  generateSeededEmbedding,
  isActiveIncognitoNode,
  isBrowserOverflowMenu,
  isBrowserPasswordOrPaymentScreen,
  isIncognitoLaunchClick,
  PRESET_SCENARIOS,
  parsePolicyJson,
  verifyUnlockToken,
} from '../engine.ts';
import {
  getEmbeddings,
  ingestConfirmedNsfw,
  removeClosestMatchingEmbedding,
  resetVectorStore,
} from '../vectorStore.ts';

function buildNormalizedVectorWithTargetSimilarity(
  baseVector: number[],
  targetSimilarity: number,
): number[] {
  // Construct unit vector u = targetSimilarity * base + sqrt(1 - s^2) * ortho
  const ortho = new Array<number>(baseVector.length).fill(0);
  // Make ortho orthogonal to baseVector via Gram-Schmidt against e_0 / e_1
  ortho[0] = 1;
  let dot = 0;
  for (let i = 0; i < baseVector.length; i++) {
    dot += ortho[i] * baseVector[i];
  }
  for (let i = 0; i < baseVector.length; i++) {
    ortho[i] -= dot * baseVector[i];
  }
  let orthoMag = 0;
  for (const v of ortho) orthoMag += v * v;
  orthoMag = Math.sqrt(orthoMag);
  const orthoUnit = ortho.map((v) => v / orthoMag);

  const beta = Math.sqrt(Math.max(0, 1 - targetSimilarity * targetSimilarity));
  return baseVector.map((v, i) => targetSimilarity * v + beta * orthoUnit[i]);
}

describe('MV3 Extension Engine Parity & Policy Tests', () => {
  for (const testCase of decisionParity.cases) {
    it(`matches decision-parity case "${testCase.id}"`, () => {
      const scenario = PRESET_SCENARIOS.find((s) => s.id === testCase.scenarioId);
      expect(scenario).toBeDefined();
      if (!scenario) return;

      const text = testCase.overrideText ?? scenario.visibleText;
      const candidateVector = generateSeededEmbedding(scenario.embeddingClusterKey, 0);
      const vectorStore = testCase.useMatchingFeedbackVector
        ? [
            {
              id: 9001,
              label: `Parity fixture: ${testCase.id}`,
              timestamp: 1_700_000_000_000,
              vector: candidateVector,
              sourcePackage: scenario.appPackage,
              samplePreview: scenario.title,
            },
          ]
        : [];

      const result = evaluateWithPolicy(
        {
          url: scenario.url ?? '',
          visibleText: text,
          scenario,
          customVector: candidateVector,
        },
        DEFAULT_POLICY,
        vectorStore,
        new Date(2026, 10, 17, 14, 0, 0).getTime(),
      );

      expect(result.shouldBlock).toBe(testCase.expected.shouldBlock);
      expect(result.zone).toBe(testCase.expected.zone);
      expect(result.trigger).toBe(testCase.expected.trigger);
    });
  }

  for (const incCase of decisionParity.incognitoCases) {
    it(`matches incognito parity case "${incCase.id}"`, () => {
      const { nodeText, nodeDesc, viewId, isSelected, inWebView, windowText } = incCase.input;
      let actual: boolean;
      switch (incCase.fn) {
        case 'isActiveIncognitoNode':
          actual = isActiveIncognitoNode(nodeText, nodeDesc, viewId, isSelected, inWebView);
          break;
        case 'isIncognitoLaunchClick':
          actual = isIncognitoLaunchClick(nodeText, nodeDesc, viewId, inWebView);
          break;
        case 'isBrowserOverflowMenu':
          actual = isBrowserOverflowMenu(windowText);
          break;
        case 'isBrowserPasswordOrPaymentScreen':
          actual = isBrowserPasswordOrPaymentScreen(windowText);
          break;
        default:
          throw new Error(`Unknown incognito parity fn: ${incCase.fn}`);
      }
      expect(actual).toBe(incCase.expected);
    });
  }

  for (const tokenCase of partnerTokenParity.tokenCases) {
    it(`matches partner-token-parity case "${tokenCase.id}"`, () => {
      if (tokenCase.expectedGeneratedToken !== null) {
        expect(generateUnlockToken(tokenCase.secret, tokenCase.challenge)).toBe(
          tokenCase.expectedGeneratedToken,
        );
      }
      const res = verifyUnlockToken(
        tokenCase.secret,
        tokenCase.challenge,
        tokenCase.inputToken,
        tokenCase.nowMs,
      );
      expect(res.valid).toBe(tokenCase.expectedValid);
      expect(res.reason).toBe(tokenCase.expectedReason);
    });
  }

  for (const policyCase of partnerTokenParity.policyCases) {
    it(`matches partner-token policyCase "${policyCase.id}"`, () => {
      const parsed = parsePolicyJson(policyCase.json);
      if (!policyCase.expectedValid) {
        expect(parsed).toBeNull();
        return;
      }
      expect(parsed).not.toBeNull();
      if (!parsed) return;
      if (policyCase.expectedCustomBlockedTerms) {
        expect(parsed.customBlockedTerms).toEqual(policyCase.expectedCustomBlockedTerms);
      }
      if (policyCase.expectedWhitelistedDomains) {
        expect(parsed.whitelistedDomains).toEqual(policyCase.expectedWhitelistedDomains);
      }
    });
  }

  it('bypasses blocking for whitelisted domains and subdomains', () => {
    const policy: CapyGuardPolicySnapshot = {
      ...DEFAULT_POLICY,
      customBlockedTerms: ['quantum'],
      whitelistedDomains: ['wikipedia.org'],
    };

    const result = evaluateWithPolicy(
      {
        url: 'https://en.wikipedia.org/wiki/Quantum_entanglement',
        visibleText: 'Quantum entanglement article',
      },
      policy,
      [],
    );

    expect(result.shouldBlock).toBe(false);
    expect(result.whitelisted).toBe(true);
    expect(result.zone).toBe('SAFE');
  });

  it('blocks pages matching customBlockedTerms', () => {
    const policy: CapyGuardPolicySnapshot = {
      ...DEFAULT_POLICY,
      customBlockedTerms: ['distraction-feed.local'],
    };

    const result = evaluateWithPolicy(
      {
        url: 'http://distraction-feed.local/scroll',
        visibleText: 'Infinite scroll feed',
      },
      policy,
      [],
    );

    expect(result.shouldBlock).toBe(true);
    expect(result.trigger).toBe('FAST_PATH_TEXT');
    expect(result.reason).toContain('distraction-feed.local');
  });

  it('enforces Night Owl 0.82 vector threshold during night hours vs 0.88 during day', () => {
    const baseVec = generateSeededEmbedding('night_owl_cluster', 0);
    const candidateVec = buildNormalizedVectorWithTargetSimilarity(baseVec, 0.84);
    const vectorStore = [
      {
        id: 501,
        timestamp: 1_700_000_000_000,
        label: 'NIGHT_OWL_TEST_VECTOR',
        sourcePackage: 'browser.extension',
        vector: baseVec,
        samplePreview: 'Night Owl Test',
      },
    ];

    const ambiguousProbs = {
      neutral: 0.22,
      sexy: 0.71,
      porn: 0.44,
      hentai: 0.01,
      drawings: 0.02,
    };

    const dayMs = new Date(2026, 10, 17, 14, 0, 0).getTime();
    const dayResult = evaluateWithPolicy(
      {
        url: 'https://example.com/gallery',
        visibleText: 'Summer gallery',
        probabilities: ambiguousProbs,
        customVector: candidateVec,
      },
      DEFAULT_POLICY,
      vectorStore,
      dayMs,
    );
    expect(dayResult.nightOwlActive).toBe(false);
    expect(dayResult.shouldBlock).toBe(false);

    const nightMs = new Date(2026, 10, 17, 1, 30, 0).getTime();
    const nightResult = evaluateWithPolicy(
      {
        url: 'https://example.com/gallery',
        visibleText: 'Summer gallery',
        probabilities: ambiguousProbs,
        customVector: candidateVec,
      },
      DEFAULT_POLICY,
      vectorStore,
      nightMs,
    );
    expect(nightResult.nightOwlActive).toBe(true);
    expect(nightResult.shouldBlock).toBe(true);
    expect(nightResult.trigger).toBe('VECTOR_MEMORY_MATCH');
  });

  it('blocks incognito tabs when incognitoGuard is enabled', () => {
    const result = evaluateWithPolicy(
      {
        url: 'https://example.com',
        visibleText: 'Safe article',
        isIncognito: true,
      },
      DEFAULT_POLICY,
      [],
    );
    expect(result.shouldBlock).toBe(true);
    expect(result.trigger).toBe('INCOGNITO_GUARD');
  });

  it('blocks revealing Meta AI alt-text when socialFeedShield is enabled', () => {
    const result = evaluateWithPolicy(
      {
        url: 'https://instagram.com/explore',
        visibleText: 'Explore feed',
        mediaAltText: 'May be an image of 1 person, bikini and beach',
      },
      DEFAULT_POLICY,
      [],
    );
    expect(result.shouldBlock).toBe(true);
    expect(result.trigger).toBe('FAST_PATH_TEXT');
  });

  it('roundtrips capyguard-policy-v1 JSON export and import', () => {
    const json = exportPolicyJson(
      {
        customBlockedTerms: ['  Gambling.com ', 'bad-word'],
        whitelistedDomains: ['https://www.Wikipedia.org/'],
        guards: DEFAULT_POLICY.guards,
      },
      1_700_000_000_000,
    );
    const parsed = parsePolicyJson(json);
    expect(parsed).not.toBeNull();
    expect(parsed?.customBlockedTerms).toEqual(['bad-word', 'gambling.com']);
    expect(parsed?.whitelistedDomains).toEqual(['wikipedia.org']);
  });

  it('supports vector store reinforcement and false-positive unlearning', async () => {
    await resetVectorStore();
    const initial = await getEmbeddings();
    const vec = generateSeededEmbedding('fp_unlearn_test', 0);

    const added = await ingestConfirmedNsfw(vec, 'TEST_NSFW', 'browser.extension', 'Test sample');
    expect(added.label).toBe('TEST_NSFW');

    const removed = await removeClosestMatchingEmbedding(vec, 0.9);
    expect(removed.removed?.id).toBe(added.id);
    expect(removed.remaining.length).toBe(initial.length);
  });
});
