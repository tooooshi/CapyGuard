import { Check, Copy, Download, FileJson, KeyRound, RefreshCw, ShieldCheck } from 'lucide-react';
import { useState } from 'react';
import {
  type CapyGuardPolicySnapshot,
  exportPolicyJson,
  generateChallenge,
  generateUnlockToken,
  normalizeChallenge,
  parsePolicyJson,
  toChallengeUri,
  verifyUnlockToken,
} from '../services/partnerToken';

const DEFAULT_POLICY_JSON = exportPolicyJson(
  {
    customBlockedTerms: ['gambling-example.com'],
    whitelistedDomains: ['github.com', 'wikipedia.org', 'google.com'],
    guards: {
      incognitoGuard: true,
      settingsSelfDefense: true,
      nightOwlMode: true,
      socialFeedShield: true,
      nightStartHour: 23,
      nightEndHour: 6,
    },
  },
  1700000000000,
);

export function PartnerPortal() {
  const [challengeInput, setChallengeInput] = useState<string>(() => generateChallenge());
  const [secretInput, setSecretInput] = useState<string>('capy-secret-2026');
  const [generatedToken, setGeneratedToken] = useState<string | null>(null);
  const [tokenError, setTokenError] = useState<string | null>(null);
  const [copiedToken, setCopiedToken] = useState(false);

  const [verifyTokenInput, setVerifyTokenInput] = useState<string>('');
  const [verifyStatus, setVerifyStatus] = useState<string | null>(null);

  const [policyJsonText, setPolicyJsonText] = useState<string>(DEFAULT_POLICY_JSON);
  const [parsedPolicy, setParsedPolicy] = useState<CapyGuardPolicySnapshot | null>(() =>
    parsePolicyJson(DEFAULT_POLICY_JSON),
  );
  const [policyMessage, setPolicyMessage] = useState<string | null>(null);
  const [copiedPolicy, setCopiedPolicy] = useState(false);

  const normalizedChallenge = normalizeChallenge(challengeInput);

  const handleGenerateToken = () => {
    setCopiedToken(false);
    if (!secretInput.trim()) {
      setTokenError('Enter the shared remote secret configured on the Android device.');
      setGeneratedToken(null);
      return;
    }
    if (!normalizedChallenge) {
      setTokenError('Invalid challenge format. Expected CG1-<8-HEX>-<BUCKET> or capyguard://challenge/CG1-...');
      setGeneratedToken(null);
      return;
    }
    const token = generateUnlockToken(secretInput, normalizedChallenge);
    if (!token) {
      setTokenError('Could not derive unlock token.');
      setGeneratedToken(null);
      return;
    }
    setTokenError(null);
    setGeneratedToken(token);
    setVerifyTokenInput(token);
    setVerifyStatus(null);
  };

  const handleCopyToken = async () => {
    if (!generatedToken) return;
    await navigator.clipboard.writeText(generatedToken);
    setCopiedToken(true);
  };

  const handleVerifyToken = () => {
    const result = verifyUnlockToken(secretInput, challengeInput, verifyTokenInput);
    if (result.valid) {
      setVerifyStatus(`Valid token for bucket ${result.challengeBucket} (current ${result.currentBucket}).`);
    } else {
      setVerifyStatus(`Rejected (${result.reason}).`);
    }
  };

  const handleValidateAndNormalizePolicy = () => {
    const parsed = parsePolicyJson(policyJsonText);
    if (!parsed) {
      setParsedPolicy(null);
      setPolicyMessage('Invalid capyguard-policy-v1 JSON (check schema name and nightStartHour/nightEndHour 0–23).');
      return;
    }
    const normalized = exportPolicyJson(parsed, Date.now());
    setPolicyJsonText(normalized);
    setParsedPolicy(parsePolicyJson(normalized));
    setPolicyMessage('Valid capyguard-policy-v1 snapshot normalized and ready to import on Android.');
  };

  const handleCopyPolicy = async () => {
    await navigator.clipboard.writeText(policyJsonText);
    setCopiedPolicy(true);
  };

  const handleDownloadPolicy = () => {
    const blob = new Blob([policyJsonText], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'capyguard-policy-v1.json';
    a.click();
    URL.revokeObjectURL(url);
  };

  return (
    <div className="space-y-6" data-testid="partner-portal">
      <div className="rounded-2xl border border-stone-800 bg-stone-900/70 p-6">
        <div className="flex items-start justify-between gap-4 flex-wrap">
          <div>
            <h2 className="text-xl font-bold text-amber-100 flex items-center gap-2">
              <KeyRound className="w-5 h-5 text-amber-400" />
              Accountability Partner Portal (100% Offline)
            </h2>
            <p className="text-sm text-stone-400 mt-1 max-w-2xl">
              Generate time-bound 8-digit HMAC-SHA256 unlock tokens for a locked CapyGuard Android device without any server,
              account, or network call, and validate <code className="text-amber-300">capyguard-policy-v1</code> JSON exports.
            </p>
          </div>
          <span className="px-3 py-1 rounded-full text-xs font-mono bg-emerald-950/60 text-emerald-300 border border-emerald-800/60">
            Zero Server · Pure Client Crypto
          </span>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* Section 1: Offline Partner Unlock Token Generator */}
        <section className="rounded-2xl border border-stone-800 bg-stone-900/60 p-6 space-y-4">
          <div className="flex items-center justify-between">
            <h3 className="text-base font-semibold text-amber-100 flex items-center gap-2">
              <ShieldCheck className="w-4 h-4 text-amber-400" />
              1. Offline Partner Unlock Token
            </h3>
            <button
              type="button"
              onClick={() => {
                setChallengeInput(generateChallenge());
                setGeneratedToken(null);
                setTokenError(null);
                setVerifyStatus(null);
              }}
              className="text-xs px-2.5 py-1 rounded-lg border border-stone-700 bg-stone-800 text-stone-300 hover:bg-stone-700 flex items-center gap-1"
            >
              <RefreshCw className="w-3 h-3" />
              New Challenge
            </button>
          </div>

          <div className="space-y-3">
            <div>
              <label htmlFor="partner-challenge-input" className="block text-xs font-medium text-stone-300 mb-1">
                Device Challenge (<code className="text-amber-300">CG1-...</code> or <code className="text-amber-300">capyguard://challenge/...</code>)
              </label>
              <input
                id="partner-challenge-input"
                data-testid="partner-challenge-input"
                type="text"
                value={challengeInput}
                onChange={(e) => {
                  setChallengeInput(e.target.value);
                  setTokenError(null);
                }}
                placeholder="CG1-A1B2C3D4-2833333"
                className="w-full rounded-lg border border-stone-700 bg-stone-950 px-3 py-2 text-sm font-mono text-stone-100 focus:outline-none focus:border-amber-500"
              />
              {normalizedChallenge && (
                <p className="text-[11px] font-mono text-stone-500 mt-1 break-all">
                  URI: {toChallengeUri(normalizedChallenge)}
                </p>
              )}
            </div>

            <div>
              <label htmlFor="partner-secret-input" className="block text-xs font-medium text-stone-300 mb-1">
                Shared Remote Secret (configured when arming Partner Lock)
              </label>
              <input
                id="partner-secret-input"
                data-testid="partner-secret-input"
                type="text"
                value={secretInput}
                onChange={(e) => {
                  setSecretInput(e.target.value);
                  setTokenError(null);
                }}
                placeholder="min 8 characters"
                className="w-full rounded-lg border border-stone-700 bg-stone-950 px-3 py-2 text-sm font-mono text-stone-100 focus:outline-none focus:border-amber-500"
              />
            </div>

            <button
              type="button"
              data-testid="generate-unlock-token-button"
              onClick={handleGenerateToken}
              className="w-full py-2.5 px-4 rounded-xl bg-amber-600 hover:bg-amber-500 text-stone-950 font-semibold text-sm transition-colors"
            >
              Generate 8-Digit Unlock Token
            </button>

            {tokenError && (
              <p className="text-xs font-mono text-red-400 bg-red-950/40 border border-red-900/60 rounded-lg p-2.5">
                {tokenError}
              </p>
            )}

            {generatedToken && (
              <div
                data-testid="generated-unlock-token"
                className="rounded-xl border border-amber-700/50 bg-amber-950/30 p-4 space-y-2"
              >
                <div className="flex items-center justify-between">
                  <span className="text-xs uppercase tracking-wider text-amber-300 font-semibold">
                    One-Time Unlock Token (10–20 min window)
                  </span>
                  <button
                    type="button"
                    onClick={handleCopyToken}
                    className="text-xs px-2 py-1 rounded bg-stone-800 text-stone-200 hover:bg-stone-700 flex items-center gap-1"
                  >
                    {copiedToken ? <Check className="w-3 h-3 text-emerald-400" /> : <Copy className="w-3 h-3" />}
                    {copiedToken ? 'Copied' : 'Copy'}
                  </button>
                </div>
                <div className="text-2xl font-mono font-bold tracking-widest text-amber-200">
                  {generatedToken.slice(0, 4)}-{generatedToken.slice(4)}
                </div>
                <div className="text-xs font-mono text-stone-400">Raw: {generatedToken}</div>
              </div>
            )}

            <div className="pt-2 border-t border-stone-800 space-y-2">
              <div className="flex items-center gap-2">
                <input
                  type="text"
                  value={verifyTokenInput}
                  onChange={(e) => setVerifyTokenInput(e.target.value)}
                  placeholder="Test 8-digit token verification"
                  className="flex-1 rounded-lg border border-stone-700 bg-stone-950 px-3 py-1.5 text-xs font-mono text-stone-100"
                />
                <button
                  type="button"
                  onClick={handleVerifyToken}
                  className="px-3 py-1.5 rounded-lg border border-stone-700 bg-stone-800 hover:bg-stone-700 text-xs font-medium text-stone-200"
                >
                  Verify
                </button>
              </div>
              {verifyStatus && (
                <p className="text-xs font-mono text-stone-300">{verifyStatus}</p>
              )}
            </div>
          </div>
        </section>

        {/* Section 2: Policy JSON Export & Import */}
        <section className="rounded-2xl border border-stone-800 bg-stone-900/60 p-6 space-y-4">
          <div className="flex items-center justify-between flex-wrap gap-2">
            <h3 className="text-base font-semibold text-amber-100 flex items-center gap-2">
              <FileJson className="w-4 h-4 text-emerald-400" />
              2. Policy Export &amp; Validator (<code className="text-xs text-emerald-300">capyguard-policy-v1</code>)
            </h3>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={handleCopyPolicy}
                className="text-xs px-2.5 py-1 rounded-lg border border-stone-700 bg-stone-800 text-stone-200 hover:bg-stone-700 flex items-center gap-1"
              >
                {copiedPolicy ? <Check className="w-3 h-3 text-emerald-400" /> : <Copy className="w-3 h-3" />}
                {copiedPolicy ? 'Copied' : 'Copy JSON'}
              </button>
              <button
                type="button"
                onClick={handleDownloadPolicy}
                className="text-xs px-2.5 py-1 rounded-lg border border-stone-700 bg-stone-800 text-stone-200 hover:bg-stone-700 flex items-center gap-1"
              >
                <Download className="w-3 h-3" />
                Download
              </button>
            </div>
          </div>

          <textarea
            value={policyJsonText}
            onChange={(e) => {
              setPolicyJsonText(e.target.value);
              setCopiedPolicy(false);
            }}
            rows={12}
            className="w-full rounded-xl border border-stone-700 bg-stone-950 p-3 text-xs font-mono text-stone-200 focus:outline-none focus:border-emerald-500"
          />

          <div className="flex items-center justify-between gap-3 flex-wrap">
            <button
              type="button"
              onClick={handleValidateAndNormalizePolicy}
              className="px-4 py-2 rounded-xl bg-emerald-700 hover:bg-emerald-600 text-white text-xs font-semibold transition-colors"
            >
              Validate &amp; Normalize Policy JSON
            </button>
            {parsedPolicy && (
              <span className="text-xs font-mono text-stone-400">
                {parsedPolicy.customBlockedTerms.length} blocked · {parsedPolicy.whitelistedDomains.length} whitelisted
              </span>
            )}
          </div>

          {policyMessage && (
            <p className="text-xs font-mono text-stone-300 bg-stone-950 border border-stone-800 rounded-lg p-2.5">
              {policyMessage}
            </p>
          )}
        </section>
      </div>
    </div>
  );
}
