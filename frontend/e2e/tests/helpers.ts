import { expect, Locator, Page } from '@playwright/test';

// Compose draws on a canvas; its accessibility tree (hidden elements with roles and names, laid over the
// canvas) tells where things are. Click the middle of that element like a user would.
export async function tap(page: Page, target: Locator) {
  await expect(target).toHaveCount(1, { timeout: 20_000 });
  // Wait until it stops moving (a banner appearing after a sync shifts the layout).
  let box = await target.boundingBox();
  for (let i = 0; i < 20; i++) {
    await page.waitForTimeout(150);
    const again = await target.boundingBox();
    if (box && again && box.x === again.x && box.y === again.y) break;
    box = again;
  }
  if (!box) throw new Error(`no position for ${target}`);
  await page.mouse.click(box.x + box.width / 2, box.y + box.height / 2);
}

// The field's accessibility element shows what was typed: check it and type again if a key was lost
// (keys pressed before Compose moved the focus go to the previous field).
export async function typeInto(page: Page, field: Locator, text: string) {
  for (let attempt = 0; attempt < 3; attempt++) {
    await tap(page, field);
    await page.waitForTimeout(300);
    if (await field.textContent()) {
      await page.keyboard.press('ControlOrMeta+a'); // replace what is there (handled a moment later)
      await page.waitForTimeout(300);
    }
    await page.keyboard.type(text, { delay: 20 });
    if ((await field.textContent()) === text) return;
  }
  await expect(field).toHaveText(text);
}

export const button = (page: Page, name: string) => page.getByRole('button', { name, exact: true });
export const textbox = (page: Page, name: string) => page.getByRole('textbox', { name, exact: true });
export const text = (page: Page, value: string | RegExp) => page.getByText(value, { exact: typeof value === 'string' }).first();

// Access token of the seed user, for checking what reached the server.
export async function apiToken(page: Page): Promise<string> {
  return page.evaluate(() => localStorage.getItem('whatsthere.access_token') ?? '');
}

export async function serverPantry(page: Page): Promise<string[]> {
  const token = await apiToken(page);
  const response = await page.request.post('/api/v1/sync', { data: { cursor: 0 }, headers: { Authorization: `Bearer ${token}` } });
  expect(response.ok()).toBeTruthy();
  return ((await response.json()).pantryItems as { name: string }[]).map(p => p.name);
}

// "Ohne Barcode eintragen" from the pantry: the camera is on, then the manual dialog.
export async function addPantryItem(page: Page, name: string) {
  await tap(page, button(page, 'Hinzufügen'));
  await tap(page, button(page, 'Ohne Barcode eintragen'));
  await typeInto(page, textbox(page, 'Name'), name);
  await page.keyboard.press('Enter'); // Enter confirms the dialog
  await expect(page.getByText('Zum Vorrat hinzufügen', { exact: true })).toHaveCount(0); // dialog closed
  await expect(text(page, name)).toBeVisible({ timeout: 15_000 }); // now only the list row has this text
}

// A shared shopping list with one item, created through the API like another device would.
export async function ensureShoppingList(page: Page, name: string, item: string) {
  const headers = { Authorization: `Bearer ${await apiToken(page)}` };
  const me = await (await page.request.get('/api/v1/me', { headers })).json();
  const listId = crypto.randomUUID();
  const response = await page.request.post('/api/v1/sync', {
    headers,
    data: {
      cursor: 0,
      shoppingListOps: [{ opId: crypto.randomUUID(), id: listId, fields: ['name', 'householdId'], name, householdId: me.households[0].id }],
      shoppingItemOps: [{ opId: crypto.randomUUID(), id: crypto.randomUUID(), fields: ['listId', 'name'], listId, name: item, quantityDelta: 1 }],
    },
  });
  expect(response.ok()).toBeTruthy();
}

// The first sync after signing in brings the household; adding to the pantry needs it.
export async function waitForHousehold(page: Page) {
  await expect(button(page, 'Haushalt wechseln')).toHaveText(/Demo/, { timeout: 30_000 });
}
