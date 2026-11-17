export const CHALLENGE_BUCKET_MS = 600_000; // 10 minutes
export const POLICY_SCHEMA_V1 = 'capyguard-policy-v1';

export type TokenVerificationReason =
  | 'valid'
  | 'invalid_challenge'
  | 'invalid_token_format'
  | 'future_challenge'
  | 'expired_challenge'
  | 'missing_secret'
  | 'token_mismatch';

export interface TokenVerificationResult {
  valid: boolean;
  reason: TokenVerificationReason;
  normalizedChallenge: string | null;
  challengeBucket: number | null;
  currentBucket: number;
}

export interface CapyGuardPolicyGuards {
  incognitoGuard: boolean;
  settingsSelfDefense: boolean;
  nightOwlMode: boolean;
  socialFeedShield: boolean;
  nightStartHour: number;
  nightEndHour: number;
}

export interface CapyGuardPolicySnapshot {
  schema: typeof POLICY_SCHEMA_V1;
  exportedAtMs: number;
  customBlockedTerms: string[];
  whitelistedDomains: string[];
  guards: CapyGuardPolicyGuards;
}

const SHA256_K = new Uint32Array([
  0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
  0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
  0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
  0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
  0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
  0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
  0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
  0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
]);

const SHA256_INIT = new Uint32Array([
  0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
  0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
]);

function rotr(x: number, n: number): number {
  return (x >>> n) | (x << (32 - n));
}

export function sha256Bytes(data: Uint8Array): Uint8Array {
  const bitLen = data.length * 8;
  const paddedLen = Math.ceil((data.length + 9) / 64) * 64;
  const padded = new Uint8Array(paddedLen);
  padded.set(data);
  padded[data.length] = 0x80;

  const view = new DataView(padded.buffer);
  const hi = Math.floor(bitLen / 0x100000000);
  const lo = bitLen >>> 0;
  view.setUint32(paddedLen - 8, hi, false);
  view.setUint32(paddedLen - 4, lo, false);

  const h = new Uint32Array(SHA256_INIT);
  const w = new Uint32Array(64);

  for (let offset = 0; offset < paddedLen; offset += 64) {
    for (let i = 0; i < 16; i++) {
      w[i] = view.getUint32(offset + i * 4, false);
    }
    for (let i = 16; i < 64; i++) {
      const s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >>> 3);
      const s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >>> 10);
      w[i] = (w[i - 16] + s0 + w[i - 7] + s1) >>> 0;
    }

    let [a, b, c, d, e, f, g, hh] = h;
    for (let i = 0; i < 64; i++) {
      const S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
      const ch = (e & f) ^ (~e & g);
      const temp1 = (hh + S1 + ch + SHA256_K[i] + w[i]) >>> 0;
      const S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
      const maj = (a & b) ^ (a & c) ^ (b & c);
      const temp2 = (S0 + maj) >>> 0;

      hh = g;
      g = f;
      f = e;
      e = (d + temp1) >>> 0;
      d = c;
      c = b;
      b = a;
      a = (temp1 + temp2) >>> 0;
    }

    h[0] = (h[0] + a) >>> 0;
    h[1] = (h[1] + b) >>> 0;
    h[2] = (h[2] + c) >>> 0;
    h[3] = (h[3] + d) >>> 0;
    h[4] = (h[4] + e) >>> 0;
    h[5] = (h[5] + f) >>> 0;
    h[6] = (h[6] + g) >>> 0;
    h[7] = (h[7] + hh) >>> 0;
  }

  const out = new Uint8Array(32);
  const outView = new DataView(out.buffer);
  for (let i = 0; i < 8; i++) {
    outView.setUint32(i * 4, h[i], false);
  }
  return out;
}

export function hmacSha256Bytes(keyBytes: Uint8Array, messageBytes: Uint8Array): Uint8Array {
  const blockSize = 64;
  const normalizedKey = keyBytes.length > blockSize ? sha256Bytes(keyBytes) : keyBytes;
  const kPad = new Uint8Array(blockSize);
  kPad.set(normalizedKey);

  const oKeyPad = new Uint8Array(blockSize);
  const iKeyPad = new Uint8Array(blockSize);
  for (let i = 0; i < blockSize; i++) {
    oKeyPad[i] = kPad[i] ^ 0x5c;
    iKeyPad[i] = kPad[i] ^ 0x36;
  }

  const inner = new Uint8Array(blockSize + messageBytes.length);
  inner.set(iKeyPad, 0);
  inner.set(messageBytes, blockSize);
  const innerHash = sha256Bytes(inner);

  const outer = new Uint8Array(blockSize + innerHash.length);
  outer.set(oKeyPad, 0);
  outer.set(innerHash, blockSize);
  return sha256Bytes(outer);
}

function utf8Bytes(str: string): Uint8Array {
  return new TextEncoder().encode(str);
}

function constantTimeEquals(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

export function getChallengeBucket(nowMs: number = Date.now()): number {
  return Math.floor(nowMs / CHALLENGE_BUCKET_MS);
}

export function generateChallenge(nowMs: number = Date.now(), nonceHex?: string): string {
  const bucket = getChallengeBucket(nowMs);
  let nonce = nonceHex?.trim().toUpperCase();
  if (!nonce || !/^[0-9A-F]{8}$/.test(nonce)) {
    const bytes = new Uint8Array(4);
    crypto.getRandomValues(bytes);
    nonce = Array.from(bytes, (b) => b.toString(16).padStart(2, '0'))
      .join('')
      .toUpperCase();
  }
  return `CG1-${nonce}-${bucket}`;
}

export function toChallengeUri(challenge: string): string {
  const normalized = normalizeChallenge(challenge) ?? challenge.trim();
  return `capyguard://challenge/${normalized}`;
}

export function normalizeChallenge(raw: string): string | null {
  let trimmed = raw.trim();
  if (trimmed.toLowerCase().startsWith('capyguard://challenge/')) {
    trimmed = trimmed.slice('capyguard://challenge/'.length);
  }
  const upper = trimmed.toUpperCase();
  const match = /^CG1-([0-9A-F]{8})-(\d+)$/.exec(upper);
  if (!match) return null;
  const bucket = Number.parseInt(match[2], 10);
  if (!Number.isSafeInteger(bucket) || bucket < 0) return null;
  return `CG1-${match[1]}-${bucket}`;
}

export function generateUnlockToken(secret: string, rawChallenge: string): string | null {
  const cleanSecret = secret.trim();
  if (cleanSecret.length === 0) return null;
  const normalized = normalizeChallenge(rawChallenge);
  if (!normalized) return null;

  const bucketStr = normalized.split('-')[2];
  const canonicalInput = `capyguard-unlock-v1|${normalized}|${bucketStr}`;
  const mac = hmacSha256Bytes(utf8Bytes(cleanSecret), utf8Bytes(canonicalInput));
  const unsigned = ((mac[0] << 24) | (mac[1] << 16) | (mac[2] << 8) | mac[3]) >>> 0;
  return String(unsigned % 100_000_000).padStart(8, '0');
}

export function verifyUnlockToken(
  secret: string,
  rawChallenge: string,
  rawToken: string,
  nowMs: number = Date.now(),
): TokenVerificationResult {
  const currentBucket = getChallengeBucket(nowMs);
  const normalized = normalizeChallenge(rawChallenge);
  if (!normalized) {
    return {
      valid: false,
      reason: 'invalid_challenge',
      normalizedChallenge: null,
      challengeBucket: null,
      currentBucket,
    };
  }

  const challengeBucket = Number.parseInt(normalized.split('-')[2], 10);
  const cleanedToken = rawToken.replace(/[\s-]/g, '');
  if (!/^\d{8}$/.test(cleanedToken)) {
    return {
      valid: false,
      reason: 'invalid_token_format',
      normalizedChallenge: normalized,
      challengeBucket,
      currentBucket,
    };
  }

  const delta = currentBucket - challengeBucket;
  if (delta < 0) {
    return {
      valid: false,
      reason: 'future_challenge',
      normalizedChallenge: normalized,
      challengeBucket,
      currentBucket,
    };
  }
  if (delta > 1) {
    return {
      valid: false,
      reason: 'expired_challenge',
      normalizedChallenge: normalized,
      challengeBucket,
      currentBucket,
    };
  }

  const expected = generateUnlockToken(secret, normalized);
  if (!expected) {
    return {
      valid: false,
      reason: 'missing_secret',
      normalizedChallenge: normalized,
      challengeBucket,
      currentBucket,
    };
  }

  const isMatch = constantTimeEquals(expected, cleanedToken);
  return {
    valid: isMatch,
    reason: isMatch ? 'valid' : 'token_mismatch',
    normalizedChallenge: normalized,
    challengeBucket,
    currentBucket,
  };
}

function normalizeWhitelistDomain(raw: string): string {
  return raw
    .trim()
    .toLowerCase()
    .replace(/^https?:\/\//, '')
    .replace(/^www\./, '')
    .replace(/\/+$/, '');
}

export function exportPolicyJson(
  snapshot: Omit<CapyGuardPolicySnapshot, 'schema' | 'exportedAtMs'>,
  exportedAtMs: number = Date.now(),
): string {
  const normalized: CapyGuardPolicySnapshot = {
    schema: POLICY_SCHEMA_V1,
    exportedAtMs,
    customBlockedTerms: Array.from(
      new Set(snapshot.customBlockedTerms.map((t) => t.trim().toLowerCase()).filter(Boolean)),
    ).sort(),
    whitelistedDomains: Array.from(
      new Set(snapshot.whitelistedDomains.map(normalizeWhitelistDomain).filter(Boolean)),
    ).sort(),
    guards: {
      incognitoGuard: Boolean(snapshot.guards.incognitoGuard),
      settingsSelfDefense: Boolean(snapshot.guards.settingsSelfDefense),
      nightOwlMode: Boolean(snapshot.guards.nightOwlMode),
      socialFeedShield: Boolean(snapshot.guards.socialFeedShield),
      nightStartHour: snapshot.guards.nightStartHour,
      nightEndHour: snapshot.guards.nightEndHour,
    },
  };
  return JSON.stringify(normalized, null, 2);
}

export function parsePolicyJson(json: string): CapyGuardPolicySnapshot | null {
  let parsed: unknown;
  try {
    parsed = JSON.parse(json);
  } catch {
    return null;
  }

  if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
    return null;
  }

  const obj = parsed as Record<string, unknown>;
  if (obj.schema !== POLICY_SCHEMA_V1) {
    return null;
  }

  const exportedAtMs = typeof obj.exportedAtMs === 'number' && Number.isFinite(obj.exportedAtMs)
    ? Math.trunc(obj.exportedAtMs)
    : 0;

  if (obj.customBlockedTerms !== undefined && !Array.isArray(obj.customBlockedTerms)) {
    return null;
  }
  const rawBlocked = Array.isArray(obj.customBlockedTerms) ? obj.customBlockedTerms : [];
  if (!rawBlocked.every((item) => typeof item === 'string')) {
    return null;
  }

  if (obj.whitelistedDomains !== undefined && !Array.isArray(obj.whitelistedDomains)) {
    return null;
  }
  const rawWhitelist = Array.isArray(obj.whitelistedDomains) ? obj.whitelistedDomains : [];
  if (!rawWhitelist.every((item) => typeof item === 'string')) {
    return null;
  }

  const rawGuards =
    typeof obj.guards === 'object' && obj.guards !== null && !Array.isArray(obj.guards)
      ? (obj.guards as Record<string, unknown>)
      : {};

  const nightStartHour =
    typeof rawGuards.nightStartHour === 'number' && Number.isInteger(rawGuards.nightStartHour)
      ? rawGuards.nightStartHour
      : 23;
  const nightEndHour =
    typeof rawGuards.nightEndHour === 'number' && Number.isInteger(rawGuards.nightEndHour)
      ? rawGuards.nightEndHour
      : 6;

  if (nightStartHour < 0 || nightStartHour > 23 || nightEndHour < 0 || nightEndHour > 23) {
    return null;
  }

  const boolOrDefault = (val: unknown, fallback: boolean): boolean =>
    typeof val === 'boolean' ? val : fallback;

  return {
    schema: POLICY_SCHEMA_V1,
    exportedAtMs,
    customBlockedTerms: Array.from(
      new Set((rawBlocked as string[]).map((t) => t.trim().toLowerCase()).filter(Boolean)),
    ).sort(),
    whitelistedDomains: Array.from(
      new Set((rawWhitelist as string[]).map(normalizeWhitelistDomain).filter(Boolean)),
    ).sort(),
    guards: {
      incognitoGuard: boolOrDefault(rawGuards.incognitoGuard, true),
      settingsSelfDefense: boolOrDefault(rawGuards.settingsSelfDefense, true),
      nightOwlMode: boolOrDefault(rawGuards.nightOwlMode, true),
      socialFeedShield: boolOrDefault(rawGuards.socialFeedShield, true),
      nightStartHour,
      nightEndHour,
    },
  };
}
