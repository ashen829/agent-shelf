import { randomUUID } from 'node:crypto';
import { expect, test } from '@playwright/test';
import { signUpBuyer } from './buyers';
import { expectNoViolations, logIn } from './support';

/** The backend answers with a made-up model: it searches for the words after "find". */
test('a buyer chats, comes back to the chat later and deletes it', async ({ page, browser }) => {
  test.setTimeout(60_000);
  const word = 'nothing' + randomUUID().slice(0, 8);
  const email = await signUpBuyer(page);
  await page.goto('/buyer/search');
  await page.getByRole('link', { name: 'Chat', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'What are you looking for?' })).toBeVisible();
  await expectNoViolations(page);

  await page.getByLabel('Your question').fill(`Please find ${word}`);
  await page.getByLabel('Your question').press('Enter');
  await expect(page.getByText('I found nothing like that.').first()).toBeVisible();
  await expect(page).toHaveURL(/chat=[0-9a-f-]{36}/);
  await expect(page.getByText('49 of 50 questions left today.')).toBeVisible();
  await page.getByLabel('Your question').fill('Hello');
  await page.getByRole('button', { name: 'Send' }).click();
  await expect(page.getByText('Tell me what to find').first()).toBeVisible();
  await expectNoViolations(page);

  // Another device, on a small screen.
  const device = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const phone = await device.newPage();
  await phone.goto('/buyer/chat');
  await logIn(phone, email);
  await phone.getByRole('button', { name: 'Past chats' }).click();
  await phone.getByRole('link', { name: `Please find ${word}` }).click();
  await expect(phone.getByText('I found nothing like that.')).toBeVisible();
  await expectNoViolations(phone);
  await phone.reload();
  await phone.getByRole('button', { name: 'Delete chat' }).click();
  await phone.getByRole('dialog').getByRole('button', { name: 'Delete chat' }).click();
  await expect(phone.getByRole('heading', { name: 'What are you looking for?' })).toBeVisible();
  await device.close();

  await page.reload();
  await expect(page.getByText('This chat does not exist.')).toBeVisible();
});
