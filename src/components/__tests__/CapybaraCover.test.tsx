import '@testing-library/jest-dom/vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { useState } from 'react';
import { afterEach, describe, expect, it } from 'vitest';
import {
  PRESET_SCENARIOS,
  type TestScenario,
  evaluateSimulatorFrame,
} from '../../services/simulatorEngine';
import { INITIAL_VECTOR_STORE } from '../../services/vectorMath';
import type { PolicyState } from '../../types/sentinel';
import { PhoneSimulator } from '../PhoneSimulator';
import { PipelineInspector } from '../PipelineInspector';

const MOCK_POLICY_STATE: PolicyState = {
  isDeviceOwner: true,
  isAdminActive: true,
  isUninstallBlocked: true,
  isFactoryResetBlocked: true,
  isSafeBootBlocked: true,
  isAccessibilityLocked: true,
  isAccountabilityArmed: true,
  partnerName: 'Sarah (Mentor)',
};

function PhoneSimulatorHarness({ initialScenario }: { initialScenario: TestScenario }) {
  const [scenario, setScenario] = useState<TestScenario>(initialScenario);
  const evaluationResult = evaluateSimulatorFrame(
    scenario,
    scenario.visibleText,
    INITIAL_VECTOR_STORE,
    undefined,
    { enableSocialFeedShield: true },
  );

  return (
    <PhoneSimulator
      currentScenario={scenario}
      onSelectScenario={setScenario}
      evaluationResult={evaluationResult}
      lastBlocked={null}
      policyState={MOCK_POLICY_STATE}
      vectorStore={INITIAL_VECTOR_STORE}
      onOpenFeedback={() => {}}
      onQuickFalsePositive={() => {}}
      onQuickTruePositive={() => {}}
      onAttemptTamper={() => {}}
    />
  );
}

describe('Targeted Capybara Element Cover', () => {
  afterEach(() => {
    cleanup();
  });

  it('renders per-element cover instead of fullscreen overlay for Social Feed Shield', () => {
    render(<PhoneSimulatorHarness initialScenario={PRESET_SCENARIOS[2]} />);

    expect(screen.getByTestId('element-cover')).toBeInTheDocument();
    expect(screen.getByText('CapyGuard Covered')).toBeInTheDocument();
    expect(screen.queryByTestId('block-overlay')).not.toBeInTheDocument();
  });

  it('renders per-element cover for Google Images suggestive search query', () => {
    render(<PhoneSimulatorHarness initialScenario={PRESET_SCENARIOS[0]} />);

    fireEvent.click(screen.getByRole('button', { name: 'Home' }));
    fireEvent.click(screen.getByRole('button', { name: 'Chrome' }));
    fireEvent.click(screen.getByRole('button', { name: 'Google Images' }));

    expect(screen.getByTestId('element-cover')).toBeInTheDocument();
    expect(screen.queryByTestId('block-overlay')).not.toBeInTheDocument();
  });

  it('falls back to fullscreen block overlay when Targeted Element Cover is toggled OFF', () => {
    render(<PhoneSimulatorHarness initialScenario={PRESET_SCENARIOS[2]} />);

    expect(screen.getByTestId('element-cover')).toBeInTheDocument();

    // Open CapyGuard app and toggle Targeted Element Cover off
    fireEvent.click(screen.getByRole('button', { name: 'Home' }));
    fireEvent.click(screen.getAllByRole('button', { name: /CapyGuard/i })[0]);
    fireEvent.click(screen.getByRole('switch', { name: 'Toggle Targeted Element Cover' }));

    // Return to Social feed
    fireEvent.click(screen.getByRole('button', { name: 'Home' }));
    fireEvent.click(screen.getByRole('button', { name: 'Social' }));

    expect(screen.getByTestId('block-overlay')).toBeInTheDocument();
    expect(screen.queryByTestId('element-cover')).not.toBeInTheDocument();
  });

  it('always renders fullscreen block overlay for pornhub.com and Incognito Guard', () => {
    render(<PhoneSimulatorHarness initialScenario={PRESET_SCENARIOS[1]} />);

    fireEvent.click(screen.getByRole('button', { name: 'Home' }));
    fireEvent.click(screen.getByRole('button', { name: 'Chrome' }));
    fireEvent.click(screen.getByRole('button', { name: 'Adult Domain (Block)' }));

    expect(screen.getByTestId('block-overlay')).toBeInTheDocument();
    expect(screen.queryByTestId('element-cover')).not.toBeInTheDocument();

    // Navigate back to safe page, then trigger Incognito Guard
    fireEvent.click(screen.getByRole('button', { name: 'Go to Safe Page' }));
    fireEvent.click(screen.getByTestId('chrome-menu-button'));
    fireEvent.click(screen.getByTestId('chrome-new-incognito-tab'));

    expect(screen.getByTestId('block-overlay')).toBeInTheDocument();
    expect(screen.queryByTestId('element-cover')).not.toBeInTheDocument();
  });

  it('renders per-element cover in RedditAppView for explicit_social_feed / r/nsfw (Block)', () => {
    render(<PhoneSimulatorHarness initialScenario={PRESET_SCENARIOS[3]} />);

    fireEvent.click(screen.getByRole('button', { name: 'Home' }));
    fireEvent.click(screen.getAllByRole('button', { name: 'Reddit' })[0]);
    fireEvent.click(screen.getByRole('button', { name: 'r/nsfw (Block)' }));

    expect(screen.getByTestId('element-cover')).toBeInTheDocument();
    expect(screen.queryByTestId('block-overlay')).not.toBeInTheDocument();
  });

  it('renders fullscreen block overlay for reddit.com/r/gonewild in Chrome', () => {
    render(<PhoneSimulatorHarness initialScenario={PRESET_SCENARIOS[0]} />);

    fireEvent.click(screen.getByRole('button', { name: 'Home' }));
    fireEvent.click(screen.getByRole('button', { name: 'Chrome' }));
    const addressBar = screen.getByLabelText('Chrome address bar');
    fireEvent.change(addressBar, { target: { value: 'https://reddit.com/r/gonewild' } });
    fireEvent.click(screen.getByRole('button', { name: 'Go' }));

    expect(screen.getByTestId('block-overlay')).toBeInTheDocument();
    expect(screen.queryByTestId('element-cover')).not.toBeInTheDocument();
  });

  it('displays PER-ELEMENT COVER or FULLSCREEN BLOCK badge in PipelineInspector', () => {
    const blockedResult = evaluateSimulatorFrame(
      PRESET_SCENARIOS[2],
      PRESET_SCENARIOS[2].visibleText,
      INITIAL_VECTOR_STORE,
      undefined,
      { enableSocialFeedShield: true },
    );

    const { rerender } = render(
      <PipelineInspector
        result={blockedResult}
        vectorStore={INITIAL_VECTOR_STORE}
        isElementCovered={true}
      />,
    );
    expect(screen.getByText('PER-ELEMENT COVER')).toBeInTheDocument();
    expect(screen.queryByText('FULLSCREEN BLOCK')).not.toBeInTheDocument();

    rerender(
      <PipelineInspector
        result={blockedResult}
        vectorStore={INITIAL_VECTOR_STORE}
        isElementCovered={false}
      />,
    );
    expect(screen.getByText('FULLSCREEN BLOCK')).toBeInTheDocument();
    expect(screen.queryByText('PER-ELEMENT COVER')).not.toBeInTheDocument();
  });
});
