import { expect, test } from '@playwright/test';

test.describe('CapyGuard Web Simulator E2E', () => {
  test('renders without console errors, switches primary views, and captures verification screenshots', async ({
    page,
  }, testInfo) => {
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(`pageerror: ${err.message}`));
    page.on('console', (msg) => {
      if (msg.type() === 'error') {
        const text = msg.text();
        if (!text.includes('Failed to load resource')) {
          errors.push(`console.error: ${text}`);
        }
      }
    });

    await page.goto('/');
    await expect(page.getByRole('button', { name: 'Live Simulator' })).toBeVisible();

    await page.screenshot({
      path: testInfo.outputPath('01-live-simulator.png'),
      fullPage: false,
    });

    const tabs = [
      'Test on Physical Phone',
      'Test & Optimization Lab',
      'Vector Memory Bank',
      'Anti-Tamper & ADB',
      'Source Architecture',
      'Live Simulator',
    ];

    for (const tabName of tabs) {
      await page.getByRole('button', { name: tabName }).click();
    }

    await page.getByTestId('partner-lock-button').click();
    await expect(page.getByText(/Accountability/i).first()).toBeVisible();
    await page.screenshot({
      path: testInfo.outputPath('02-accountability-modal.png'),
      fullPage: false,
    });

    await page.keyboard.press('Escape');
    const explicitScenarioBtn = page.getByRole('button', { name: /Explicit Domain/i }).first();
    if (await explicitScenarioBtn.isVisible()) {
      await explicitScenarioBtn.click();
      await expect(page.getByText(/Blocked by CapyGuard|HARD_BLOCK/i).first()).toBeVisible();
      await page.screenshot({
        path: testInfo.outputPath('03-block-overlay.png'),
        fullPage: false,
      });
    }

    expect(errors).toEqual([]);
  });
});
