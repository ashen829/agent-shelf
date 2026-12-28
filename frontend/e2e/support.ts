import AxeBuilder from '@axe-core/playwright';
import { expect, type Page } from '@playwright/test';
import zlib from 'node:zlib';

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

/** The ID of the newest email to this address with this subject, or nothing. */
export async function newestEmail(page: Page, to: string, subject: string): Promise<string> {
  const response = await page.request.get(`${MAILPIT}/api/v1/search`, {
    params: { query: `to:"${to}" subject:"${subject}"` },
  });
  return ((await response.json()) as MailpitSearch).messages[0]?.ID ?? '';
}

/**
 * The text of the newest email to this address with this subject, waiting for it to arrive. Pass
 * the ID of an earlier one to wait for a newer.
 */
export async function emailText(
  page: Page,
  to: string,
  subject: string,
  after = '',
): Promise<string> {
  let id = '';
  await expect
    .poll(
      async () => {
        id = await newestEmail(page, to, subject);
        return id !== '' && id !== after;
      },
      { message: `an email "${subject}" to ${to} in Mailpit (${MAILPIT})`, timeout: 15_000 },
    )
    .toBe(true);
  const message = await page.request.get(`${MAILPIT}/api/v1/message/${id}`);
  return ((await message.json()) as { Text: string }).Text;
}

/** WCAG 2.1 A and AA rules: contrast, labels, landmarks, names of buttons and links, and more. */
export async function expectNoViolations(page: Page): Promise<void> {
  // Contrast is only right once messages, dialogs and menus have faded in.
  await page.evaluate(() =>
    Promise.all(
      document
        .getAnimations()
        .filter((a) => a.effect?.getComputedTiming().endTime !== Infinity)
        .map((a) => a.finished.catch(() => undefined)),
    ),
  );
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  const summary = results.violations.map(
    (v) =>
      `${v.id} (${v.impact}): ${v.help} — ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`,
  );
  expect(summary).toEqual([]);
}

/** The path of the link in the newest sign-up email, so it opens on whichever app is tested. */
export async function signupLink(page: Page, email: string): Promise<string> {
  const text = await emailText(page, email, 'Finish signing up for AgentShelf');
  const link = /https?:\/\/\S+\/verify-email#[A-Za-z0-9_-]+/.exec(text)?.[0] ?? '';
  expect(link, 'the sign-up link in the email').not.toBe('');
  const url = new URL(link);
  return url.pathname + url.hash;
}

/** The last step of every sign-up, on the page the emailed link opens. */
export async function choosePassword(page: Page, password = PASSWORD): Promise<void> {
  await page.getByLabel('Password').fill(password);
  // Only where the installation has terms (start-backend.sh sets them; the Docker stack doesn't).
  const terms = page.getByRole('checkbox', { name: /^I accept/ });
  if (await terms.count()) {
    await terms.check();
  }
  await page.getByRole('button', { name: 'Create account' }).click();
}

/** Signs up, opens the emailed link and chooses a password: ends signed in on the dashboard. */
export async function signUp(page: Page, company: string, email: string): Promise<void> {
  await submitSignup(page, company, email);
  await page.goto(await signupLink(page, email));
  await choosePassword(page);
  await expect(page.getByRole('heading', { name: `Welcome, ${company}` })).toBeVisible();
}

/** Fills and sends the sign-up form; the page then asks to check the email. */
export async function submitSignup(page: Page, company: string, email: string): Promise<void> {
  await page.goto('/signup');
  await page.getByLabel('Company name').fill(company);
  await page.getByRole('combobox', { name: 'Currency for your prices' }).click();
  await page.getByRole('option', { name: /^LKR/ }).click();
  await page.getByLabel('Email').fill(email);
  await page.getByRole('button', { name: 'Continue' }).click();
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

/**
 * A real PNG of one colour, made here so the tests need no image files: the server checks and
 * re-encodes every photo, so it must be a valid image.
 */
export function png(width: number, height: number, rgb: [number, number, number]): Buffer {
  const row = Buffer.alloc(1 + width * 3);
  for (let x = 0; x < width; x++) {
    row.set(rgb, 1 + x * 3);
  }
  const raw = Buffer.concat(Array.from({ length: height }, () => row));
  const chunk = (type: string, data: Buffer) => {
    const name = Buffer.from(type, 'ascii');
    const length = Buffer.alloc(4);
    length.writeUInt32BE(data.length);
    const crc = Buffer.alloc(4);
    crc.writeUInt32BE(zlib.crc32(Buffer.concat([name, data])));
    return Buffer.concat([length, name, data, crc]);
  };
  const header = Buffer.alloc(13);
  header.writeUInt32BE(width, 0);
  header.writeUInt32BE(height, 4);
  header.set([8, 2, 0, 0, 0], 8);
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', header),
    chunk('IDAT', zlib.deflateSync(raw)),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}
