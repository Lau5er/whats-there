import { defineConfig, devices } from '@playwright/test';
import os from 'node:os';
import path from 'node:path';

// Starts the real server (backend/WhatsThere.Api) with a fresh database and serves the web app from its
// wwwroot, so build the web app first (README, Development). Product lookups go nowhere on purpose: the
// tests must not depend on Open Food Facts.
const port = 5180;
const baseURL = `http://127.0.0.1:${port}`;
export const barcodeVideo = path.join(__dirname, 'test-results', 'barcode.y4m');

export default defineConfig({
  testDir: './tests',
  globalSetup: './global-setup.ts',
  workers: 1, // one server, one database, and a login limit per IP
  timeout: 90_000,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL,
    locale: 'de-DE',
    permissions: ['camera', 'clipboard-read', 'clipboard-write'],
    launchOptions: {
      // NixOS: point CHROME_PATH at a system Chromium; elsewhere Playwright's own is used.
      executablePath: process.env.CHROME_PATH || undefined,
      args: ['--use-fake-ui-for-media-stream', '--use-fake-device-for-media-stream'],
    },
    trace: 'retain-on-failure',
  },
  projects: [
    { name: 'setup', testMatch: /auth\.setup\.ts/, use: { viewport: { width: 412, height: 860 } } },
    { name: 'phone', dependencies: ['setup'], testIgnore: /desktop|scanner/, use: { viewport: { width: 412, height: 860 }, storageState: '.auth/state.json' } },
    // Only here the camera shows a barcode: elsewhere it would open dialogs in the middle of other tests.
    {
      name: 'scanner', dependencies: ['setup'], testMatch: /scanner/,
      use: {
        viewport: { width: 412, height: 860 }, storageState: '.auth/state.json',
        launchOptions: {
          executablePath: process.env.CHROME_PATH || undefined,
          args: ['--use-fake-ui-for-media-stream', '--use-fake-device-for-media-stream', `--use-file-for-fake-video-capture=${barcodeVideo}`],
        },
      },
    },
    { name: 'desktop', dependencies: ['setup'], testMatch: /desktop/, use: { ...devices['Desktop Chrome'], viewport: { width: 1440, height: 900 }, storageState: '.auth/state.json' } },
  ],
  webServer: {
    command: 'dotnet run --project ../../backend/WhatsThere.Api --no-launch-profile',
    url: `${baseURL}/api/v1/health`,
    timeout: 180_000,
    reuseExistingServer: false,
    env: {
      ASPNETCORE_ENVIRONMENT: 'Development', // creates the seed user below
      ASPNETCORE_URLS: baseURL,
      Seed__Username: 'e2e',
      Seed__Password: 'e2e-password-123',
      Jwt__Key: 'e2e-signing-key-that-is-long-enough-for-hmac-sha256',
      OpenFoodFacts__UserAgent: 'WhatsThereE2E/1.0 (e2e@example.invalid)',
      OpenFoodFacts__BaseUrl: 'http://127.0.0.1:9',
      ConnectionStrings__DefaultConnection: `Data Source=${path.join(os.tmpdir(), `whatsthere-e2e-${Date.now()}.db`)}`,
    },
  },
});
