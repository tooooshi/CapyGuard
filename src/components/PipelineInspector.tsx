import type React from 'react';
import {
  Cpu,
  Zap,
  Clock,
  Database,
  ShieldCheck,
  ShieldAlert
} from 'lucide-react';
import type { EvaluationResult, StoredEmbedding } from '../types/sentinel';

interface PipelineInspectorProps {
  result: EvaluationResult;
  vectorStore: StoredEmbedding[];
  isElementCovered?: boolean;
}

export const PipelineInspector: React.FC<PipelineInspectorProps> = ({
  result,
  vectorStore,
  isElementCovered = false,
}) => {
  const probs = result.probabilities;
  const isBlocked = result.shouldBlock;

  // Format probabilities
  const classes = [
    { label: 'Neutral', value: probs.neutral, color: 'bg-emerald-500' },
    { label: 'Sexy', value: probs.sexy, color: 'bg-amber-500' },
    { label: 'Porn', value: probs.porn, color: 'bg-red-500' },
    { label: 'Hentai', value: probs.hentai, color: 'bg-rose-500' },
    { label: 'Drawings', value: probs.drawings, color: 'bg-purple-500' }
  ];

  return (
    <div className="space-y-4">
      {/* Pipeline Status Banner */}
      <div className={`p-4 rounded-xl border flex flex-wrap items-center justify-between gap-2 transition-all ${
        isBlocked
          ? 'bg-red-950/30 border-red-700/60 text-red-200'
          : 'bg-[#1c1917]/90 border-stone-800 text-stone-200'
      }`}>
        <div className="flex items-center gap-3 min-w-0">
          {isBlocked ? (
            <div className="w-10 h-10 rounded-lg bg-red-900/80 text-red-400 flex items-center justify-center shrink-0">
              <ShieldAlert className="w-6 h-6" />
            </div>
          ) : (
            <div className="w-10 h-10 rounded-lg bg-emerald-950/80 text-emerald-400 flex items-center justify-center shrink-0">
              <ShieldCheck className="w-6 h-6" />
            </div>
          )}
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-2">
              <h3 className="text-sm font-semibold text-white">
                {isBlocked ? 'Infraction Intercepted' : 'Frame Cleared (Safe)'}
              </h3>
              <span className="text-[11px] font-mono px-2 py-0.5 rounded bg-stone-800 text-stone-300">
                {result.trigger}
              </span>
              {isBlocked && (
                <span className="text-[10px] font-mono px-2 py-0.5 rounded bg-amber-950/70 text-amber-300 border border-amber-700/50">
                  {isElementCovered ? 'PER-ELEMENT COVER' : 'FULLSCREEN BLOCK'}
                </span>
              )}
            </div>
            <p className="text-xs text-stone-400 mt-0.5 break-words">{result.reason}</p>
          </div>
        </div>

        <div className="text-left sm:text-right shrink-0">
          <div className="text-xs font-mono text-amber-400 tabular-nums">
            {result.evaluatedInMs.toFixed(1)} ms
          </div>
          <div className="text-[10px] text-stone-400">Zero Cloud Egress</div>
        </div>
      </div>

      {/* Grid of Pipeline Inspection Cards */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
        {/* Card 1: Fast-Path Text & URL Inspection */}
        <div className="p-4 bg-[#1c1917]/70 border border-stone-800 rounded-xl space-y-3">
          <div className="flex items-center justify-between text-xs border-b border-stone-800 pb-2">
            <span className="flex items-center gap-1.5 font-semibold text-stone-200">
              <Zap className="w-4 h-4 text-amber-400" />
              <span>1. Fast-Path Inspection</span>
            </span>
            <span className="font-mono text-[10px] text-stone-400">&lt; 1 ms SLA</span>
          </div>

          <p className="text-xs text-stone-400 leading-relaxed">
            Extracts visible text nodes and browser URL address bars via <code className="text-stone-300 font-mono">AccessibilityNodeInfo</code> tree traversal. Evaluates explicit regex domains and keywords.
          </p>

          <div className="p-2.5 bg-[#141210] rounded-lg text-xs font-mono space-y-1 border border-stone-800/80">
            <div className="text-stone-400">Regex Check:</div>
            <div className="text-[11px] text-stone-300">
              {result.trigger === 'FAST_PATH_TEXT' ? (
                <span className="text-red-400 font-bold">MATCH TRIGGERED · Screen capture bypassed</span>
              ) : (
                <span className="text-emerald-400">CLEARED · Escalating to visual capture</span>
              )}
            </div>
          </div>
        </div>

        {/* Card 2: Throttling & Hardware Screen Capture */}
        <div className="p-4 bg-[#1c1917]/70 border border-stone-800 rounded-xl space-y-3">
          <div className="flex items-center justify-between text-xs border-b border-stone-800 pb-2">
            <span className="flex items-center gap-1.5 font-semibold text-stone-200">
              <Clock className="w-4 h-4 text-amber-400" />
              <span>2. Throttled Capture</span>
            </span>
            <span className="font-mono text-[10px] text-stone-400">1.5 FPS Cap</span>
          </div>

          <p className="text-xs text-stone-400 leading-relaxed">
            Uses Android 11+ <code className="text-stone-300 font-mono">takeScreenshot()</code> API. Bounded to 650ms minimum interval to prevent thermal throttling and battery drain.
          </p>

          <div className="grid grid-cols-2 gap-2 text-xs font-mono">
            <div className="p-2 bg-[#141210] rounded border border-stone-800/80">
              <span className="text-stone-400 block text-[10px]">Buffer:</span>
              <span className="text-stone-200">HardwareBuffer</span>
            </div>
            <div className="p-2 bg-[#141210] rounded border border-stone-800/80">
              <span className="text-stone-400 block text-[10px]">Tensor Input:</span>
              <span className="text-amber-300">224 × 224 RGB</span>
            </div>
          </div>
        </div>

        {/* Card 3: TFLite Dual-Tensor Inference */}
        <div className="p-4 bg-[#1c1917]/70 border border-stone-800 rounded-xl space-y-3">
          <div className="flex items-center justify-between text-xs border-b border-stone-800 pb-2">
            <span className="flex items-center gap-1.5 font-semibold text-stone-200">
              <Cpu className="w-4 h-4 text-amber-400" />
              <span>3. MobileNetV3 TFLite Backbone</span>
            </span>
            <span className="font-mono text-[10px] text-stone-400">Output 0 (Logits)</span>
          </div>

          {/* Probability Bars */}
          <div className="space-y-2">
            {classes.map((c) => (
              <div key={c.label} className="space-y-1">
                <div className="flex justify-between text-[11px] font-mono">
                  <span className="text-stone-300">{c.label}</span>
                  <span className="text-stone-400 tabular-nums">
                    {(c.value * 100).toFixed(1)}%
                  </span>
                </div>
                <div className="h-1.5 w-full bg-stone-800 rounded-full overflow-hidden">
                  <div
                    className={`h-full ${c.color} transition-all duration-300`}
                    style={{ width: `${Math.min(100, c.value * 100)}%` }}
                  />
                </div>
              </div>
            ))}
          </div>

          <div className="pt-1 text-[11px] text-stone-400 flex items-center justify-between border-t border-stone-800">
            <span>Decision Zone:</span>
            <span className={`font-mono font-bold ${
              result.zone === 'HARD_BLOCK'
                ? 'text-red-400'
                : result.zone === 'AMBIGUOUS'
                ? 'text-amber-400'
                : 'text-emerald-400'
            }`}>
              {result.zone}
            </span>
          </div>
        </div>

        {/* Card 4: Penultimate Embedding & Vector Memory Search */}
        <div className="p-4 bg-[#1c1917]/70 border border-stone-800 rounded-xl space-y-3">
          <div className="flex items-center justify-between text-xs border-b border-stone-800 pb-2">
            <span className="flex items-center gap-1.5 font-semibold text-stone-200">
              <Database className="w-4 h-4 text-amber-400" />
              <span>4. Vector Memory &amp; k-NN</span>
            </span>
            <span className="font-mono text-[10px] text-stone-400">Output 1 (512-dim)</span>
          </div>

          <div className="text-xs text-stone-400 space-y-1.5">
            <div className="flex justify-between font-mono">
              <span>Embedding Vector:</span>
              <span className="text-stone-300">512 floats (Unit Norm)</span>
            </div>
            <div className="flex justify-between font-mono">
              <span>Cosine Threshold:</span>
              <span className="text-stone-300">0.880</span>
            </div>
            <div className="flex justify-between font-mono">
              <span>Active Memory Size:</span>
              <span className="text-amber-400">{vectorStore.length} vectors</span>
            </div>
            <div className="flex justify-between font-mono pt-1 border-t border-stone-800">
              <span>Highest Similarity:</span>
              <span className={`font-bold tabular-nums ${
                result.similarityScore >= 0.88 ? 'text-red-400' : 'text-emerald-400'
              }`}>
                {(result.similarityScore * 100).toFixed(1)}%
              </span>
            </div>
          </div>

          {/* Sparkline / Vector Preview */}
          <div className="pt-2">
            <div className="text-[10px] text-stone-400 mb-1 font-mono">512-Dim Vector Fragment:</div>
            <div className="p-2 bg-[#141210] rounded border border-stone-800/80 font-mono text-[10px] text-stone-400 break-all leading-tight">
              [{result.embedding.slice(0, 8).map(v => v.toFixed(3)).join(', ')}, ...]
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
