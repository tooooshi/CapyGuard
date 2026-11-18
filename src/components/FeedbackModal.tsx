import type React from 'react';
import { useState } from 'react';
import { ShieldAlert, CheckCircle2, AlertTriangle, X, Database, } from 'lucide-react';
import { useEscapeKey } from '../hooks/useEscapeKey';
import type { LastBlockedContext, } from '../types/sentinel';

interface FeedbackModalProps {
  isOpen: boolean;
  onClose: () => void;
  lastBlocked: LastBlockedContext | null;
  onConfirmFalsePositive: (embedding: number[], sourcePackage: string) => void;
  onConfirmTruePositive: (embedding: number[], sourcePackage: string) => void;
}

export const FeedbackModal: React.FC<FeedbackModalProps> = ({
  isOpen,
  onClose,
  lastBlocked,
  onConfirmFalsePositive,
  onConfirmTruePositive
}) => {
  const [processingState, setProcessingState] = useState<'idle' | 'removing' | 'ingesting' | 'done'>('idle');
  const [statusMessage, setStatusMessage] = useState<string | null>(null);

  useEscapeKey(isOpen, onClose);

  if (!isOpen || !lastBlocked) return null;

  const handleFalsePositive = () => {
    setProcessingState('removing');
    setTimeout(() => {
      if (lastBlocked.embedding) {
        onConfirmFalsePositive(lastBlocked.embedding, lastBlocked.sourcePackage);
        setStatusMessage('Unlearned: Closest matching embedding removed from local VectorMemoryDatabase.');
      } else {
        setStatusMessage('Fast-path text rule: No visual embedding was stored in vector memory.');
      }
      setProcessingState('done');
    }, 400);
  };

  const handleTruePositive = () => {
    setProcessingState('ingesting');
    setTimeout(() => {
      if (lastBlocked.embedding) {
        onConfirmTruePositive(lastBlocked.embedding, lastBlocked.sourcePackage);
        setStatusMessage('Reinforced: 512-dim embedding ingested into local VectorMemoryDatabase.');
      } else {
        setStatusMessage('URL/Text rule verified: fast-path rule already enforces zero-latency block.');
      }
      setProcessingState('done');
    }, 400);
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/80 backdrop-blur-sm animate-in fade-in duration-150">
      <div 
        className="w-full max-w-lg bg-[#1c1917] border border-stone-700 rounded-2xl shadow-2xl overflow-hidden flex flex-col text-stone-100"
        role="dialog"
        aria-modal="true"
      >
        {/* Header */}
        <div className="flex items-center justify-between px-5 py-4 border-b border-stone-800 bg-[#141210]">
          <div className="flex items-center gap-2.5">
            <ShieldAlert className="w-5 h-5 text-red-500" />
            <div>
              <h3 className="text-base font-semibold text-white">Review Blocked Content Feedback</h3>
              <p className="text-xs text-stone-400">Calibrate on-device k-NN vector memory (Zero Cloud Egress)</p>
            </div>
          </div>
          <button 
            type="button"
            onClick={onClose}
            aria-label="Close Feedback Modal"
            className="p-1 text-stone-400 hover:text-white rounded-lg hover:bg-stone-800 transition-colors"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Content */}
        <div className="p-5 space-y-4">
          {/* Block Detail Box */}
          <div className="p-3.5 bg-[#141210] border border-stone-800 rounded-lg text-xs space-y-2">
            <div className="flex justify-between items-center text-stone-400 font-mono">
              <span>App: <strong className="text-stone-200">{lastBlocked.sourcePackage}</strong></span>
              <span>{new Date(lastBlocked.timestamp).toLocaleTimeString()}</span>
            </div>
            
            <div className="text-red-400 font-medium">
              Trigger: {lastBlocked.reason}
            </div>

            {lastBlocked.similarityScore && lastBlocked.similarityScore > 0 ? (
              <div className="flex items-center gap-1.5 text-amber-400 font-mono">
                <Database className="w-3.5 h-3.5" />
                <span>Vector Cosine Similarity: {(lastBlocked.similarityScore * 100).toFixed(1)}% (Threshold: 88%)</span>
              </div>
            ) : null}

            <div className="text-stone-400 truncate">
              Content: {lastBlocked.screenContentSummary}
            </div>
          </div>

          {statusMessage ? (
            <div className="p-3 bg-emerald-950/40 border border-emerald-600/40 rounded-lg text-xs text-emerald-300 flex items-start gap-2">
              <CheckCircle2 className="w-4 h-4 shrink-0 text-emerald-400 mt-0.5" />
              <span>{statusMessage}</span>
            </div>
          ) : (
            <p className="text-xs text-stone-300 leading-relaxed">
              Was this interception an error? Providing feedback directly fine-tunes your local vector memory 
              without any network transmission or model backpropagation.
            </p>
          )}

          {/* Action Choice Buttons */}
          {processingState !== 'done' ? (
            <div className="grid grid-cols-2 gap-3 pt-2">
              {/* Option 1: Not NSFW (False Positive) */}
              <button
                type="button"
                onClick={handleFalsePositive}
                disabled={processingState !== 'idle'}
                className="flex flex-col items-center justify-center p-3.5 bg-stone-800 hover:bg-stone-700/80 active:bg-stone-800 border border-stone-600 rounded-lg transition-all text-left group disabled:opacity-50"
              >
                <div className="flex items-center gap-1.5 font-semibold text-xs text-white group-hover:text-amber-300">
                  <CheckCircle2 className="w-4 h-4 text-emerald-400" />
                  <span>Not NSFW</span>
                </div>
                <span className="text-[11px] text-stone-400 mt-1 text-center">
                  False positive: remove closest matching vector from Room DB
                </span>
              </button>

              {/* Option 2: Definitely NSFW (True Positive) */}
              <button
                type="button"
                onClick={handleTruePositive}
                disabled={processingState !== 'idle'}
                className="flex flex-col items-center justify-center p-3.5 bg-red-950/60 hover:bg-red-900/60 active:bg-red-950 border border-red-700/70 rounded-lg transition-all text-left group disabled:opacity-50"
              >
                <div className="flex items-center gap-1.5 font-semibold text-xs text-white group-hover:text-red-300">
                  <AlertTriangle className="w-4 h-4 text-red-400" />
                  <span>Definitely NSFW</span>
                </div>
                <span className="text-[11px] text-red-200/80 mt-1 text-center">
                  True positive: ingest this frame&apos;s 512-dim embedding to reinforce
                </span>
              </button>
            </div>
          ) : (
            <div className="pt-2 flex justify-end">
              <button
                type="button"
                onClick={onClose}
                className="px-4 py-2 bg-amber-600 hover:bg-amber-500 text-xs font-semibold text-stone-950 rounded-lg transition-colors"
              >
                Done
              </button>
            </div>
          )}
        </div>

        {/* Footer info */}
        <div className="px-5 py-3 border-t border-stone-800 bg-[#141210] text-[11px] text-stone-400 flex items-center justify-between">
          <span>Module: :core-learning / VectorMemoryDatabase</span>
          <span>Zero Network Egress</span>
        </div>
      </div>
    </div>
  );
};
