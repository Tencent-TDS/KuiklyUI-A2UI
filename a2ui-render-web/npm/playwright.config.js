import { defineConfig } from '@playwright/test';

const baseURL = `http://127.0.0.1:${process.env.PORT ?? 4178}`;

export default defineConfig({
  testDir: './test/browser',
  workers: 1,
  reporter: 'list',
  use: { baseURL, headless: true, trace: 'retain-on-failure' },
  webServer: { command: 'npm run demo', url: baseURL, reuseExistingServer: !process.env.CI },
});
