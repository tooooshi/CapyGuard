import { describe, expect, it } from 'vitest';
import parityFixture from '../../../../fixtures/partner-token-parity.json';
import {
  exportPolicyJson,
  generateChallenge,
  generateUnlockToken,
  normalizeChallenge,
  parsePolicyJson,
  toChallengeUri,
  verifyUnlockToken,
} from '../partnerToken';

describe('partnerToken & policy parity (fixtures/partner-token-parity.json)', () => {
  for (const tc of parityFixture.tokenCases) {
    it(`tokenCase: ${tc.id}`, () => {
      if (tc.expectedGeneratedToken !== null) {
        expect(generateUnlockToken(tc.secret, tc.challenge)).toBe(tc.expectedGeneratedToken);
      }
      const res = verifyUnlockToken(tc.secret, tc.challenge, tc.inputToken, tc.nowMs);
      expect(res.valid).toBe(tc.expectedValid);
      expect(res.reason).toBe(tc.expectedReason);
    });
  }

  for (const pc of parityFixture.policyCases) {
    it(`policyCase: ${pc.id}`, () => {
      const parsed = parsePolicyJson(pc.json);
      if (!pc.expectedValid) {
        expect(parsed).toBeNull();
        return;
      }
      expect(parsed).not.toBeNull();
      if (!parsed) return;
      expect(parsed.customBlockedTerms).toEqual(pc.expectedCustomBlockedTerms);
      expect(parsed.whitelistedDomains).toEqual(pc.expectedWhitelistedDomains);
      expect(parsed.guards.nightOwlMode).toBe(pc.expectedNightOwlMode);
      expect(parsed.guards.nightStartHour).toBe(pc.expectedNightStartHour);
      expect(parsed.guards.nightEndHour).toBe(pc.expectedNightEndHour);

      const reExported = exportPolicyJson(parsed, parsed.exportedAtMs);
      const reparsed = parsePolicyJson(reExported);
      expect(reparsed).toEqual(parsed);
    });
  }

  it('generates and normalizes challenge URIs', () => {
    const ch = generateChallenge(1700000000000, 'deadbeef');
    expect(ch).toBe('CG1-DEADBEEF-2833333');
    const uri = toChallengeUri(ch);
    expect(uri).toBe('capyguard://challenge/CG1-DEADBEEF-2833333');
    expect(normalizeChallenge(uri)).toBe(ch);
    expect(normalizeChallenge('invalid-challenge')).toBeNull();
  });
});
