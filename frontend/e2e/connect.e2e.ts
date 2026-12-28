import { expect, test } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { CALLBACK, CLIENT, connectRequest, redeem, signUpBuyer } from './buyers';
import { expectNoViolations, logIn } from './support';

test('a buyer connects an assistant and ends the connection', async ({ page }) => {
  test.setTimeout(60_000);
  await page.route(CALLBACK + '**', (route) =>
    route.fulfill({ contentType: 'text/html', body: '<h1>Back in the assistant</h1>' }),
  );
  const email = await signUpBuyer(page);
  await page.goto('/buyer/account');
  await expect(page.getByText('No assistant is connected yet.')).toBeVisible();
  await page.getByRole('button', { name: 'Log out' }).click();
  await expect(page).toHaveURL('/buyer/login');

  // The assistant opens its request. The buyer logs in on the way.
  const verifier = randomUUID() + randomUUID();
  await page.goto(connectRequest(verifier));
  await expect(page.getByText('Your assistant wants to connect')).toBeVisible();
  await logIn(page, email);
  await expect(page.getByRole('heading', { name: 'Connect Test Assistant?' })).toBeVisible();
  await expect(page.getByText(email)).toBeVisible();
  await expect(page.getByRole('note')).toContainText('your own computer');
  await expectNoViolations(page);
  await page.getByRole('button', { name: 'Allow', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Back in the assistant' })).toBeVisible();

  const back = new URL(page.url()).searchParams;
  expect(back.get('state')).toBe('assistant-state');
  expect(back.get('iss')).toBe('http://localhost:4200');
  const redeemed = await redeem(page, verifier);
  expect(redeemed.status()).toBe(200);
  const refresh = async () =>
    page.request.post('/oauth2/token', {
      form: {
        grant_type: 'refresh_token',
        refresh_token: (await redeemed.json()).refresh_token,
        client_id: CLIENT,
      },
    });

  await page.goto('/buyer/account');
  await expect(page.getByText('not used yet')).toBeVisible();
  await expectNoViolations(page);
  await page.getByRole('button', { name: 'Disconnect Test Assistant' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Disconnect' }).click();
  await expect(page.getByText('No assistant is connected yet.')).toBeVisible();
  expect((await refresh()).status()).toBe(400);
});

test('a buyer can say no, and a bad request is explained', async ({ page }) => {
  await page.route(CALLBACK + '**', (route) =>
    route.fulfill({ contentType: 'text/html', body: '<h1>Back in the assistant</h1>' }),
  );
  await signUpBuyer(page);
  await page.goto(connectRequest(randomUUID() + randomUUID()));
  await page.getByRole('button', { name: 'Don’t allow' }).click();
  await expect(page.getByRole('heading', { name: 'Back in the assistant' })).toBeVisible();
  expect(new URL(page.url()).searchParams.get('error')).toBe('access_denied');

  await page.goto(connectRequest('x').replace('assistant.test', 'evil.test'));
  await expect(
    page.getByRole('heading', { name: 'We can’t connect this assistant' }),
  ).toBeVisible();
  await expectNoViolations(page);
});
