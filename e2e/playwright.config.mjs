import { defineConfig } from '@playwright/test';

// Uçtan uca ekran turu: docker compose ile ayağa kalkmış sisteme karşı çalışır (bkz. docs/06-kurulum.md).
export default defineConfig({
  testDir: '.',
  testMatch: '*.spec.mjs',
  timeout: 10 * 60 * 1000,
  workers: 1,
  reporter: [['list']],
  use: {
    baseURL: process.env.WEB_URL ?? 'http://localhost:3000',
    viewport: { width: 1440, height: 900 },
    locale: 'tr-TR',
    timezoneId: 'Europe/Istanbul',
    ignoreHTTPSErrors: true,
  },
});
