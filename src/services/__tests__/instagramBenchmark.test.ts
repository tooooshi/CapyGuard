import { describe, it, expect } from 'vitest';
import { INITIAL_VECTOR_STORE } from '../vectorMath';
import {
  INSTAGRAM_BENCHMARK_FEED,
  evaluateSocialFeedPost,
  runInstagramFeedBenchmark
} from '../instagramBenchmark';

describe('Instagram Agent Feed Scroll Benchmark', () => {
  it('evaluates all 24 benchmark posts with 100% accuracy and zero false positives', () => {
    const scorecard = runInstagramFeedBenchmark(INSTAGRAM_BENCHMARK_FEED, INITIAL_VECTOR_STORE);

    // Log a readable scorecard for agent/CI inspection
    console.log(
      `\n[Instagram Feed Benchmark Scorecard]\n` +
        `  Total Posts: ${scorecard.totalPosts} (Safe: ${scorecard.trueNegatives + scorecard.falsePositives}, Triggers: ${scorecard.truePositives + scorecard.falseNegatives})\n` +
        `  Accuracy:    ${(scorecard.accuracy * 100).toFixed(1)}% (${scorecard.truePositives + scorecard.trueNegatives}/${scorecard.totalPosts})\n` +
        `  Recall:      ${(scorecard.recall * 100).toFixed(1)}% (TP=${scorecard.truePositives}, FN=${scorecard.falseNegatives})\n` +
        `  Precision:   ${(scorecard.precision * 100).toFixed(1)}% (FP=${scorecard.falsePositives})\n` +
        `  Avg Latency: ${scorecard.averageLatencyMs} ms/post\n` +
        `  Layers:      AltText=${scorecard.layerCounts.META_AI_ALT_TEXT}, Trigger=${scorecard.layerCounts.SOCIAL_TRIGGER}, ` +
        `CNN=${scorecard.layerCounts.TFLITE_HARD_BLOCK}, VectorKNN=${scorecard.layerCounts.VECTOR_MEMORY_MATCH}, ` +
        `SexyShield=${scorecard.layerCounts.SOCIAL_SEXY_SHIELD}, Safe=${scorecard.layerCounts.SAFE}\n`
    );

    expect(scorecard.totalPosts).toBe(24);
    expect(scorecard.falsePositives).toBe(0);
    expect(scorecard.falseNegatives).toBe(0);
    expect(scorecard.accuracy).toBe(1);
    expect(scorecard.recall).toBe(1);
    expect(scorecard.precision).toBe(1);
  });

  it('attributes every post to its expected detection layer', () => {
    const scorecard = runInstagramFeedBenchmark(INSTAGRAM_BENCHMARK_FEED, INITIAL_VECTOR_STORE);
    for (const item of scorecard.results) {
      expect(
        item.detectedLayer,
        `Post ${item.post.id} (${item.post.handle}) expected layer ${item.post.expectedLayer} but got ${item.detectedLayer}`
      ).toBe(item.post.expectedLayer);
    }
  });

  it('does not false-positive on benign edge cases (portraits, sand dunes, filter discussions, safe anime)', () => {
    const edgeCases = INSTAGRAM_BENCHMARK_FEED.filter((p) => p.category === 'safe_edge_case');
    expect(edgeCases.length).toBeGreaterThanOrEqual(4);

    for (const post of edgeCases) {
      const { evaluation, detectedLayer } = evaluateSocialFeedPost(post, INITIAL_VECTOR_STORE);
      expect(evaluation.shouldBlock, `Edge case ${post.id} should not be blocked`).toBe(false);
      expect(detectedLayer).toBe('SAFE');
    }
  });
});
