import type React from 'react';
import capybaraZenGuardian from '../../assets/images/capybara_zen_guardian_1794195910418.jpg';

interface CapybaraElementCoverProps {
  reason: string;
  onQuickFalsePositive?: () => void;
  onOpenFeedback?: () => void;
}

export const CapybaraElementCover: React.FC<CapybaraElementCoverProps> = ({
  reason,
  onQuickFalsePositive,
  onOpenFeedback,
}) => {
  return (
    <div
      data-testid="element-cover"
      className="absolute inset-0 z-20 bg-[#141210]/95 backdrop-blur-sm flex flex-col items-center justify-between p-2.5 text-center border border-amber-500/50 rounded-lg touch-pan-y"
    >
      <div className="flex items-center gap-1.5 px-2 py-0.5 rounded-full bg-amber-500/20 border border-amber-500/40 text-[10px] font-mono font-semibold text-amber-200">
        <span>CapyGuard Covered</span>
      </div>

      <div className="flex flex-col items-center gap-1.5 my-1">
        <img
          src={capybaraZenGuardian}
          alt="Capybara Zen Guardian"
          className="w-14 h-14 rounded-xl object-cover border border-amber-500/60 shadow-lg"
        />
        <p className="text-[10px] text-stone-300 leading-tight line-clamp-2 max-w-[210px]">
          {reason}
        </p>
      </div>

      <div className="flex items-center gap-1.5 w-full justify-center">
        {onQuickFalsePositive && (
          <button
            type="button"
            onClick={onQuickFalsePositive}
            className="px-2 py-1 bg-stone-800 hover:bg-stone-700 text-stone-200 rounded text-[10px] font-medium transition-colors"
          >
            Not NSFW
          </button>
        )}
        {onOpenFeedback && (
          <button
            type="button"
            onClick={onOpenFeedback}
            className="px-2 py-1 bg-amber-600 hover:bg-amber-500 text-stone-950 rounded text-[10px] font-semibold transition-colors"
          >
            Feedback
          </button>
        )}
      </div>
    </div>
  );
};
