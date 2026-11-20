import fs from 'node:fs';
import { defineConfig } from '@playwright/test';

const systemChromium = ['/usr/bin/chromium', '/usr/bin/google-chrome'].find((p) =>
  fs.existsSync(p),
);

export default defineConfig({
  testDir: './e2e',
  fullyParallel: true,
  forbidOnly: Boolean(process.env.CI),
  retries: process.env.CI ? 1 : 0,
  reporter: [['list'], ['html', { outputFolder: 'playwright-report', open: 'never' }]],
  outputDir: 'playwright-artifacts',
  use: {
    trace: 'on-first-retry',
    screenshot: 'only-on-failure',
    launchOptions: systemChromium ? { executablePath: systemChromium } : undefined,
  },
});
