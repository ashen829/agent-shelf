import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { createProduct, signUp, uniqueEmail } from './support';

async function expectAccessible(page: Page): Promise<void> {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);
}

test('quotes: an agent asks for a quote over MCP and the supplier reads it in the inbox', async ({
  page,
  request,
}) => {
  test.setTimeout(90_000);
  await signUp(page, 'Quote Traders', uniqueEmail());
  await createProduct(page, {
    sku: 'PVC-20',
    name: 'PVC pipe 20 mm',
    category: 'Pipes',
    unit: 'm',
    price: '185.50',
    stockQty: 5,
  });

  // The inbox starts empty.
  await page.getByRole('link', { name: 'Quotes', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Quotes', level: 1 })).toBeVisible();
  await expect(page.getByText('No quotes yet')).toBeVisible();
  await expectAccessible(page);

  // Create an agent key.
  await page.getByRole('link', { name: 'Agent access', exact: true }).click();
  await page.getByLabel('Name', { exact: true }).fill('Acme buyer');
  await page.getByRole('button', { name: 'Create key' }).click();
  const created = page.getByRole('group', { name: 'Key for Acme buyer' });
  const key = await created.getByLabel('Agent key').inputValue();

  const callTool = async (name: string, args: Record<string, unknown>) =>
    request.post('/mcp', {
      headers: {
        Authorization: `Bearer ${key}`,
        Accept: 'application/json, text/event-stream',
        'Content-Type': 'application/json',
      },
      data: { jsonrpc: '2.0', id: 1, method: 'tools/call', params: { name, arguments: args } },
    });

  const found = await (await callTool('search_products', { query: 'pvc pipe' })).text();
  const productId = /"id\\?":\\?"([0-9a-f-]{36})/.exec(found)?.[1] ?? '';
  expect(productId).not.toBe('');

  // Ask for 10 units while only 5 are in stock: accepted, and flagged.
  const asked = await callTool('request_quote', {
    buyerRef: 'PO-1001',
    items: [{ productId, quantity: 10 }],
    notes: 'Please <b>hurry</b>',
  });
  expect(asked.status()).toBe(200);
  const text = await asked.text();
  expect(text).toContain('PENDING');
  expect(text).toContain('1855.0000');

  // The same request again returns the same quote.
  const again = await callTool('request_quote', {
    buyerRef: 'PO-1001',
    items: [{ productId, quantity: 10 }],
    notes: 'Please <b>hurry</b>',
  });
  expect(again.status()).toBe(200);

  // The dashboard puts the waiting quote first, and the menu counts it.
  await page.getByRole('link', { name: 'Dashboard', exact: true }).click();
  const waiting = page.getByRole('region', { name: 'Quotes waiting for your answer' });
  await expect(waiting.getByRole('link', { name: /Acme buyer/ })).toContainText('1,855.00');
  const quotesLink = page.getByRole('link', { name: 'Quotes', exact: true });
  await expect(quotesLink).toHaveAccessibleDescription('1 quote waits for your answer');
  await expectAccessible(page);

  // The supplier sees one quote with the right total.
  await quotesLink.click();
  const quotes = page.locator('.quote');
  await expect(quotes).toHaveCount(1);
  await expect(quotes.first()).toContainText('Acme buyer');
  await expect(quotes.first()).toContainText('Waiting for you');
  await expect(quotes.first()).toContainText('1,855.00');

  await quotes.first().getByRole('button').click();
  const detail = quotes.first().locator('.detail');
  await expect(detail).toContainText('PO-1001');
  await expect(detail).toContainText('Only 5 in stock');
  await expect(detail).toContainText('more than you had in stock');
  await expect(detail.locator('.notes')).toHaveText('Please <b>hurry</b>');
  await expectAccessible(page);

  // Filters.
  await page.getByRole('radio', { name: 'Approved' }).click();
  await expect(page.getByText('No quotes with this status.')).toBeVisible();
  await page.getByRole('radio', { name: 'Waiting for you' }).click();
  await expect(quotes).toHaveCount(1);

  // Approve with changes: 8 units at 170 instead of 10 at 185.50.
  await quotes
    .first()
    .getByRole('button', { name: /Acme buyer/ })
    .click();
  await detail.getByRole('button', { name: 'Approve…' }).click();
  await detail.getByLabel('Quantity of PVC-20').fill('8');
  await detail.getByLabel('Unit price of PVC-20').fill('170');
  await expect(detail.locator('.total-line')).toContainText('1,360.00');
  await detail.getByLabel('Message for the agent').fill('Delivery on Friday');
  await expectAccessible(page);
  await detail.getByRole('button', { name: 'Approve quote' }).click();
  await expect(detail).toContainText('Approved total');
  await expect(detail).toContainText('Your message');
  await expect(detail.getByRole('button', { name: 'Approve…' })).toHaveCount(0);

  // The agent sees the supplier's offer.
  const quoteId = /"quoteId\\?":\\?"([0-9a-f-]{36})/.exec(text)?.[1] ?? '';
  expect(quoteId).not.toBe('');
  const status = await (await callTool('get_quote_status', { quoteId })).text();
  expect(status).toContain('APPROVED');
  expect(status).toContain('1360.0000');
  expect(status).toContain('Delivery on Friday');

  await page.getByRole('radio', { name: 'Approved' }).click();
  await expect(quotes).toHaveCount(1);
  await expectAccessible(page);
});

test('quotes: the supplier rejects a quote with a reason and the agent sees it', async ({
  page,
  request,
}) => {
  test.setTimeout(90_000);
  await signUp(page, 'Reject Traders', uniqueEmail());
  await createProduct(page, {
    sku: 'ELB-20',
    name: 'Elbow 20 mm',
    category: 'Fittings',
    unit: 'pcs',
    price: '50',
    stockQty: 100,
  });
  await page.getByRole('link', { name: 'Agent access', exact: true }).click();
  await page.getByLabel('Name', { exact: true }).fill('Acme buyer');
  await page.getByRole('button', { name: 'Create key' }).click();
  const key = await page
    .getByRole('group', { name: 'Key for Acme buyer' })
    .getByLabel('Agent key')
    .inputValue();
  const callTool = async (name: string, args: Record<string, unknown>) =>
    request.post('/mcp', {
      headers: {
        Authorization: `Bearer ${key}`,
        Accept: 'application/json, text/event-stream',
        'Content-Type': 'application/json',
      },
      data: { jsonrpc: '2.0', id: 1, method: 'tools/call', params: { name, arguments: args } },
    });
  const found = await (await callTool('search_products', { query: 'elbow' })).text();
  const productId = /"id\\?":\\?"([0-9a-f-]{36})/.exec(found)?.[1] ?? '';
  const asked = await (
    await callTool('request_quote', { buyerRef: 'PO-2', items: [{ productId, quantity: 4 }] })
  ).text();
  const quoteId = /"quoteId\\?":\\?"([0-9a-f-]{36})/.exec(asked)?.[1] ?? '';
  expect(quoteId).not.toBe('');

  await page.getByRole('link', { name: 'Quotes', exact: true }).click();
  const quote = page.locator('.quote').first();
  await quote.getByRole('button', { name: /Acme buyer/ }).click();
  const detail = quote.locator('.detail');
  await detail.getByRole('button', { name: 'Reject…' }).click();
  await expect(detail.getByRole('button', { name: 'Reject quote' })).toBeDisabled();
  await detail.getByLabel('Reason for the agent').fill('Out of stock until May');
  await expectAccessible(page);
  await detail.getByRole('button', { name: 'Reject quote' }).click();
  await expect(detail).toContainText('Your reason');
  await expect(quote).toContainText('Rejected');

  const status = await (await callTool('get_quote_status', { quoteId })).text();
  expect(status).toContain('REJECTED');
  expect(status).toContain('Out of stock until May');
});
