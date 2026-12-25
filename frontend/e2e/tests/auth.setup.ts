import { expect, test as setup } from '@playwright/test';
import { button, tap, text, textbox, typeInto } from './helpers';

// Signs in once like a user (Tab and Enter, no clicking the button); the other tests reuse the session,
// which also keeps them under the login limit.
setup('sign in with the keyboard', async ({ page }) => {
  await page.goto('/');
  await typeInto(page, textbox(page, 'Benutzername'), 'e2e');
  await page.keyboard.press('Tab');
  await page.waitForTimeout(500); // Compose moves the focus on the next frame
  const password = textbox(page, 'Passwort');
  for (let attempt = 0; attempt < 3; attempt++) {
    if (attempt > 0) {
      await page.keyboard.press('ControlOrMeta+a'); // replace what went wrong
      await page.waitForTimeout(300);
    }
    await page.keyboard.type('e2e-password-123', { delay: 20 });
    if ((await password.textContent())?.length === 16) break; // shown masked, so check the length
  }
  await expect(textbox(page, 'Benutzername')).toHaveText('e2e'); // Tab really moved on
  await page.keyboard.press('Enter');
  await expect(text(page, 'Vorrat')).toBeVisible({ timeout: 30_000 });
  await expect(button(page, 'Hinzufügen')).toBeVisible();
  await page.context().storageState({ path: '.auth/state.json' });
});
