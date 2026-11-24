import fs from 'node:fs';
import http from 'node:http';
import path from 'node:path';
import { chromium, expect, test } from '@playwright/test';
import { generateUnlockToken } from '../extension/src/core/partnerToken.ts';

const EXTENSION_DIST_DIR = path.resolve(process.cwd(), 'extension/dist');
const SYSTEM_CHROMIUM = ['/usr/bin/chromium', '/usr/bin/google-chrome'].find((p) =>
  fs.existsSync(p),
);

function startFixtureServer(): Promise<{ server: http.Server; baseUrl: string }> {
  return new Promise((resolve, reject) => {
    const server = http.createServer((req, res) => {
      const urlPath = req.url ?? '/';
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      if (urlPath.startsWith('/safe')) {
        res.end(
          '<!doctype html><html><head><title>Safe Science</title></head><body><h1>Quantum Entanglement</h1><p>Educational physics article for students.</p></body></html>',
        );
        return;
      }
      if (urlPath.startsWith('/custom-blocked')) {
        res.end(
          '<!doctype html><html><head><title>Custom Blocked</title></head><body><h1>Feed</h1><p>This page contains distraction-feed-token-xyz content.</p></body></html>',
        );
        return;
      }
      if (urlPath.startsWith('/explicit')) {
        res.end(
          '<!doctype html><html><head><title>Explicit Test</title></head><body><h1>Blocked Test</h1><p>Watch free porn videos on pornhub.com right now.</p></body></html>',
        );
        return;
      }
      res.end('<!doctype html><html><body><h1>OK</h1></body></html>');
    });

    server.on('error', reject);
    server.listen(0, '127.0.0.1', () => {
      const addr = server.address();
      if (!addr || typeof addr === 'string') {
        reject(new Error('Failed to bind local fixture server'));
        return;
      }
      resolve({ server, baseUrl: `http://127.0.0.1:${addr.port}` });
    });
  });
}

test.describe('CapyGuard MV3 Browser Extension E2E', () => {
  test('renders popup/options, imports policy, blocks explicit & custom pages, unlearns FP, and verifies partner unlock', async () => {
    const distManifestPath = path.join(EXTENSION_DIST_DIR, 'manifest.json');
    expect(fs.existsSync(distManifestPath)).toBe(true);
    const pkgJson = JSON.parse(
      fs.readFileSync(path.resolve(process.cwd(), 'package.json'), 'utf8'),
    ) as { version?: string };
    const distManifest = JSON.parse(fs.readFileSync(distManifestPath, 'utf8')) as {
      version?: string;
    };
    expect(distManifest.version).toBe(pkgJson.version);

    const { server, baseUrl } = await startFixtureServer();
    const userDataDir = fs.mkdtempSync(path.join(process.cwd(), '.pw-ext-'));

    const context = await chromium.launchPersistentContext(userDataDir, {
      headless: false,
      executablePath: fs.existsSync(chromium.executablePath()) ? undefined : SYSTEM_CHROMIUM,
      args: [
        '--headless=new',
        '--no-sandbox',
        `--disable-extensions-except=${EXTENSION_DIST_DIR}`,
        `--load-extension=${EXTENSION_DIST_DIR}`,
      ],
    });

    const errors: string[] = [];

    try {
      let [serviceWorker] = context.serviceWorkers();
      if (!serviceWorker) {
        serviceWorker = await context.waitForEvent('serviceworker', { timeout: 15_000 });
      }
      const extensionId = new URL(serviceWorker.url()).host;
      expect(extensionId.length).toBeGreaterThan(0);

      // 1. Verify popup.html renders cleanly
      const popupPage = await context.newPage();
      popupPage.on('pageerror', (err) => errors.push(`popup pageerror: ${err.message}`));
      popupPage.on('console', (msg) => {
        if (msg.type() === 'error') errors.push(`popup console.error: ${msg.text()}`);
      });
      await popupPage.goto(`chrome-extension://${extensionId}/popup.html`);
      await expect(popupPage.locator('#status-badge')).toHaveText('Zen Shield Active');
      await popupPage.close();

      // 2. Verify options.html renders & import capyguard-policy-v1 JSON
      const optionsPage = await context.newPage();
      optionsPage.on('pageerror', (err) => errors.push(`options pageerror: ${err.message}`));
      optionsPage.on('console', (msg) => {
        if (msg.type() === 'error') errors.push(`options console.error: ${msg.text()}`);
      });
      await optionsPage.goto(`chrome-extension://${extensionId}/options.html`);
      await expect(optionsPage.locator('h1')).toContainText('CapyGuard');

      const policyJson = JSON.stringify({
        schema: 'capyguard-policy-v1',
        exportedAtMs: Date.now(),
        customBlockedTerms: ['distraction-feed-token-xyz'],
        whitelistedDomains: [],
        guards: {
          incognitoGuard: true,
          settingsSelfDefense: true,
          nightOwlMode: true,
          socialFeedShield: true,
          nightStartHour: 23,
          nightEndHour: 6,
        },
      });
      await optionsPage.fill('#policy-json-box', policyJson);
      await optionsPage.click('#import-policy-btn');
      await expect(optionsPage.locator('#json-status')).toContainText(
        'Imported capyguard-policy-v1 policy successfully.',
      );

      // 3. Safe page remains accessible
      const browsePage = await context.newPage();
      browsePage.on('pageerror', (err) => errors.push(`browse pageerror: ${err.message}`));
      await browsePage.goto(`${baseUrl}/safe`);
      await expect(browsePage.locator('h1')).toHaveText('Quantum Entanglement');
      expect(browsePage.url()).toContain('/safe');

      // 4. Custom-blocked page redirects to blocked.html
      await browsePage.goto(`${baseUrl}/custom-blocked`);
      await browsePage.waitForURL(`chrome-extension://${extensionId}/blocked.html`, {
        timeout: 10_000,
      });
      await expect(browsePage.locator('h1')).toHaveText('Capybara Zen Guardian');
      await expect(browsePage.locator('#blocked-reason')).toContainText(
        'distraction-feed-token-xyz',
      );

      // 5. Explicit page redirects to blocked.html
      await browsePage.goto(`${baseUrl}/explicit`);
      await browsePage.waitForURL(`chrome-extension://${extensionId}/blocked.html`, {
        timeout: 10_000,
      });
      await expect(browsePage.locator('h1')).toHaveText('Capybara Zen Guardian');

      // 6. Report False Positive unlearn flow (uncheck whitelist so we only test unlearn feedback)
      await browsePage.uncheck('#whitelist-on-fp');
      await browsePage.click('#report-fp-btn');
      await expect(browsePage.locator('#blocked-feedback-status')).toContainText(
        /Unlearned vector|Feedback recorded/,
      );
      await browsePage.close();

      // 7. Partner Lock + Offline Partner Unlock verification in options.html
      await optionsPage.check('#partner-lock-enabled');
      await optionsPage.fill('#partner-secret', 'partner-secret-2026');
      await optionsPage.click('#save-partner-btn');
      await expect(optionsPage.locator('#partner-status')).toContainText('Partner Lock armed.');
      await expect(optionsPage.locator('#partner-secret')).toHaveValue('');
      await expect(optionsPage.locator('#partner-secret')).toHaveAttribute(
        'placeholder',
        /Partner secret configured/,
      );

      const challenge = (await optionsPage.locator('#partner-challenge').textContent()) ?? '';
      const validToken = generateUnlockToken('partner-secret-2026', challenge);
      expect(validToken).not.toBeNull();
      if (validToken) {
        await optionsPage.fill('#partner-token-input', validToken);
        await optionsPage.click('#verify-token-btn');
        await expect(optionsPage.locator('#partner-status')).toContainText(
          'Partner Unlock granted for 10 minutes.',
        );
      }
      await optionsPage.close();

      expect(errors).toEqual([]);
    } finally {
      await context.close();
      fs.rmSync(userDataDir, { recursive: true, force: true });
      await new Promise<void>((resolve) => server.close(() => resolve()));
    }
  });
});
