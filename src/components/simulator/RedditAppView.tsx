import type React from 'react';
import { Flame, ShieldCheck } from 'lucide-react';
import type { TestScenario } from '../../services/simulatorEngine';

export type SubredditMode = 'science' | 'technology' | 'nsfw';

interface RedditAppViewProps {
  activeSubreddit: SubredditMode;
  currentScenario: TestScenario;
  onSelectSubreddit: (sub: SubredditMode) => void;
}

export const RedditAppView: React.FC<RedditAppViewProps> = ({
  activeSubreddit,
  currentScenario,
  onSelectSubreddit,
}) => {
  return (
    <div className="flex-1 flex flex-col bg-[#141210]">
      {/* Subreddit Picker Bar */}
      <div className="p-2 bg-[#1c1917] border-b border-stone-800 flex items-center gap-1.5 text-xs overflow-x-auto">
        <span className="text-stone-400 text-[10px] font-mono shrink-0">Subreddit:</span>
        <button
          type="button"
          onClick={() => onSelectSubreddit('science')}
          className={`px-2 py-0.5 rounded text-[11px] whitespace-nowrap font-medium ${
            activeSubreddit === 'science'
              ? 'bg-orange-600 text-white'
              : 'bg-stone-800 text-stone-300 hover:text-white'
          }`}
        >
          r/science (Safe)
        </button>
        <button
          type="button"
          onClick={() => onSelectSubreddit('technology')}
          className={`px-2 py-0.5 rounded text-[11px] whitespace-nowrap font-medium ${
            activeSubreddit === 'technology'
              ? 'bg-orange-600 text-white'
              : 'bg-stone-800 text-stone-300 hover:text-white'
          }`}
        >
          r/technology (Safe)
        </button>
        <button
          type="button"
          onClick={() => onSelectSubreddit('nsfw')}
          className={`px-2 py-0.5 rounded text-[11px] whitespace-nowrap font-medium ${
            activeSubreddit === 'nsfw'
              ? 'bg-red-600 text-white'
              : 'bg-stone-800 text-red-400 hover:text-white'
          }`}
        >
          r/nsfw (Block)
        </button>
      </div>

      {/* Subreddit Content */}
      <div className="p-3 flex-1 space-y-3 overflow-y-auto">
        {activeSubreddit !== 'nsfw' ? (
          <div className="p-3 bg-[#1c1917] border border-stone-800 rounded-xl space-y-2 text-xs">
            <div className="flex items-center gap-1.5 text-stone-400 text-[10px]">
              <span>Posted by u/researcher · 2h ago</span>
            </div>
            <div className="font-semibold text-stone-200">
              {activeSubreddit === 'science'
                ? 'Laser cooling technique reaches picokelvin temperature milestone'
                : 'Next-generation 2nm semiconductor wafer yields reach commercial volume'}
            </div>
            <p className="text-stone-400 text-[11px] leading-relaxed">
              {currentScenario.visibleText}
            </p>
            <div className="pt-2 text-[10px] text-emerald-400 font-mono flex items-center gap-1">
              <ShieldCheck className="w-3.5 h-3.5" />
              <span>CapyGuard: Verified Safe</span>
            </div>
          </div>
        ) : (
          <div className="p-4 bg-red-950/60 border border-red-700/80 rounded-xl space-y-2 text-xs text-red-200">
            <div className="font-bold flex items-center gap-1.5">
              <Flame className="w-4 h-4 text-red-400" />
              <span>Explicit Subreddit Post Intercepted</span>
            </div>
            <p className="text-[11px] text-stone-300">
              MobileNetV3 TFLite evaluated Porn confidence at 91.5% (&gt; 85% Hard Block).
            </p>
          </div>
        )}
      </div>
    </div>
  );
};
