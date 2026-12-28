import { APIResponse, expect, Page } from '@playwright/test';
import { createHash, randomUUID } from 'node:crypto';
import { emailText, PASSWORD, uniqueEmail } from './support';

export const CLIENT = 'https://assistant.test/client.json';
export const CALLBACK = 'http://127.0.0.1:53999/callback';

/** What the assistant opens in the buyer's browser. The made-up client is in E2eClientDocuments. */
export function connectRequest(verifier: string): string {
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

/** A new buyer, signed in. Returns the email address. */
export async function signUpBuyer(page: Page): Promise<string> {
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

/** Trades the code in the page's address for tokens, as the assistant does. */
export async function redeem(page: Page, verifier: string): Promise<APIResponse> {
  return page.request.post('/oauth2/token', {
    form: {
      grant_type: 'authorization_code',
      code: new URL(page.url()).searchParams.get('code') ?? '',
      redirect_uri: CALLBACK,
      client_id: CLIENT,
      code_verifier: verifier,
    },
  });
}

/** A signed-in buyer allows the test assistant; returns a function that calls the MCP tools. */
export async function connectAssistant(page: Page) {
  await page.route(CALLBACK + '**', (route) =>
    route.fulfill({ contentType: 'text/html', body: '<h1>Back in the assistant</h1>' }),
  );
  const verifier = randomUUID() + randomUUID();
  await page.goto(connectRequest(verifier));
  await page.getByRole('button', { name: 'Allow', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Back in the assistant' })).toBeVisible();
  const { access_token } = (await (await redeem(page, verifier)).json()) as {
    access_token: string;
  };
  return async (name: string, args: Record<string, unknown>) => {
    const response = await page.request.post('/mcp', {
      headers: {
        Authorization: `Bearer ${access_token}`,
        Accept: 'application/json, text/event-stream',
      },
      data: { jsonrpc: '2.0', id: 1, method: 'tools/call', params: { name, arguments: args } },
    });
    expect(response.status()).toBe(200);
    const body = await response.text();
    const json = body.startsWith('{') ? body : (/^data:(.*)$/m.exec(body)?.[1] ?? '');
    return JSON.parse(json).result;
  };
}
