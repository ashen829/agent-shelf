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
  await page.getByLabel('Name').fill('Acme buyer');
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

  // The supplier sees one quote with the right total.
  await page.getByRole('link', { name: 'Quotes', exact: true }).click();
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
  await page.getByRole('radio', { name: 'Approved' }).check();
  await expect(page.getByText('No quotes with this status.')).toBeVisible();
  await page.getByRole('radio', { name: 'Waiting for you' }).check();
  await expect(quotes).toHaveCount(1);
});
