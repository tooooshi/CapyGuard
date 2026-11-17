import { expect, test } from '@playwright/test';

const TRANSPARENT_PNG_BASE64 =
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=';

test.describe('CapyGuard Web Simulator E2E', () => {
  test('renders without console errors, switches primary views, and captures verification screenshots', async ({
    page,
  }, testInfo) => {
    await page.route(/^https?:\/\/(?!localhost|127\.0\.0\.1)/, async (route) => {
      const resourceType = route.request().resourceType();
      if (resourceType === 'image') {
        await route.fulfill({
          status: 200,
          contentType: 'image/png',
          body: Buffer.from(TRANSPARENT_PNG_BASE64, 'base64'),
        });
        return;
      }
      if (resourceType === 'stylesheet') {
        await route.fulfill({
          status: 200,
          contentType: 'text/css',
          body: '/* stubbed external stylesheet */',
        });
        return;
      }
      await route.fulfill({
        status: 204,
        body: '',
      });
    });

    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(`pageerror: ${err.message}`));
    page.on('console', (msg) => {
      if (msg.type() === 'error') {
        errors.push(`console.error: ${msg.text()}`);
      }
    });

    await page.goto('/');
    await expect(page.getByRole('button', { name: 'Live Simulator' })).toBeVisible();

    await page.screenshot({
      path: testInfo.outputPath('01-live-simulator.png'),
      fullPage: false,
    });

    const tabs = [
      'Install on Android',
      'Partner Portal',
      'Test & Optimization Lab',
      'Vector Memory Bank',
      'Anti-Tamper & ADB',
      'Source Architecture',
      'Live Simulator',
    ];

    for (const tabName of tabs) {
      await page.getByRole('button', { name: tabName }).click();
    }

    // Verify Partner Portal offline token generation
    await page.getByRole('button', { name: 'Partner Portal' }).click();
    await expect(page.getByTestId('partner-portal')).toBeVisible();
    await page.getByTestId('partner-challenge-input').fill('CG1-A1B2C3D4-2833333');
    await page.getByTestId('partner-secret-input').fill('capy-secret-2026');
    await page.getByTestId('generate-unlock-token-button').click();
    await expect(page.getByTestId('generated-unlock-token')).toContainText('9941-2912');

    // Verify consumer-first Install on Android onboarding and collapsed Developer Setup
    await page.getByRole('button', { name: 'Install on Android' }).click();
    const obtainiumLink = page.getByTestId('obtainium-deeplink');
    await expect(obtainiumLink).toBeVisible();
    await expect(obtainiumLink).toHaveAttribute(
      'href',
      'obtainium://add/https://github.com/tooooshi/Antidegen',
    );
    await expect(page.getByTestId('direct-apk-link')).toBeVisible();
    await expect(page.getByText('4-Step In-App Setup Checklist')).toBeVisible();
    await expect(page.getByText('1. Enable Accessibility Shield')).toBeVisible();
    await expect(page.getByText('Download Android Studio Project (.zip)')).toBeHidden();
    await expect(page.getByText(/adb shell dpm set-device-owner/)).toBeHidden();

    await page.getByTestId('developer-setup-toggle').click();
    await expect(page.getByTestId('developer-setup-panel')).toBeVisible();
    await expect(page.getByText('Download Android Studio Project (.zip)')).toBeVisible();
    await expect(page.getByText(/adb shell dpm set-device-owner/)).toBeVisible();

    await page.getByRole('button', { name: 'Live Simulator' }).click();

    await page.getByTestId('partner-lock-button').click();
    const accountabilityModal = page.getByTestId('accountability-modal');
    await expect(accountabilityModal).toBeVisible();
    await page.screenshot({
      path: testInfo.outputPath('02-accountability-modal.png'),
      fullPage: false,
    });

    await page.keyboard.press('Escape');
    await expect(accountabilityModal).toBeHidden();

    // First switch to a safe scenario so the block overlay is cleared, then test Chrome 3-dot menu vs Incognito tab
    await page.getByTestId('scenario-wiki_science').click();
    await expect(page.getByTestId('block-overlay')).toBeHidden();

    await page.getByTestId('chrome-menu-button').click();
    await expect(page.getByTestId('chrome-overflow-menu')).toBeVisible();
    await expect(page.getByTestId('block-overlay')).toBeHidden();

    await page.getByTestId('chrome-new-incognito-tab').click();
    await expect(page.getByTestId('block-overlay')).toBeVisible();
    await expect(page.getByText(/Incognito \/ Private Tab Blocked/i).first()).toBeVisible();

    // Return to safe scenario and trigger explicit domain scenario
    await page.getByTestId('scenario-wiki_science').click();
    await expect(page.getByTestId('block-overlay')).toBeHidden();

    await page.getByTestId('scenario-explicit_domain_url').click();
    await expect(page.getByTestId('block-overlay')).toBeVisible();
    await expect(page.getByText(/Fast-Path Explicit Domain Detected/i).first()).toBeVisible();
    await page.screenshot({
      path: testInfo.outputPath('03-block-overlay.png'),
      fullPage: false,
    });

    expect(errors).toEqual([]);
  });
});
