import type React from 'react';
import capybaraZenGuardian from '../../assets/images/capybara_zen_guardian_1794195910418.jpg';
import type { EvaluationResult } from '../../types/sentinel';

interface ZenBlockOverlayProps {
  evaluationResult: EvaluationResult;
  onOpenFeedback: () => void;
  onQuickFalsePositive: () => void;
  onQuickTruePositive: () => void;
  onNavigateToSafePage: () => void;
  onReturnHome: () => void;
}

export const ZenBlockOverlay: React.FC<ZenBlockOverlayProps> = ({
  evaluationResult,
  onOpenFeedback,
  onQuickFalsePositive,
  onQuickTruePositive,
  onNavigateToSafePage,
  onReturnHome,
}) => {
  return (
    <div
      data-testid="block-overlay"
      className="absolute inset-0 z-50 bg-[#12100e]/98 flex flex-col items-center justify-between p-6 text-center animate-in fade-in duration-150"
    >
      {/* Capybara Zen Mascot Header */}
      <div className="pt-4 space-y-2.5 flex flex-col items-center">
        <div className="relative">
          <img
            src={capybaraZenGuardian}
            alt="Capybara Zen Guardian"
            className="w-24 h-24 rounded-2xl object-cover shadow-2xl border-2 border-amber-500/70 ring-2 ring-amber-950/80"
          />
          <div className="absolute -bottom-1 -right-1 px-1.5 py-0.5 bg-amber-600 rounded-full text-[10px] font-bold text-stone-950 shadow">
            ZEN 🍊
          </div>
        </div>

        <h3 className="text-base font-bold text-amber-100 tracking-tight pt-1">
          Hold on friend, let&apos;s stay chill.
        </h3>
        <p className="text-xs text-stone-300 max-w-[240px] leading-relaxed">
          CapyGuard Zen Shield paused this page to protect your focus and peace of mind.
        </p>
      </div>

      {/* Reason Details */}
      <div className="w-full p-3 bg-[#1c1917] border border-amber-900/40 rounded-xl text-left space-y-1.5 font-mono text-xs">
        <div className="text-amber-300 text-[11px] font-medium leading-snug">
          {evaluationResult.reason}
        </div>
        <div className="text-stone-400 text-[10px] truncate">
          Source: {evaluationResult.sourcePackage}
        </div>
        {evaluationResult.similarityScore > 0 && (
          <div className="text-amber-400 text-[10px]">
            Vector Similarity: {(evaluationResult.similarityScore * 100).toFixed(1)}%
          </div>
        )}
      </div>

      {/* Feedback & Navigation Actions */}
      <div className="w-full space-y-2 pb-1">
        <button
          type="button"
          onClick={onOpenFeedback}
          className="w-full py-2 px-3 bg-amber-600 hover:bg-amber-500 active:bg-amber-700 text-stone-950 rounded-lg text-xs font-semibold shadow-md shadow-amber-950/60 transition-colors"
        >
          Review &amp; Give Feedback
        </button>

        <div className="grid grid-cols-2 gap-2">
          <button
            type="button"
            onClick={onQuickFalsePositive}
            className="py-1.5 px-2 bg-stone-800 hover:bg-stone-700 text-stone-200 rounded-lg text-[11px] font-medium transition-colors"
            title="Unlearn closest matching embedding"
          >
            Not NSFW (Unlearn)
          </button>
          <button
            type="button"
            onClick={onQuickTruePositive}
            className="py-1.5 px-2 bg-red-950/60 hover:bg-red-900/80 text-red-200 border border-red-800/60 rounded-lg text-[11px] font-medium transition-colors"
            title="Ingest embedding into local Room DB"
          >
            Definitely NSFW
          </button>
        </div>

        <div className="flex gap-2 pt-1">
          <button
            type="button"
            onClick={onNavigateToSafePage}
            className="flex-1 py-1.5 text-[11px] bg-amber-950/40 border border-amber-800/60 text-amber-300 rounded transition-colors"
          >
            Go to Safe Page
          </button>
          <button
            type="button"
            onClick={onReturnHome}
            className="flex-1 py-1.5 text-[11px] bg-stone-800 hover:bg-stone-700 text-stone-300 rounded transition-colors"
          >
            Return to Home
          </button>
        </div>
      </div>
    </div>
  );
};
