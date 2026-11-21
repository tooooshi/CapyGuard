import type { CapyGuardPolicySnapshot } from './core/partnerToken.ts';
import type {
  ClassificationProbabilities,
  DecisionTrigger,
  InferenceZone,
  StoredEmbedding,
} from './core/sentinel.ts';

export interface PageEvaluationPayload {
  url: string;
  title: string;
  visibleText: string;
  mediaAltText: string;
  isIncognito?: boolean;
  perceptualProbabilities?: ClassificationProbabilities;
  perceptualVector?: number[];
  imageUrls?: string[];
}

export interface OffscreenClassifyImagesMessage {
  type: 'CAPYGUARD_OFFSCREEN_CLASSIFY_IMAGES';
  imageUrls: string[];
}

export interface OffscreenClassifyImagesResponse {
  ok: boolean;
  probabilities?: ClassificationProbabilities;
  vector?: number[];
  sourceImageUrl?: string;
}

export interface LastBlockedRecord {
  id: string;
  timestamp: number;
  url: string;
  title: string;
  trigger: DecisionTrigger;
  reason: string;
  zone: InferenceZone;
  similarityScore: number;
  embedding: number[];
  matchedVectorId?: number;
}

export interface ExtensionState {
  enabled: boolean;
  policy: CapyGuardPolicySnapshot;
  partnerLockEnabled: boolean;
  partnerSecret: string;
  activeChallenge: string;
  unlockedUntilMs: number;
  blockedCount: number;
  zenStreakDays: number;
  lastBlocked: LastBlockedRecord | null;
  vectorCount: number;
}

export interface PublicExtensionState extends ExtensionState {
  partnerSecret: '';
  hasPartnerSecret: boolean;
}

export type ExtensionMessage =
  | { type: 'EVALUATE_PAGE'; payload: PageEvaluationPayload }
  | { type: 'GET_STATE' }
  | { type: 'TOGGLE_SHIELD'; enabled: boolean }
  | { type: 'UPDATE_POLICY'; policy: CapyGuardPolicySnapshot }
  | { type: 'IMPORT_POLICY_JSON'; json: string }
  | { type: 'EXPORT_POLICY_JSON' }
  | { type: 'SET_PARTNER_LOCK'; enabled: boolean; secret: string }
  | { type: 'GENERATE_CHALLENGE' }
  | { type: 'VERIFY_PARTNER_TOKEN'; token: string; challenge?: string }
  | { type: 'REPORT_FALSE_POSITIVE'; addDomainToWhitelist?: boolean }
  | { type: 'REINFORCE_BLOCK'; label?: string }
  | { type: 'GET_VECTOR_STORE' }
  | { type: 'RESET_VECTOR_STORE' };

export interface EvaluatePageResponse {
  ok: true;
  shouldBlock: boolean;
  trigger: DecisionTrigger;
  reason: string;
  zone: InferenceZone;
  similarityScore: number;
  evaluatedInMs: number;
  whitelisted: boolean;
}

export interface StateResponse {
  ok: true;
  state: PublicExtensionState;
}

export interface PolicyExportResponse {
  ok: true;
  json: string;
}

export interface PolicyImportResponse {
  ok: boolean;
  policy?: CapyGuardPolicySnapshot;
  error?: string;
}

export interface PartnerTokenResponse {
  ok: boolean;
  valid: boolean;
  reason: string;
  unlockedUntilMs: number;
  state?: PublicExtensionState;
}

export interface FalsePositiveResponse {
  ok: boolean;
  removedId: number | null;
  similarity: number;
  whitelistedDomain: string | null;
  state: PublicExtensionState;
}

export interface VectorStoreResponse {
  ok: true;
  embeddings: StoredEmbedding[];
}

export interface GenericErrorResponse {
  ok: false;
  error: string;
}
