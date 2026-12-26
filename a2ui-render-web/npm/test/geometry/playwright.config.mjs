import { defineConfig } from '@playwright/test';
import { resolve } from 'node:path';
import { dependencies, fixtureDirectory, packageDirectory } from './reference.config.mjs';

const quote = value => `'${value.replaceAll("'", "'\\''")}'`;
export default defineConfig({
  testDir: fixtureDirectory,
  testMatch: 'official-reference.spec.mjs',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 30000,
  outputDir: resolve(packageDirectory, 'build/geometry/artifacts'),
  reporter: [
    ['list'],
    ['json', { outputFile: resolve(packageDirectory, 'build/geometry/playwright-report.json') }],
  ],
  use: {
    baseURL: 'http://127.0.0.1:4189',
    browserName: 'chromium',
    viewport: { width: 1100, height: 800 },
    deviceScaleFactor: 1,
    locale: 'en-US',
    timezoneId: 'UTC',
    colorScheme: 'light',
    reducedMotion: 'reduce',
    headless: true,
    trace: 'retain-on-failure',
  },
  webServer: {
    command: `node ${quote(resolve(dependencies.vite.directory, 'bin/vite.js'))} --config ${quote(resolve(fixtureDirectory, 'vite.config.mjs'))}`,
    cwd: packageDirectory,
    url: 'http://127.0.0.1:4189',
    reuseExistingServer: false,
    stdout: 'pipe',
    stderr: 'pipe',
    timeout: 30000,
  },
});
