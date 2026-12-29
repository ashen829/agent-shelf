import { expect, test, type Page } from '@playwright/test';
import { browseAndCompare } from './browsing';
import { connectAssistant, signUpBuyer } from './buyers';
import {
  createProduct,
  emailText,
  expectNoViolations,
  newestEmail,
  PASSWORD,
  signUp,
  uniqueEmail,
} from './support';

/** The first admin, invited when the backend starts (AGENTSHELF_ADMIN_EMAIL). */
const ROOT = process.env['E2E_ADMIN_EMAIL'] ?? 'root@agentshelf.test';

// One admin has one open login code at a time, so these tests run one after the other.
test.describe.configure({ mode: 'serial' });

function invitePath(text: string): string {
  const link = /https?:\/\/\S+(\/admin\/accept-invite#[A-Za-z0-9_-]+)/.exec(text);
  expect(link, 'the link in the invitation').not.toBeNull();
  return link![1];
}

async function choosePassword(page: Page, path: string): Promise<void> {
  await page.goto(path);
  await page.getByLabel('Password').fill(PASSWORD);
  await expect(page).toHaveURL('/admin/accept-invite');
  await page.getByRole('button', { name: 'Save password' }).click();
  await expect(page.getByText('Your password is saved.')).toBeVisible();
  await page.getByRole('link', { name: 'Log in' }).click();
}

async function logIn(page: Page, email: string): Promise<void> {
  const subject = 'Your AgentShelf login code';
  const before = await newestEmail(page, email, subject);
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Continue' }).click();
  await expect(page.getByRole('heading', { name: 'Enter your code' })).toBeVisible();
  const code = /^\d{6}$/m.exec(await emailText(page, email, subject, before))?.[0] ?? '';
  await page.getByLabel('Code').fill(code);
  await page.getByRole('button', { name: 'Log in' }).click();
}

/** Signs the first admin in, choosing a password first if this database is new. */
async function logInAsRoot(page: Page): Promise<void> {
  const invitation = await newestEmail(page, ROOT, 'Your invitation');
  await page.goto('/admin/login');
  // The page's first API call has set the CSRF cookie by now.
  await expect(page.getByRole('heading', { name: 'Staff log in' })).toBeVisible();
  if (invitation) {
    const text = await emailText(page, ROOT, 'Your invitation');
    const answer = await page.request.post('/api/v1/admin/auth/accept-invite', {
      data: { token: invitePath(text).split('#')[1], password: PASSWORD },
      headers: { 'X-XSRF-TOKEN': await csrf(page) },
    });
    // 422: the link was used by an earlier run, and the password is already chosen.
    expect([204, 422]).toContain(answer.status());
  }
  await logIn(page, ROOT);
}

async function csrf(page: Page): Promise<string> {
  return (await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')?.value ?? '';
}

/** Search, product, request and quotes on the buyer's pages, on a phone too. */
async function askOnTheWebsite(
  buyer: Page,
  supplierId: string,
  owner: string,
  sku: string,
): Promise<void> {
  const heading = (name: string) => buyer.getByRole('heading', { name, level: 1 });
  await buyer.goto(`/buyer/search?supplier=${supplierId}`);
  await expect(heading('Find products')).toBeVisible();
  await expectNoViolations(buyer);
  await buyer.getByLabel('What do you need?').pressSequentially('pvc pipe 20 m');
  await expect(buyer.getByRole('option', { name: 'PVC pipe 20 mm' })).toBeVisible();
  await expectNoViolations(buyer);
  await buyer.getByLabel('What do you need?').press('Enter');
  await expect(buyer.getByRole('option')).toHaveCount(0);
  await expect(buyer.getByText('Price by quote')).toBeVisible();
  await expectNoViolations(buyer);
  await buyer.getByRole('link', { name: 'PVC pipe 20 mm' }).click();
  await expect(heading('PVC pipe 20 mm')).toBeVisible();
  await expect(buyer.getByText('185.5')).toHaveCount(0);
  await expect(buyer.getByRole('button', { name: 'Check price' })).toHaveCount(0);
  // Saved for later: it is on the list after a reload, and leads back to the product.
  await buyer.getByRole('button', { name: 'Save for later' }).click();
  await expect(buyer.getByRole('button', { name: 'Remove from saved' })).toBeVisible();
  await buyer.getByRole('link', { name: 'Saved', exact: true }).click();
  await expect(heading('Saved products')).toBeVisible();
  await buyer.reload();
  await expect(buyer.getByText('Price by quote')).toBeVisible();
  await expectNoViolations(buyer);
  await buyer.getByRole('link', { name: 'PVC pipe 20 mm' }).click();
  // Less than the supplier sells at a time can't be asked for.
  await expect(buyer.getByText('Minimum order: 10')).toBeVisible();
  await expect(buyer.getByLabel('Quantity')).toHaveValue('10');
  await buyer.getByLabel('Quantity').fill('9');
  await buyer.getByRole('button', { name: 'Add to request' }).click();
  await expect(buyer.getByText('Enter a whole number from 10')).toBeVisible();
  await buyer.getByLabel('Quantity').fill('20');
  await buyer.getByRole('button', { name: 'Add to request' }).click();
  await expectNoViolations(buyer);

  // The chat finds it too, and changes the quantity in the request.
  await buyer.getByRole('link', { name: 'Chat', exact: true }).click();
  await buyer.getByLabel('Your question').fill(`Please ask for 30 ${sku}`);
  await buyer.getByRole('button', { name: 'Send' }).click();
  await expect(buyer.getByRole('heading', { name: 'Suggested request' })).toBeVisible();
  await expectNoViolations(buyer);
  await buyer.getByRole('button', { name: 'Add to your request' }).click();
  await expect(buyer.getByText('This is in your request.')).toBeVisible();

  // The request survives a reload.
  await buyer.getByRole('link', { name: 'Request (1)' }).click();
  await expect(heading('Your request')).toBeVisible();
  await buyer.setViewportSize({ width: 360, height: 780 });
  await buyer.reload();
  await expect(buyer.getByLabel('Quantity of PVC pipe 20 mm')).toHaveValue('30');
  await expectNoViolations(buyer);
  await buyer.getByLabel('Your reference').fill('WEB-1');
  await buyer.getByRole('button', { name: 'Ask for quotes' }).click();
  await expect(buyer.getByRole('heading', { name: 'Sent to 1 supplier' })).toBeVisible();
  await expect(buyer.getByRole('link', { name: 'Request', exact: true })).toBeVisible();

  // Quotes of the website and of the assistant are in one list.
  await buyer.getByRole('navigation').getByRole('link', { name: 'Quotes' }).click();
  await expect(buyer.getByText('Waiting for the supplier')).toHaveCount(1);
  await expectNoViolations(buyer);
  await buyer.getByRole('link', { name: /WEB-1/ }).click();
  await expect(buyer.getByText('gives the prices with the answer')).toBeVisible();
  await expectNoViolations(buyer);
  await buyer.getByRole('link', { name: '← Quotes' }).click();
  await buyer.getByRole('link', { name: /PO-1/ }).click();
  await expect(buyer.getByText('Nothing is ordered yet')).toBeVisible();
  await expect(buyer.getByRole('link', { name: owner })).toBeVisible();
  await expectNoViolations(buyer);

  // Asking again only fills the request: the buyer checks it and sends it. Then the lists are tidied.
  await buyer.getByRole('button', { name: 'Request again' }).click();
  await expect(heading('Your request')).toBeVisible();
  await expect(buyer.getByLabel('Quantity of PVC pipe 20 mm')).toBeVisible();
  await buyer.getByRole('button', { name: 'Remove PVC pipe 20 mm' }).click();
  await buyer.getByRole('link', { name: 'Saved', exact: true }).click();
  await expect(buyer.getByRole('button', { name: 'Add to request' })).toBeVisible();
  await expectNoViolations(buyer);
  const overflow = await buyer.evaluate(
    () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
  );
  expect(overflow, 'saved products scroll sideways').toBeLessThanOrEqual(0);
  await buyer.getByRole('button', { name: 'Remove PVC pipe 20 mm' }).click();
  await expect(buyer.getByRole('heading', { name: 'Nothing saved yet' })).toBeVisible();
}

/** Buyer and supplier write to each other on WEB-1, and the buyer accepts the second offer. */
async function bargain(supplier: Page, buyer: Page, sku: string): Promise<void> {
  await buyer.goto('/buyer/quotes');
  await buyer.getByRole('link', { name: /WEB-1/ }).click();
  await buyer.getByLabel(/^Write to /).fill('Is it <b>UV</b> proof?');
  await buyer.getByRole('button', { name: 'Send message' }).click();
  await expect(buyer.getByRole('log')).toContainText('Is it <b>UV</b> proof?');
  await expectNoViolations(buyer);

  // The supplier sees that there is something new, answers and offers less.
  await supplier.goto('/quotes');
  await expect(
    supplier.getByRole('link', { name: 'Quotes', exact: true }),
  ).toHaveAccessibleDescription('1 quote waits for your answer, 1 quote has new messages');
  await supplier.getByRole('radio', { name: 'New messages' }).click();
  await supplier.getByRole('button', { name: /1 new message/ }).click();
  await expect(supplier.getByRole('log')).toContainText('Is it <b>UV</b> proof?');
  await expectNoViolations(supplier);
  await supplier.getByLabel(/^Write to /).fill('Yes, it is.');
  await supplier.getByRole('button', { name: 'Send message' }).click();
  await expect(supplier.getByRole('log')).toContainText('Yes, it is.');
  await expect(supplier.getByText('1 new message')).toHaveCount(0);
  const offer = async (from: string, quantity: string, price: string) => {
    await supplier.getByRole('button', { name: from }).click();
    await supplier.getByLabel(`Quantity of ${sku}`).fill(quantity);
    await supplier.getByLabel(`Unit price of ${sku}`).fill(price);
    await supplier.getByRole('button', { name: 'Send offer' }).click();
    await expect(supplier.getByText('Offered total')).toBeVisible();
    await expect(supplier.locator('tfoot')).toContainText(price);
  };
  await offer('Make an offer…', '1', '180');
  await expectNoViolations(supplier);
  // On a phone the table scrolls inside the quote, and nothing is cut off.
  await supplier.setViewportSize({ width: 360, height: 780 });
  const card = await supplier.locator('.quote', { has: supplier.locator('.detail') }).boundingBox();
  expect(card!.x + card!.width).toBeLessThanOrEqual(360);
  await expectNoViolations(supplier);
  await supplier.setViewportSize({ width: 1280, height: 720 });

  // The buyer looks at it, but the supplier changes it first: only what was seen can be accepted.
  await buyer.reload();
  await expect(buyer.getByText('you asked for 30')).toBeVisible();
  await expect(buyer.getByRole('log')).toContainText('Yes, it is.');
  await expectNoViolations(buyer);
  await offer('Change offer…', '1', '175');
  await buyer.getByRole('button', { name: 'Accept offer' }).click();
  await expect(buyer.getByRole('alert')).toContainText('just changed this quote');
  await expect(buyer.locator('tfoot')).toContainText('175');
  // Cancelling the question changes nothing.
  await buyer.getByRole('button', { name: 'Decline…' }).click();
  await expect(buyer.getByRole('dialog')).toBeVisible();
  await expectNoViolations(buyer);
  await buyer.getByRole('button', { name: 'Cancel' }).click();
  await buyer.getByRole('button', { name: 'Accept offer' }).click();
  await expect(buyer.getByText('You accepted the supplier’s offer.')).toBeVisible();
  await expectNoViolations(buyer);
  await supplier.reload();
  await supplier
    .getByRole('button', { name: /Hotel Blue/ })
    .first()
    .click();
  await expect(supplier.getByText('Buyer accepted')).toBeVisible();
}

/**
 * The public shop, without an account: search, product and supplier. The supplier hides its prices
 * from buyers, so visitors don't see them either. Returns the product's address.
 */
async function lookAround(
  visitor: Page,
  buyer: Page,
  company: string,
  sku: string,
): Promise<string> {
  await visitor.goto('/');
  await visitor.getByRole('combobox', { name: 'Search products' }).fill(`${company} ${sku}`);
  await visitor.getByRole('button', { name: 'Search', exact: true }).click();
  await expect(visitor).toHaveURL(/\/shop\?q=/);
  await expect(visitor.getByRole('heading', { name: 'No products match' })).toBeVisible();
  await expectNoViolations(visitor);

  // Names are offered while typing, and the keyboard can choose one.
  const box = visitor.getByRole('combobox', { name: 'Search products' });
  await box.fill('');
  await box.pressSequentially('pvc pipe 20 m');
  await expect(visitor.getByRole('option', { name: 'PVC pipe 20 mm' })).toBeVisible();
  await expectNoViolations(visitor);
  await box.press('ArrowDown');
  await box.press('Enter');
  await expect(visitor).toHaveURL(/\/shop\?(q|category)=/);
  // The address looked like this before too: only the new results say that the search has run.
  await expect(visitor.getByRole('heading', { name: 'No products match' })).toHaveCount(0);
  await expect(visitor.getByRole('option')).toHaveCount(0);

  await box.fill(sku);
  await visitor.keyboard.press('Enter');
  await expect(visitor.getByText('1 product', { exact: true })).toBeVisible();
  await expect(visitor.getByText('Price by quote')).toBeVisible();
  await expectNoViolations(visitor);
  // The supplier doesn't tell what is in stock, so the filter leaves its product out.
  await visitor.goto(`/shop?q=${sku}&stock=1`);
  await expect(visitor.getByRole('heading', { name: 'No products match' })).toBeVisible();
  await visitor.getByRole('button', { name: 'Remove filter In stock' }).click();
  await visitor.getByRole('link', { name: 'PVC pipe 20 mm' }).click();

  await expect(visitor.getByRole('heading', { name: 'PVC pipe 20 mm', level: 1 })).toBeVisible();
  await expect(visitor).toHaveTitle(/PVC pipe 20 mm/);
  await expect(visitor.getByText('185.5')).toHaveCount(0);
  await expect(visitor.getByText('In stock', { exact: true })).toHaveCount(0);
  await expectNoViolations(visitor);
  const product = new URL(visitor.url()).pathname;

  await visitor.getByRole('link', { name: 'Ask for a quote' }).click();
  await expect(visitor).toHaveURL(/\/buyer\/login\?returnUrl=/);
  await visitor.goBack();
  await buyer.goto(product);
  await buyer.getByRole('link', { name: 'Ask for a quote' }).click();
  await expect(buyer.getByRole('button', { name: 'Add to request' })).toBeVisible();

  await visitor.setViewportSize({ width: 360, height: 780 });
  await visitor.getByRole('main').getByRole('link', { name: company }).click();
  await expect(visitor.getByRole('heading', { name: company, level: 1 })).toBeVisible();
  await expect(visitor.getByRole('link', { name: 'PVC pipe 20 mm' })).toBeVisible();
  for (const path of ['', '/shop', '/shop/categories', '/shop/suppliers', product]) {
    if (path) {
      await visitor.goto(path);
      await expect(visitor.getByRole('progressbar')).toHaveCount(0);
    }
    await expect(visitor.getByRole('heading', { level: 1 })).toBeVisible();
    await expectNoViolations(visitor);
    const overflow = await visitor.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
    );
    expect(overflow, `${path} scrolls sideways`).toBeLessThanOrEqual(0);
  }
  return product;
}

test('staff check a supplier, suspend it, and invite and disable an admin', async ({
  page,
  browser,
}) => {
  test.setTimeout(240_000);
  const company = `Lanka Pipes ${crypto.randomUUID().slice(0, 8)}`;
  const owner = uniqueEmail();
  const sku = `PVC-${crypto.randomUUID().slice(0, 8)}`;
  const supplier = await (await browser.newContext()).newPage();
  await signUp(supplier, company, owner);
  await createProduct(supplier, {
    sku,
    name: 'PVC pipe 20 mm',
    price: '185.50',
    stockQty: 10,
    minOrderQty: 10,
  });
  const headers = { 'X-XSRF-TOKEN': await csrf(supplier) };
  const saved = await supplier.request.put('/api/v1/listing', {
    headers,
    data: {
      name: company,
      website: 'example.com',
      registrationNumber: 'PV 1',
      summary: 'Pipes.',
      city: 'Colombo',
      country: 'LK',
      contactEmail: owner,
      pricesVisible: false,
      stockVisible: false,
      locationsVisible: false,
      visitorsAllowed: true,
      visitorsSeePrices: true,
      version: null,
    },
  });
  expect(saved.status()).toBe(200);
  const { version } = (await saved.json()) as { version: number };
  const sent = await supplier.request.post('/api/v1/listing/submit', {
    headers,
    data: { version },
  });
  expect(sent.status()).toBe(200);

  // A supplier is nobody here.
  await supplier.goto('/admin/listings');
  await expect(supplier).toHaveURL(/\/admin\/login/);
  await expectNoViolations(supplier);

  await logInAsRoot(page);
  await expect(page.getByRole('heading', { name: 'Listings', level: 1 })).toBeVisible();
  await page.getByLabel('Company name').fill(company);
  await page.getByRole('button', { name: 'Search' }).click();
  await expectNoViolations(page);
  await page.getByRole('link', { name: company }).click();

  await expect(page.getByText('PVC pipe 20 mm')).toBeVisible();
  await expect(page.getByText('185.5')).toHaveCount(0);
  await expectNoViolations(page);
  await expect(page.getByRole('button', { name: 'Approve' })).toBeDisabled();
  for (const box of await page.getByRole('checkbox').all()) {
    await box.check();
  }
  await page.getByRole('button', { name: 'Approve' }).click();
  await expect(page.getByText('Public', { exact: true })).toBeVisible();
  expect(await emailText(supplier, owner, 'Your listing is public')).toContain(company);

  // A buyer's assistant finds the product and asks for a quote. No price is told.
  const buyer = await (await browser.newContext()).newPage();
  await signUpBuyer(buyer);
  const callTool = await connectAssistant(buyer);
  const me = await (await supplier.request.get('/api/v1/auth/me')).json();
  const found = await callTool('search_products', { query: 'pvc', supplierId: me.supplier.id });
  expect(found.structuredContent.products).toHaveLength(1);
  const asked = await callTool('request_quote', {
    buyerRef: 'PO-1',
    items: [{ productId: found.structuredContent.products[0].id, quantity: 10 }],
  });
  const [quote] = asked.structuredContent.quotes;
  expect(quote.status).toBe('PENDING');
  expect(JSON.stringify([found, asked])).not.toMatch(/185\.5|1855\.0/);

  // The supplier sees who asks, approves, and the buyer gets the price and the address.
  await supplier.goto('/quotes');
  await supplier.getByRole('button', { name: /Hotel Blue/ }).click();
  await expect(supplier.getByText('Nadia Perera')).toBeVisible();
  await expect(supplier.getByText('You give prices by quote only')).toBeVisible();
  await expectNoViolations(supplier);
  await supplier.getByRole('button', { name: 'Approve…' }).click();
  const decided = supplier.waitForResponse((r) => r.url().endsWith('/approve'));
  await supplier.getByRole('button', { name: 'Approve quote' }).click();
  expect((await decided).status()).toBe(200);
  const answered = await callTool('get_quote_status', { quoteId: quote.quoteId });
  expect(answered.structuredContent.status).toBe('APPROVED');
  expect(answered.structuredContent.subtotal.amount).toBe('1855.0000');
  expect(answered.structuredContent.seller.contactEmail).toBe(owner);

  // The same buyer does it on the website, without an assistant.
  await askOnTheWebsite(buyer, me.supplier.id, owner, sku);
  await bargain(supplier, buyer, sku);

  // The supplier allows visitors: they find the product, but no price or stock.
  const visitor = await (await browser.newContext()).newPage();
  await visitor.goto('/chat');
  await visitor.getByLabel('Your question').fill(`Please find ${sku}`);
  await visitor.getByRole('button', { name: 'Send' }).click();
  await expect(visitor.getByRole('list', { name: 'Products' })).toContainText('PVC pipe 20 mm');
  await expect(visitor.getByText('to see prices and stock')).toBeVisible();
  await visitor.getByLabel('Your question').fill(`Please ask for 5 ${sku}`);
  await visitor.getByRole('button', { name: 'Send' }).click();
  await expect(visitor.getByText('To send this, create a free buyer account')).toBeVisible();
  await expectNoViolations(visitor);

  const product = await lookAround(visitor, buyer, company, sku);
  await browseAndCompare(supplier, visitor, buyer);

  await page.getByRole('button', { name: 'Suspend listing' }).click();
  await page.getByLabel('Reason').fill('Reported by buyers.');
  // Contrast is only right once the dialog has faded in.
  await expect(page.locator('.mat-mdc-dialog-inner-container')).toHaveCSS('opacity', '1');
  await expectNoViolations(page);
  await page.getByRole('button', { name: 'Suspend', exact: true }).click();
  await expect(page.getByText('Suspended', { exact: true })).toBeVisible();
  await visitor.goto(product);
  await expect(visitor.getByRole('alert')).toBeVisible();
  await expect(visitor.getByText('PVC pipe 20 mm')).toHaveCount(0);
  await supplier.goto('/marketplace');
  await expect(supplier.getByText('Reported by buyers.')).toBeVisible();

  for (const name of ['Reports', 'Buyers']) {
    await page.getByRole('link', { name, exact: true }).click();
    await expect(page.getByRole('heading', { name, level: 1 })).toBeVisible();
    await expect(page.getByRole('progressbar')).toHaveCount(0);
    await expectNoViolations(page);
  }

  // A second admin joins, and is out the moment they are disabled.
  const colleague = `staff-${crypto.randomUUID()}@agentshelf.test`;
  await page.getByRole('link', { name: 'Admins' }).click();
  await expect(page.getByRole('heading', { name: 'Admins', level: 1 })).toBeVisible();
  await page.getByLabel('Email').fill(colleague);
  await page.getByRole('button', { name: 'Send invitation' }).click();
  await expect(page.getByText(`Invitation sent to ${colleague}.`)).toBeVisible();
  await expectNoViolations(page);
  const second = await (await browser.newContext()).newPage();
  await choosePassword(second, invitePath(await emailText(second, colleague, 'Your invitation')));
  await logIn(second, colleague);
  await expect(second.getByRole('heading', { name: 'Listings', level: 1 })).toBeVisible();

  const { items } = (await (await page.request.get('/api/v1/admin/log?size=100')).json()) as {
    items: { targetId: string; targetName: string }[];
  };
  const id = items.find((i) => i.targetName === colleague)!.targetId;
  const disabled = await page.request.post(`/api/v1/admin/admins/${id}/disable`, {
    data: { reason: 'Left the company.' },
    headers: { 'X-XSRF-TOKEN': await csrf(page) },
  });
  expect(disabled.status()).toBe(204);
  await second.getByRole('link', { name: 'Log', exact: true }).click();
  await expect(second).toHaveURL(/\/admin\/login/);

  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole('link', { name: 'Log', exact: true }).click();
  await expect(page.getByText(`Disabled an admin: ${colleague}`)).toBeVisible();
  await expect(page.getByText(`Suspended a listing: ${company}`)).toBeVisible();
  await expectNoViolations(page);
  await page.getByRole('button', { name: 'Log out' }).click();
  await expect(page).toHaveURL('/admin/login');
});
