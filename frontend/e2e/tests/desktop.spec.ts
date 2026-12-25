import { expect, test } from '@playwright/test';
import { button, ensureShoppingList, tap, text } from './helpers';

test.beforeEach(async ({ page }) => {
  await page.goto('/');
  await expect(text(page, "What's There")).toBeVisible({ timeout: 30_000 });
});

test('wide windows show pantry and shopping list side by side', async ({ page }) => {
  await expect(text(page, 'Vorrat')).toBeVisible();
  await expect(text(page, 'Einkaufsliste')).toBeVisible();
  await expect(button(page, 'Einkauf')).toHaveCount(0); // no switching between them
});

test('the shopping list can be copied as text', async ({ page }) => {
  await ensureShoppingList(page, 'E2E-Liste', 'Kaffee');
  await tap(page, button(page, 'Aktualisieren'));
  await expect(text(page, 'Kaffee')).toBeVisible({ timeout: 30_000 });
  await tap(page, button(page, 'Liste als Text teilen'));
  await expect(text(page, 'Teilen')).toBeVisible();
  await tap(page, button(page, 'Kopieren'));
  expect(await page.evaluate(() => navigator.clipboard.readText())).toBe('E2E-Liste\n• Kaffee');
});

test('buttons show a hand cursor', async ({ page }) => {
  const box = (await button(page, 'Hinzufügen').first().boundingBox())!;
  await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
  await expect.poll(() => page.evaluate(() => (document.querySelector('[tabindex]') as HTMLElement).style.cursor)).toBe('pointer');
  await page.mouse.move(box.x + box.width / 2, box.y - 200);
  await expect.poll(() => page.evaluate(() => (document.querySelector('[tabindex]') as HTMLElement).style.cursor)).toBe('');
});
