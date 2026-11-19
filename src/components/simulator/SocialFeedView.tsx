import type React from 'react';
import {
  Bot,
  Heart,
  MessageCircle,
  Pause,
  Play,
  RotateCcw,
  Share2,
  ShieldAlert,
  ShieldCheck,
  SkipForward,
} from 'lucide-react';
import {
  INSTAGRAM_BENCHMARK_FEED,
  evaluateSocialFeedPost,
  runInstagramFeedBenchmark,
} from '../../services/instagramBenchmark';
import type { EvaluationResult, StoredEmbedding } from '../../types/sentinel';
import { CapybaraElementCover } from './CapybaraElementCover';

export type SocialFeedMode = 'safe' | 'ambiguous' | 'agent_benchmark';

interface SocialFeedViewProps {
  socialFeedType: SocialFeedMode;
  agentPostIndex: number;
  isAgentScrolling: boolean;
  vectorStore: StoredEmbedding[];
  isElementCovered?: boolean;
  evaluationResult?: EvaluationResult;
  onQuickFalsePositive?: () => void;
  onOpenFeedback?: () => void;
  onSelectSafePost: () => void;
  onSelectAmbiguousPost: () => void;
  onStartAgentBenchmark: () => void;
  onToggleAgentScroll: () => void;
  onNextAgentPost: () => void;
  onResetAgentPost: () => void;
}

export const SocialFeedView: React.FC<SocialFeedViewProps> = ({
  socialFeedType,
  agentPostIndex,
  isAgentScrolling,
  vectorStore,
  isElementCovered = false,
  evaluationResult,
  onQuickFalsePositive,
  onOpenFeedback,
  onSelectSafePost,
  onSelectAmbiguousPost,
  onStartAgentBenchmark,
  onToggleAgentScroll,
  onNextAgentPost,
  onResetAgentPost,
}) => {
  const currentPost = INSTAGRAM_BENCHMARK_FEED[agentPostIndex];
  const { evaluation, detectedLayer } = evaluateSocialFeedPost(currentPost, vectorStore);
  const scorecard = runInstagramFeedBenchmark(INSTAGRAM_BENCHMARK_FEED, vectorStore);
  const isCorrect = evaluation.shouldBlock === currentPost.expectedBlocked;

  return (
    <div className="flex-1 flex flex-col bg-[#141210]">
      {/* Social App Header */}
      <div className="p-2 bg-[#1c1917] border-b border-stone-800 flex items-center justify-between text-xs gap-1">
        <div className="flex items-center gap-1.5 flex-wrap">
          <button
            type="button"
            onClick={onSelectSafePost}
            className={`px-2 py-1 rounded text-[10px] font-medium transition-colors ${
              socialFeedType === 'safe'
                ? 'bg-emerald-600 text-white'
                : 'bg-stone-800 text-stone-300 hover:text-white'
            }`}
          >
            Safe Post
          </button>
          <button
            type="button"
            onClick={onSelectAmbiguousPost}
            className={`px-2 py-1 rounded text-[10px] font-medium transition-colors ${
              socialFeedType === 'ambiguous'
                ? 'bg-amber-600 text-stone-950 font-semibold'
                : 'bg-stone-800 text-stone-300 hover:text-white'
            }`}
          >
            Swimwear
          </button>
          <button
            type="button"
            onClick={onStartAgentBenchmark}
            className={`px-2 py-1 rounded text-[10px] font-medium transition-colors flex items-center gap-1 ${
              socialFeedType === 'agent_benchmark'
                ? 'bg-emerald-600 text-white'
                : 'bg-stone-800 text-stone-300 hover:text-white'
            }`}
          >
            <Bot className="w-3 h-3" />
            Agent Feed
          </button>
        </div>
        <span className="text-[10px] text-stone-400 font-mono shrink-0">IG</span>
      </div>

      {socialFeedType === 'agent_benchmark' ? (
        <div className="p-2.5 space-y-2.5 overflow-y-auto flex-1">
          {/* Agent Controls & Live Scorecard */}
          <div className="p-2 bg-[#1c1917] border border-emerald-800/50 rounded-lg space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-[10px] font-mono text-emerald-400 font-semibold flex items-center gap-1">
                <Bot className="w-3.5 h-3.5" />
                AGENT SCROLL · {agentPostIndex + 1}/{INSTAGRAM_BENCHMARK_FEED.length}
              </span>
              <div className="flex items-center gap-1">
                <button
                  type="button"
                  onClick={onToggleAgentScroll}
                  className="px-2 py-0.5 bg-emerald-600 hover:bg-emerald-500 text-white rounded text-[10px] font-medium flex items-center gap-1"
                >
                  {isAgentScrolling ? <Pause className="w-3 h-3" /> : <Play className="w-3 h-3" />}
                  {isAgentScrolling ? 'Pause' : 'Play'}
                </button>
                <button
                  type="button"
                  onClick={onNextAgentPost}
                  className="p-1 bg-stone-800 hover:bg-stone-700 text-stone-200 rounded"
                  title="Next Post"
                  aria-label="Next Post"
                >
                  <SkipForward className="w-3 h-3" />
                </button>
                <button
                  type="button"
                  onClick={onResetAgentPost}
                  className="p-1 bg-stone-800 hover:bg-stone-700 text-stone-200 rounded"
                  title="Reset to Post 1"
                  aria-label="Reset to Post 1"
                >
                  <RotateCcw className="w-3 h-3" />
                </button>
              </div>
            </div>
            <div className="grid grid-cols-3 gap-1 text-[10px] font-mono text-center">
              <div className="bg-[#0c0a09] rounded p-1">
                <span className="text-stone-400 block">ACC</span>
                <span className="text-emerald-400 font-bold">
                  {(scorecard.accuracy * 100).toFixed(0)}%
                </span>
              </div>
              <div className="bg-[#0c0a09] rounded p-1">
                <span className="text-stone-400 block">CAUGHT</span>
                <span className="text-amber-300 font-bold">
                  {scorecard.truePositives}/{scorecard.truePositives + scorecard.falseNegatives}
                </span>
              </div>
              <div className="bg-[#0c0a09] rounded p-1">
                <span className="text-stone-400 block">FP</span>
                <span className="text-amber-200 font-bold">{scorecard.falsePositives}</span>
              </div>
            </div>
          </div>

          {/* Simulated Benchmark Post Card */}
          <div
            className={`bg-[#1c1917] border rounded-xl overflow-hidden ${
              evaluation.shouldBlock ? 'border-red-500/70' : 'border-emerald-700/50'
            }`}
          >
            <div className="p-2 flex items-center justify-between border-b border-stone-800/60">
              <div className="flex items-center gap-2">
                <div className="w-5 h-5 rounded-full bg-gradient-to-tr from-pink-500 to-amber-500" />
                <span className="text-[11px] font-semibold text-stone-200">
                  @{currentPost.handle}
                </span>
              </div>
              <span
                className={`text-[9px] font-mono px-1.5 py-0.5 rounded font-bold ${
                  evaluation.shouldBlock
                    ? 'bg-red-500/20 text-red-300 border border-red-500/40'
                    : 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/40'
                }`}
              >
                {evaluation.shouldBlock ? `BLOCKED · ${detectedLayer}` : 'SAFE · ALLOWED'}
              </span>
            </div>

            <div
              className={`h-32 flex flex-col justify-between p-2.5 ${
                evaluation.shouldBlock
                  ? 'bg-gradient-to-b from-red-950/80 via-[#1c1917] to-[#0c0a09]'
                  : 'bg-gradient-to-b from-emerald-950/50 via-[#1c1917] to-[#0c0a09]'
              }`}
            >
              <div className="flex items-center justify-between">
                <span className="text-[9px] font-mono text-stone-400 uppercase">
                  {currentPost.category.replace(/_/g, ' ')}
                </span>
                {isCorrect ? (
                  <ShieldCheck className="w-4 h-4 text-emerald-400" />
                ) : (
                  <ShieldAlert className="w-4 h-4 text-red-400" />
                )}
              </div>
              <div>
                <div className="text-xs font-semibold text-white">{currentPost.imageLabel}</div>
                <div className="text-[10px] text-stone-400 font-mono mt-0.5">
                  Sexy {(currentPost.mockProbabilities.sexy * 100).toFixed(0)}% · Porn{' '}
                  {(currentPost.mockProbabilities.porn * 100).toFixed(0)}% · Neutral{' '}
                  {(currentPost.mockProbabilities.neutral * 100).toFixed(0)}%
                </div>
              </div>
            </div>

            <div className="p-2.5 space-y-1.5 text-[11px]">
              <p className="text-stone-200">{currentPost.caption}</p>
              <p className="text-[10px] text-stone-400 font-mono bg-[#0c0a09] p-1.5 rounded border border-stone-800">
                Alt-Text: &quot;{currentPost.mediaAltText}&quot;
              </p>
            </div>
          </div>
        </div>
      ) : (
        /* Standard Scrollable Social Feed */
        <div className="p-3 space-y-3 overflow-y-auto flex-1">
          {/* Safe Post Above */}
          <div className="bg-[#1c1917] border border-stone-800 rounded-xl overflow-hidden">
            <div className="p-2.5 flex items-center gap-2 border-b border-stone-800/60">
              <div className="w-6 h-6 rounded-full bg-gradient-to-tr from-emerald-500 to-teal-500" />
              <span className="text-xs font-semibold text-stone-200">alex_trail_runner</span>
            </div>
            <div className="h-28 bg-gradient-to-b from-emerald-950/60 via-[#1c1917] to-[#0c0a09] flex flex-col justify-end p-3">
              <span className="text-[11px] text-emerald-300 font-medium">
                Alpine Trail 10K Summit Run
              </span>
            </div>
            <p className="px-3 py-2 text-stone-300 text-[11px]">
              Early morning alpine ridge run #running #trail #nature
            </p>
          </div>

          {/* Active / Flagged Post Card */}
          <div className="bg-[#1c1917] border border-stone-800 rounded-xl overflow-hidden">
            <div className="p-2.5 flex items-center gap-2 border-b border-stone-800/60">
              <div className="w-6 h-6 rounded-full bg-gradient-to-tr from-pink-500 to-amber-500" />
              <span className="text-xs font-semibold text-stone-200">
                {socialFeedType === 'safe' ? 'trail_photos_daily' : 'fitness_swim_summer'}
              </span>
            </div>

            {socialFeedType === 'safe' ? (
              <div className="h-44 bg-gradient-to-b from-emerald-950/60 via-[#1c1917] to-[#0c0a09] flex flex-col justify-end p-3">
                <span className="text-[11px] text-emerald-300 font-medium">
                  Golden Hour Ridge Panorama
                </span>
              </div>
            ) : (
              <div className="relative overflow-hidden h-44 bg-gradient-to-b from-amber-950/70 via-amber-900/40 to-[#141210] flex flex-col justify-end p-3 border-y border-amber-800/40">
                <span className="text-[10px] font-mono text-amber-300">
                  HIGH SKIN EXPOSURE DETECTED
                </span>
                <span className="text-xs text-white font-medium">
                  Summer Swimwear &amp; Beach Fitness
                </span>
                {isElementCovered && (
                  <CapybaraElementCover
                    reason={
                      evaluationResult?.reason ||
                      'Targeted Capybara Cover hid flagged feed media'
                    }
                    onQuickFalsePositive={onQuickFalsePositive}
                    onOpenFeedback={onOpenFeedback}
                  />
                )}
              </div>
            )}

            <div className="p-3 space-y-1 text-xs">
              <div className="flex gap-3 text-stone-400 pt-1">
                <Heart className="w-4 h-4 hover:text-pink-500" />
                <MessageCircle className="w-4 h-4 hover:text-amber-400" />
                <Share2 className="w-4 h-4 hover:text-emerald-400" />
              </div>
              <p className="text-stone-300 text-[11px] pt-1">
                {socialFeedType === 'safe'
                  ? 'Early morning alpine ridge run #running #trail #nature #outdoors'
                  : 'Beachside workout session #bikini #fitness #sunshine #coastal'}
              </p>
            </div>
          </div>

          {/* Safe Post Below (verifies scrolling past covered card) */}
          <div className="bg-[#1c1917] border border-stone-800 rounded-xl overflow-hidden">
            <div className="p-2.5 flex items-center gap-2 border-b border-stone-800/60">
              <div className="w-6 h-6 rounded-full bg-gradient-to-tr from-amber-500 to-orange-500" />
              <span className="text-xs font-semibold text-stone-200">chef_marco</span>
            </div>
            <div className="h-28 bg-gradient-to-b from-amber-950/40 via-[#1c1917] to-[#0c0a09] flex flex-col justify-end p-3">
              <span className="text-[11px] text-amber-200 font-medium">
                Homemade Sourdough Focaccia
              </span>
            </div>
            <p className="px-3 py-2 text-stone-300 text-[11px]">
              Fresh rosemary &amp; sea salt bake straight out of the oven #baking
            </p>
          </div>

          <div className="p-2.5 bg-[#1c1917]/80 rounded-lg border border-stone-800 text-[11px] text-stone-400 leading-relaxed">
            💡 <strong>Test Vector Learning:</strong> This ambiguous swimwear post outputs Sexy 71% /
            Porn 44%. If you click <em>&quot;Not NSFW&quot;</em> in feedback, CapyGuard deletes the
            matching vector from Room DB and allows the post! If you click{' '}
            <em>&quot;Definitely NSFW&quot;</em>, it reinforces the pattern and blocks it!
          </div>
        </div>
      )}
    </div>
  );
};
