import { expect, type Page, test } from '@playwright/test';

const TRANSPARENT_PNG_BASE64 =
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=';

async function setupPageWithStubbedNetwork(page: Page): Promise<string[]> {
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

  return errors;
}

test.describe('Targeted Capybara Element Cover E2E', () => {
  test('renders targeted cover on Social Feed and allows non-blocking scroll', async ({
    page,
  }) => {
    const errors = await setupPageWithStubbedNetwork(page);
    await page.goto('/');

    const elementCover = page.getByTestId('element-cover');
    await expect(elementCover).toHaveCount(1);
    await expect(elementCover).toBeVisible();
    await expect(page.getByTestId('block-overlay')).toBeHidden();

    await expect(page.getByText('Alpine Trail 10K Summit Run')).toBeVisible();
    const focacciaPost = page.getByText('Homemade Sourdough Focaccia');
    await expect(focacciaPost).toBeAttached();

    const feedContainer = page
      .locator('.overflow-y-auto')
      .filter({ hasText: 'Homemade Sourdough Focaccia' })
      .first();

    await expect(elementCover).toHaveCSS('touch-action', 'pan-y');
    await expect(elementCover.getByRole('button', { name: 'Not NSFW' })).toBeVisible();
    await expect(elementCover.getByRole('button', { name: 'Feedback' })).toBeVisible();

    await elementCover.hover();
    await page.mouse.wheel(0, 400);

    await expect.poll(() => feedContainer.evaluate((el) => el.scrollTop)).toBeGreaterThan(0);
    await expect(focacciaPost).toBeInViewport();
    await expect(page.getByTestId('block-overlay')).toBeHidden();

    expect(errors).toEqual([]);
  });

  test('covers suggestive Google Images query and stays clear on benign search', async ({
    page,
  }) => {
    const errors = await setupPageWithStubbedNetwork(page);
    await page.goto('/');

    await page.getByTestId('scenario-wiki_science').click();
    await expect(page.getByTestId('block-overlay')).toBeHidden();

    await page.getByRole('button', { name: 'Google Images' }).click();
    await expect(page.getByText('IMAGE SEARCH RESULTS')).toBeVisible();

    const elementCover = page.getByTestId('element-cover');
    await expect(elementCover).toHaveCount(1);
    await expect(elementCover).toBeVisible();
    await expect(page.getByTestId('block-overlay')).toBeHidden();

    await expect(page.getByText('Live Arena Stage')).toBeVisible();
    await expect(page.getByText('Acoustic Studio Set')).toBeVisible();
    await expect(page.getByText('Album Cover Art')).toBeVisible();

    const addressBar = page.getByLabel('Chrome address bar');
    await addressBar.fill('https://www.google.com/search?q=capybara');
    await addressBar.press('Enter');

    await expect(page.getByTestId('element-cover')).toBeHidden();
    await expect(page.getByTestId('block-overlay')).toBeHidden();

    expect(errors).toEqual([]);
  });

  test('covers flagged YouTube Feed card while preserving feed scrolling', async ({ page }) => {
    const errors = await setupPageWithStubbedNetwork(page);
    await page.goto('/');

    await page.getByTestId('scenario-wiki_science').click();
    await page.getByRole('button', { name: 'YouTube Feed' }).click();

    await expect(page.getByText('Morning Alpine Trail Documentary (4K)')).toBeVisible();
    await expect(page.getByText('Home Espresso Dial-In Guide')).toBeVisible();

    const elementCover = page.getByTestId('element-cover');
    await expect(elementCover).toHaveCount(1);
    await expect(elementCover).toBeVisible();
    await expect(page.getByTestId('block-overlay')).toBeHidden();

    await expect(elementCover).toHaveCSS('touch-action', 'pan-y');
    await expect(elementCover.getByRole('button', { name: 'Not NSFW' })).toBeVisible();
    await expect(elementCover.getByRole('button', { name: 'Feedback' })).toBeVisible();

    const chromeFeedContainer = page
      .locator('.overflow-y-auto')
      .filter({ hasText: 'Home Espresso Dial-In Guide' })
      .first();

    await chromeFeedContainer.evaluate((el) => {
      if (el instanceof HTMLElement) {
        el.dataset.wheelCount = '0';
        el.addEventListener('wheel', () => {
          el.dataset.wheelCount = String(Number(el.dataset.wheelCount ?? '0') + 1);
        });
      }
    });

    await elementCover.hover();
    await page.mouse.wheel(0, 300);

    await expect
      .poll(() =>
        chromeFeedContainer.evaluate((el) =>
          el instanceof HTMLElement ? Number(el.dataset.wheelCount ?? '0') : 0,
        ),
      )
      .toBeGreaterThan(0);
    await expect(page.getByText('Morning Alpine Trail Documentary (4K)')).toBeVisible();
    await expect(page.getByText('Home Espresso Dial-In Guide')).toBeVisible();
    await expect(page.getByTestId('block-overlay')).toBeHidden();

    expect(errors).toEqual([]);
  });

  test('falls back to fullscreen block overlay when Targeted Element Cover is toggled OFF', async ({
    page,
  }) => {
    const errors = await setupPageWithStubbedNetwork(page);
    await page.goto('/');

    await expect(page.getByTestId('element-cover')).toBeVisible();
    await expect(page.getByTestId('block-overlay')).toBeHidden();

    await page.getByRole('button', { name: 'Home', exact: true }).click();
    await page.getByRole('button', { name: 'Open CapyGuard' }).click();

    const coverSwitch = page.getByRole('switch', { name: 'Toggle Targeted Element Cover' });
    await expect(coverSwitch).toHaveAttribute('aria-checked', 'true');

    await coverSwitch.click();
    await expect(coverSwitch).toHaveAttribute('aria-checked', 'false');

    await page.getByRole('button', { name: 'Home', exact: true }).click();
    await page.getByRole('button', { name: 'Social', exact: true }).click();

    await expect(page.getByTestId('block-overlay')).toBeVisible();
    await expect(page.getByTestId('element-cover')).toBeHidden();

    await page.getByRole('button', { name: 'Home', exact: true }).click();
    await page.getByRole('button', { name: 'Open CapyGuard' }).click();
    await expect(coverSwitch).toHaveAttribute('aria-checked', 'false');
    await coverSwitch.click();
    await expect(coverSwitch).toHaveAttribute('aria-checked', 'true');

    await page.getByRole('button', { name: 'Home', exact: true }).click();
    await page.getByRole('button', { name: 'Social', exact: true }).click();

    await expect(page.getByTestId('element-cover')).toBeVisible();
    await expect(page.getByTestId('block-overlay')).toBeHidden();

    expect(errors).toEqual([]);
  });

  test('keeps fullscreen block overlay invariant for explicit domain and incognito guard', async ({
    page,
  }) => {
    const errors = await setupPageWithStubbedNetwork(page);
    await page.goto('/');

    await page.getByTestId('scenario-explicit_domain_url').click();
    await expect(page.getByTestId('block-overlay')).toBeVisible();
    await expect(page.getByTestId('element-cover')).toBeHidden();

    await page.getByTestId('scenario-wiki_science').click();
    await expect(page.getByTestId('block-overlay')).toBeHidden();

    await page.getByTestId('chrome-menu-button').click();
    await page.getByTestId('chrome-new-incognito-tab').click();

    await expect(page.getByTestId('block-overlay')).toBeVisible();
    await expect(page.getByTestId('element-cover')).toBeHidden();

    expect(errors).toEqual([]);
  });
});
