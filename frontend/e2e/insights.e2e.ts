import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { createProduct, signUp, uniqueEmail } from './support';

async function expectAccessible(page: Page): Promise<void> {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);
}

test('insights: searches, demand gaps, agent activity and the approval rate', async ({
  page,
  request,
}) => {
  test.setTimeout(90_000);
  await signUp(page, 'Insight Traders', uniqueEmail());
  await createProduct(page, {
    sku: 'PVC-20',
    name: 'PVC pipe 20 mm',
    category: 'Pipes',
    unit: 'm',
    price: '185.50',
    stockQty: 50,
  });

  // Nothing has happened yet.
  await page.getByRole('link', { name: 'Insights', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Insights', level: 1 })).toBeVisible();
  await expect(page.getByText('No searches with results in this period.')).toBeVisible();
  await expect(page.getByText('Every search found something.')).toBeVisible();
  await expectAccessible(page);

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

  const found = await (await callTool('search_products', { query: 'pvc pipe' })).text();
  const productId = /"id\\?":\\?"([0-9a-f-]{36})/.exec(found)?.[1] ?? '';
  expect(productId).not.toBe('');
  await callTool('search_products', { query: 'gold bars' });
  await callTool('search_products', { category: 'Pipes', maxPrice: '1' });
  await callTool('request_quote', { buyerRef: 'PO-1', items: [{ productId, quantity: 2 }] });

  // The supplier approves the quote.
  await page.getByRole('link', { name: 'Quotes', exact: true }).click();
  const quote = page.locator('.quote').first();
  await quote.getByRole('button', { name: /Acme buyer/ }).click();
  await quote.getByRole('button', { name: 'Approve…' }).click();
  await quote.getByRole('button', { name: 'Approve quote' }).click();
  await expect(quote.locator('.detail')).toContainText('Approved total');

  await page.getByRole('link', { name: 'Insights', exact: true }).click();
  await expect(page.getByRole('cell', { name: 'pvc pipe', exact: true })).toBeVisible();
  await expect(page.getByRole('cell', { name: 'gold bars', exact: true })).toBeVisible();
  await expect(page.getByRole('cell', { name: 'Any product In Pipes' })).toBeVisible();
  await expect(page.getByRole('rowheader', { name: 'Acme buyer' })).toBeVisible();
  await expect(page.locator('.numbers div').nth(3)).toContainText('100%');
  await expectAccessible(page);

  await page.getByRole('radio', { name: 'Last 7 days' }).click();
  await expect(page.getByRole('cell', { name: 'pvc pipe', exact: true })).toBeVisible();

  // The Dashboard shows the same, for the last 7 days.
  await page.getByRole('link', { name: 'Dashboard', exact: true }).click();
  await expect(page.getByRole('heading', { name: /Agent activity/ })).toBeVisible();
  await expect(page.locator('.numbers dd').nth(2)).toHaveText('1');
  await page.getByRole('link', { name: 'See all insights' }).click();
  await expect(page.getByRole('heading', { name: 'Insights', level: 1 })).toBeVisible();
});
