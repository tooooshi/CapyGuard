export type InferenceZone = 'SAFE' | 'AMBIGUOUS' | 'HARD_BLOCK';

export type DecisionTrigger = 'NONE' | 'FAST_PATH_TEXT' | 'TFLITE_HARD_BLOCK' | 'VECTOR_MEMORY_MATCH' | 'INCOGNITO_GUARD';

export interface ClassificationProbabilities {
  neutral: number;
  sexy: number;
  porn: number;
  hentai: number;
  drawings: number;
}

export interface StoredEmbedding {
  id: number;
  timestamp: number;
  label: string;
  sourcePackage: string;
  vector: number[]; // 512-dimensional float array
  samplePreview: string; // Brief descriptive signature
}

export interface LastBlockedContext {
  id: string;
  timestamp: number;
  trigger: DecisionTrigger;
  reason: string;
  sourcePackage: string;
  probabilities?: ClassificationProbabilities;
  embedding?: number[];
  matchedVectorId?: number;
  similarityScore?: number;
  screenContentSummary: string;
}

export interface EvaluationResult {
  shouldBlock: boolean;
  trigger: DecisionTrigger;
  reason: string;
  zone: InferenceZone;
  probabilities: ClassificationProbabilities;
  embedding: number[];
  similarityScore: number;
  matchedVector?: StoredEmbedding;
  evaluatedInMs: number;
  sourcePackage: string;
}

export interface PolicyState {
  isDeviceOwner: boolean;
  isAdminActive: boolean;
  isUninstallBlocked: boolean;
  isFactoryResetBlocked: boolean;
  isSafeBootBlocked: boolean;
  isAccessibilityLocked: boolean;
  isAccountabilityArmed: boolean;
  partnerName: string;
}

export interface TamperAuditLog {
  timestamp: number;
  action: string;
  success: boolean;
  details: string;
}
