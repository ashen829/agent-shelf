import { expect, type Page } from '@playwright/test';

/** Test-only password for accounts created by these tests in a throwaway database. */
export const PASSWORD = 'e2e only password 123';

/** A new email per test, so tests never clash and can run in parallel. */
export function uniqueEmail(): string {
  return `e2e-${crypto.randomUUID()}@agentshelf.test`;
}

/** Mailpit, which catches the app's email during these tests (`docker compose --profile mail`). */
const MAILPIT = process.env['E2E_MAILPIT_URL'] ?? 'http://localhost:8025';

interface MailpitSearch {
  messages: { ID: string; Subject: string }[];
}

/** The text of the newest email to this address with this subject, waiting for it to arrive. */
export async function emailText(page: Page, to: string, subject: string): Promise<string> {
  let id = '';
  await expect
    .poll(
      async () => {
        const response = await page.request.get(`${MAILPIT}/api/v1/search`, {
          params: { query: `to:"${to}" subject:"${subject}"` },
        });
        const found = ((await response.json()) as MailpitSearch).messages;
        id = found[0]?.ID ?? '';
        return id;
      },
      { message: `an email "${subject}" to ${to} in Mailpit (${MAILPIT})`, timeout: 15_000 },
    )
    .not.toBe('');
  const message = await page.request.get(`${MAILPIT}/api/v1/message/${id}`);
  return ((await message.json()) as { Text: string }).Text;
}

/** The path of the link in the newest sign-up email, so it opens on whichever app is tested. */
export async function signupLink(page: Page, email: string): Promise<string> {
  const text = await emailText(page, email, 'Finish signing up for AgentShelf');
  const link = /https?:\/\/\S+\/verify-email\?token=[A-Za-z0-9_%-]+/.exec(text)?.[0] ?? '';
  expect(link, 'the sign-up link in the email').not.toBe('');
  const url = new URL(link);
  return url.pathname + url.search;
}

/** Fills the sign-up form and opens the emailed link: ends signed in on the dashboard. */
export async function signUp(page: Page, company: string, email: string): Promise<void> {
  await submitSignup(page, company, email);
  await page.goto(await signupLink(page, email));
  await expect(page.getByRole('heading', { name: `Welcome, ${company}` })).toBeVisible();
}

/** Fills and sends the sign-up form; the page then asks to check the email. */
export async function submitSignup(
  page: Page,
  company: string,
  email: string,
  password = PASSWORD,
): Promise<void> {
  await page.goto('/signup');
  await page.getByLabel('Company name').fill(company);
  await page.getByRole('combobox', { name: 'Currency for your prices' }).click();
  await page.getByRole('option', { name: /^LKR/ }).click();
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Create account' }).click();
  await expect(page.getByRole('heading', { name: 'Check your email' })).toBeVisible();
}

export async function logIn(page: Page, email: string, password = PASSWORD): Promise<void> {
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Log in' }).click();
}

export async function logOut(page: Page, company: string): Promise<void> {
  await page.getByRole('button', { name: `Account menu for ${company}` }).click();
  await page.getByRole('menuitem', { name: 'Log out' }).click();
  await expect(page).toHaveURL('/login');
}

/** Adds a product through the API as the signed-in supplier (faster than the form). */
export async function createProduct(page: Page, product: Record<string, unknown>): Promise<void> {
  const token = (await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')?.value ?? '';
  const response = await page.request.post('/api/v1/products', {
    data: product,
    headers: { 'X-XSRF-TOKEN': token },
  });
  expect(response.status()).toBe(201);
}

/** Creates a category through the API, like {@link createProduct}. */
export async function createCategory(page: Page, category: Record<string, unknown>): Promise<void> {
  const token = (await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')?.value ?? '';
  const response = await page.request.post('/api/v1/categories', {
    data: category,
    headers: { 'X-XSRF-TOKEN': token },
  });
  expect(response.status()).toBe(201);
}
