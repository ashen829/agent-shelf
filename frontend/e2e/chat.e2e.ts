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
  await page.getByLabel('What do you need?').fill(`Please find ${word}`);
  await page.getByRole('button', { name: 'Search' }).click();
  await expect(page.getByRole('heading', { name: 'No products match' })).toBeVisible();
  await expectNoViolations(page);
  await page.getByRole('link', { name: 'Ask the chat instead' }).click();
  await expect(page.getByRole('heading', { name: 'What are you looking for?' })).toBeVisible();
  await expect(page.getByLabel('Your question')).toHaveValue(`Please find ${word}`);
  await expectNoViolations(page);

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

test('a visitor chats without an account and finds the chat after signing up', async ({ page }) => {
  test.setTimeout(60_000);
  const word = 'nothing' + randomUUID().slice(0, 8);
  await page.goto('/');
  await page
    .getByRole('navigation', { name: 'Website' })
    .getByRole('link', { name: 'Chat' })
    .click();
  await expect(page.getByRole('heading', { name: 'What are you looking for?' })).toBeVisible();
  await expectNoViolations(page);
  await page.getByLabel('Your question').fill(`Please find ${word}`);
  await page.getByRole('button', { name: 'Send' }).click();
  await expect(page.getByText('I found nothing like that.').first()).toBeVisible();
  await expect(page.getByText('4 of 5 questions left today.')).toBeVisible();
  await expectNoViolations(page);

  // The same browser finds it again.
  await page.goto('/chat');
  await page.setViewportSize({ width: 360, height: 780 });
  await page.getByRole('button', { name: 'Past chats' }).click();
  await page.getByRole('link', { name: `Please find ${word}` }).click();
  await expect(page.getByText('I found nothing like that.')).toBeVisible();
  await expectNoViolations(page);
  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
  );
  expect(overflow).toBeLessThanOrEqual(0);

  await signUpBuyer(page);
  await page.goto('/chat');
  await expect(page).toHaveURL(/\/buyer\/chat/);
  await page.getByRole('button', { name: 'Past chats' }).click();
  await page.getByRole('link', { name: `Please find ${word}` }).click();
  await expect(page.getByText('I found nothing like that.')).toBeVisible();
});
