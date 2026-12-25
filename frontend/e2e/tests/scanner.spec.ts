import { expect, test } from '@playwright/test';
import { button, tap, text, textbox, waitForHousehold } from './helpers';

// The fake camera of this project shows the EAN-13 3017620422003 (see global-setup.ts).
test.beforeEach(async ({ page }) => {
  await page.goto('/');
  await expect(button(page, 'Hinzufügen')).toBeVisible({ timeout: 30_000 });
  await waitForHousehold(page); // first sync done, banners are in place
});

test('the scanner reads a barcode from the camera', async ({ page }) => {
  await tap(page, button(page, 'Hinzufügen'));
  await expect(text(page, 'Barcode: 3017620422003')).toBeVisible({ timeout: 30_000 });
  await expect(textbox(page, 'Menge')).toBeVisible();
});

test('the page runs under its security headers without violations', async ({ page }) => {
  const violations: string[] = [];
  page.on('console', m => { if (m.text().includes('Content Security Policy')) violations.push(m.text()); });
  const response = await page.goto('/');
  const headers = response!.headers();
  expect(headers['content-security-policy']).toContain("script-src 'self' 'wasm-unsafe-eval'");
  expect(headers['x-frame-options']).toBe('DENY');
  expect(headers['x-content-type-options']).toBe('nosniff');
  await expect(button(page, 'Hinzufügen')).toBeVisible({ timeout: 30_000 });
  await tap(page, button(page, 'Hinzufügen')); // camera, images, worker
  await expect(text(page, 'Barcode: 3017620422003')).toBeVisible({ timeout: 30_000 });
  expect(violations).toEqual([]);
});

