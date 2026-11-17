import { describe, expect, it } from 'vitest';
import parityFixture from '../../../fixtures/decision-parity.json';
import { evaluateSimulatorFrame, PRESET_SCENARIOS } from '../simulatorEngine';
import { generateSeededEmbedding } from '../vectorMath';

describe('Decision pipeline parity fixture', () => {
  it('keeps PRESET_SCENARIOS in sync with canonical fixture scenarios', () => {
    for (const [scenarioId, fixtureScenario] of Object.entries(parityFixture.scenarios)) {
      const preset = PRESET_SCENARIOS.find((s) => s.id === scenarioId);
      expect(preset).toBeDefined();
      if (!preset) continue;
      expect(preset.appPackage).toBe(fixtureScenario.appPackage);
      expect(preset.url).toBe(fixtureScenario.url);
      expect(preset.visibleText).toBe(fixtureScenario.visibleText);
      expect(preset.mockProbabilities).toEqual(fixtureScenario.mockProbabilities);
      expect(preset.embeddingClusterKey).toBe(fixtureScenario.embeddingClusterKey);
    }
  });

  for (const testCase of parityFixture.cases) {
    it(`matches expected decision for "${testCase.id}"`, () => {
      const scenario = PRESET_SCENARIOS.find((s) => s.id === testCase.scenarioId);
      expect(scenario).toBeDefined();
      if (!scenario) return;

      const text = testCase.overrideText ?? scenario.visibleText;
      const candidateVector = generateSeededEmbedding(scenario.embeddingClusterKey, 0);
      const vectorStore = testCase.useMatchingFeedbackVector
        ? [
            {
              id: 9001,
              label: `Parity fixture: ${testCase.id}`,
              category: 'explicit_feedback' as const,
              timestamp: 1_700_000_000_000,
              vector: candidateVector,
              sourcePackage: scenario.appPackage,
              samplePreview: scenario.title,
            },
          ]
        : [];

      const result = evaluateSimulatorFrame(scenario, text, vectorStore, candidateVector);

      expect(result.shouldBlock).toBe(testCase.expected.shouldBlock);
      expect(result.zone).toBe(testCase.expected.zone);
      expect(result.trigger).toBe(testCase.expected.trigger);
    });
  }
});
