import { expect, Page, test } from '@playwright/test';
import { createHash, randomUUID } from 'node:crypto';
import { emailText, expectNoViolations, logIn, PASSWORD, uniqueEmail } from './support';

const CLIENT = 'https://assistant.test/client.json';
const CALLBACK = 'http://127.0.0.1:53999/callback';

/** What the assistant opens in the buyer's browser. The made-up client is in E2eClientDocuments. */
function request(verifier: string): string {
  return (
    '/oauth2/authorize?' +
    new URLSearchParams({
      response_type: 'code',
      client_id: CLIENT,
      redirect_uri: CALLBACK,
      scope: 'catalog.read quotes.write',
      state: 'assistant-state',
      code_challenge: createHash('sha256').update(verifier).digest('base64url'),
      code_challenge_method: 'S256',
      resource: 'http://localhost:4200/mcp',
    })
  );
}

async function buyer(page: Page): Promise<string> {
  const email = uniqueEmail();
  await page.goto('/buyer/signup');
  await page.getByLabel('Company name').fill('Hotel Blue');
  await page.getByLabel('Your name').fill('Nadia Perera');
  await page.getByRole('combobox', { name: 'Country' }).click();
  await page.getByRole('option', { name: 'Sri Lanka' }).click();
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Create account' }).click();
  await expect(page.getByRole('heading', { name: 'Check your email' })).toBeVisible();
  const text = await emailText(page, email, 'Finish signing up for AgentShelf');
  await page.goto(/(\/buyer\/verify-email#[A-Za-z0-9_-]+)/.exec(text)?.[1] ?? '');
  await expect(page.getByRole('heading', { name: 'Your account is ready' })).toBeVisible();
  return email;
}

test('a buyer connects an assistant and ends the connection', async ({ page }) => {
  test.setTimeout(60_000);
  await page.route(CALLBACK + '**', (route) =>
    route.fulfill({ contentType: 'text/html', body: '<h1>Back in the assistant</h1>' }),
  );
  const email = await buyer(page);
  await page.goto('/buyer/account');
  await expect(page.getByText('No assistant is connected yet.')).toBeVisible();
  await page.getByRole('button', { name: 'Log out' }).click();
  await expect(page).toHaveURL('/buyer/login');

  // The assistant opens its request. The buyer logs in on the way.
  const verifier = randomUUID() + randomUUID();
  await page.goto(request(verifier));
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
  const redeemed = await page.request.post('/oauth2/token', {
    form: {
      grant_type: 'authorization_code',
      code: back.get('code') ?? '',
      redirect_uri: CALLBACK,
      client_id: CLIENT,
      code_verifier: verifier,
    },
  });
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
  await buyer(page);
  await page.goto(request(randomUUID() + randomUUID()));
  await page.getByRole('button', { name: 'Don’t allow' }).click();
  await expect(page.getByRole('heading', { name: 'Back in the assistant' })).toBeVisible();
  expect(new URL(page.url()).searchParams.get('error')).toBe('access_denied');

  await page.goto(request('x').replace('assistant.test', 'evil.test'));
  await expect(
    page.getByRole('heading', { name: 'We can’t connect this assistant' }),
  ).toBeVisible();
  await expectNoViolations(page);
});
