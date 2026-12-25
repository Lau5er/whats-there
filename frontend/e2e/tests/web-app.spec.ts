import { expect, test } from '@playwright/test';
import { addPantryItem, apiToken, button, serverPantry, tap, text, textbox, waitForHousehold } from './helpers';

test.beforeEach(async ({ page }) => {
  await page.goto('/');
  await expect(button(page, 'Hinzufügen')).toBeVisible({ timeout: 30_000 });
  await waitForHousehold(page);
});

test('a new pantry item survives a reload and reaches the server', async ({ page }) => {
  await addPantryItem(page, 'E2E-Reis');
  await page.reload();
  await expect(text(page, 'E2E-Reis')).toBeVisible({ timeout: 30_000 });
  await expect.poll(() => serverPantry(page), { timeout: 30_000 }).toContain('E2E-Reis');
});

test('works offline: opens without network, keeps changes and syncs them later', async ({ page, context }) => {
  await page.waitForFunction(() => navigator.serviceWorker.controller !== null, null, { timeout: 30_000 });
  // The page itself is kept for offline use shortly after the first load.
  await expect.poll(() => page.evaluate(async () => !!(await caches.match(location.href))), { timeout: 30_000 }).toBe(true);
  await context.setOffline(true);
  await page.reload();
  await expect(button(page, 'Hinzufügen')).toBeVisible({ timeout: 30_000 }); // from the service worker
  await expect(text(page, /Offline/)).toBeVisible();
  await addPantryItem(page, 'E2E-Offline-Nudeln');
  expect(await page.evaluate(() => navigator.onLine)).toBe(false);

  await context.setOffline(false);
  await expect.poll(() => serverPantry(page), { timeout: 90_000, intervals: [3_000] }).toContain('E2E-Offline-Nudeln');
});

test('Escape closes a dialog', async ({ page }) => {
  await tap(page, button(page, 'Hinzufügen'));
  await tap(page, button(page, 'Ohne Barcode eintragen'));
  await expect(text(page, 'Zum Vorrat hinzufügen')).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(page.getByText('Zum Vorrat hinzufügen', { exact: true })).toHaveCount(0);
});

test('admins see repeated failed sign-ins, with the date in German', async ({ page }) => {
  for (let i = 0; i < 5; i++)
    await page.request.post('/api/v1/auth/login', { data: { username: 'intruder', password: `wrong-${i}` } });
  await page.reload();
  await tap(page, button(page, 'Aktualisieren')); // sync, which checks for failed sign-ins
  await expect(text(page, /intruder \(5×\)/)).toBeVisible({ timeout: 30_000 }); // the banner
  await tap(page, button(page, 'Ansehen'));
  await expect(page.getByRole('tab', { name: 'Fehlversuche', selected: true })).toHaveCount(1); // the administration, on its sign-ins tab
  await expect(text(page, /^\d{2}\.\d{2}\.\d{2}, \d{2}:\d{2} · IP .* · unbekannter Benutzer$/)).toBeVisible();
});

test('the account and the administration are one tap from the menu', async ({ page }) => {
  const menuItem = (name: string) => page.getByRole('menuitem', { name }).or(page.getByText(name, { exact: true })).first();
  await tap(page, button(page, 'Mehr'));
  await tap(page, menuItem('Konto'));
  await expect(text(page, 'Passwort ändern')).toBeVisible();
  await expect(text(page, /^Angemeldet als e2e/)).toBeVisible();
  await page.keyboard.press('Escape');
  await tap(page, button(page, 'Zurück'));
  await tap(page, button(page, 'Mehr'));
  await tap(page, menuItem('Verwaltung'));
  // Your own role cannot be changed: one admin always remains.
  await expect(page.getByRole('switch', { name: 'Admin: e2e' })).toBeDisabled();
});

// A 2x2 PNG, as a phone gallery would offer (the app turns it into a small JPEG).
const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAEElEQVR4nGM4UaEBRAwQCgAp7gWhjAnOiAAAAABJRU5ErkJggg==', 'base64');

test('a photo of an item without barcode is uploaded, shown and synced', async ({ page }) => {
  await addPantryItem(page, 'E2E-Schrauben');
  await tap(page, page.getByRole('button', { name: 'Eintrag bearbeiten' }).last());
  const chooser = page.waitForEvent('filechooser');
  const shown = page.waitForResponse(r => r.url().includes('/api/v1/photos/') && r.request().method() === 'GET', { timeout: 30_000 });
  await tap(page, button(page, 'Foto auswählen'));
  await (await chooser).setFiles({ name: 'screws.png', mimeType: 'image/png', buffer: PNG });

  // Loaded with the sign-in (the photo is only for the household), as the JPEG the app made.
  const photo = await shown;
  expect(photo.status()).toBe(200);
  expect(photo.headers()['content-type']).toBe('image/jpeg');
  await expect(button(page, 'Foto entfernen')).toBeVisible();

  const token = await apiToken(page);
  const imageOf = async () => {
    const sync = await (await page.request.post('/api/v1/sync', { data: { cursor: 0 }, headers: { Authorization: `Bearer ${token}` } })).json();
    return (sync.pantryItems as { name: string; imageUrl?: string }[]).find(p => p.name === 'E2E-Schrauben')?.imageUrl ?? '';
  };
  await expect.poll(imageOf, { timeout: 30_000 }).toMatch(/^\/api\/v1\/photos\//);
});
