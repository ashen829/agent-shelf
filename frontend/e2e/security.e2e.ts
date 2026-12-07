import { expect, test } from '@playwright/test';
import { logIn, logOut, PASSWORD, signUp, uniqueEmail } from './support';

test('fonts are served by the app, with no request to Google', async ({ page }) => {
  const outside: string[] = [];
  page.on('request', (request) => {
    const host = new URL(request.url()).hostname;
    if (host !== 'localhost' && host !== '127.0.0.1') {
      outside.push(request.url());
    }
  });

  await page.goto('/login');
  await expect(page.getByRole('button', { name: 'Log in' })).toBeVisible();
  await page.evaluate(() => document.fonts.ready);

  expect(await page.evaluate(() => document.fonts.check('400 16px Roboto'))).toBe(true);
  expect(outside).toEqual([]);
});

test('login: the sixth wrong password in a row is refused with a wait time', async ({ page }) => {
  const email = uniqueEmail();
  await signUp(page, 'Throttle Traders', email);
  await logOut(page, 'Throttle Traders');

  for (let i = 0; i < 5; i++) {
    await logIn(page, email, 'a wrong password 123');
    await expect(page.getByRole('alert')).toContainText('Email or password is incorrect.');
  }
  await logIn(page, email, 'a wrong password 123');
  await expect(page.getByRole('alert')).toContainText(
    /Too many failed attempts\. Try again in \d+ minutes?\./,
  );

  // Even the right password waits.
  await logIn(page, email, PASSWORD);
  await expect(page.getByRole('alert')).toContainText('Too many failed attempts');
  await expect(page).toHaveURL(/\/login/);
});
