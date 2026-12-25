import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { createProduct, signUp, uniqueEmail } from './support';

async function expectAccessible(page: Page): Promise<void> {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);
}

test('agent access: create a key, see it once, use it on the MCP server, then revoke it', async ({
  page,
  request,
}) => {
  test.setTimeout(90_000);
  await signUp(page, 'Agent Traders', uniqueEmail());
  await createProduct(page, {
    sku: 'PVC-20',
    name: 'PVC pipe 20 mm',
    category: 'Pipes',
    unit: 'm',
    price: '185.50',
    stockQty: 100,
  });

  // 1. The page is in the sidebar and starts empty.
  await page.getByRole('link', { name: 'Agent access', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Agent access', level: 1 })).toBeVisible();
  await expect(page.getByText('No keys yet')).toBeVisible();
  await expect(page.locator('.address')).toHaveText(/\/mcp$/);
  await expectAccessible(page);

  // 2. Create a key: it is shown once, in full.
  await page.getByLabel('Name', { exact: true }).fill('Acme buyer');
  await page.getByRole('button', { name: 'Create key' }).click();
  const created = page.getByRole('group', { name: 'Key for Acme buyer' });
  await expect(created).toBeVisible();
  const key = await created.getByLabel('Agent key').inputValue();
  expect(key).toMatch(/^ash_[A-Za-z0-9_-]{43}$/);
  await expect(created).toContainText("can't be shown again");
  await expectAccessible(page);

  // 3. An agent uses the key on the MCP server, with no browser session.
  const callTool = async (authorization: string, name: string, args: Record<string, unknown>) =>
    request.post('/mcp', {
      headers: {
        Authorization: authorization,
        Accept: 'application/json, text/event-stream',
        'Content-Type': 'application/json',
      },
      data: {
        jsonrpc: '2.0',
        id: 1,
        method: 'tools/call',
        params: { name, arguments: args },
      },
    });
  const search = (authorization: string) =>
    callTool(authorization, 'search_products', { query: 'pvc pipe' });
  const found = await search(`Bearer ${key}`);
  expect(found.status()).toBe(200);
  const body = await found.text();
  expect(body).toContain('PVC-20');
  expect(body).toContain('185.5000');
  expect((await search('Bearer ash_' + 'A'.repeat(43))).status()).toBe(401);
  // The agent asks for the price of two units of the product it found.
  const productId = /"id\\?":\\?"([0-9a-f-]{36})/.exec(body)?.[1] ?? '';
  expect(productId).not.toBe('');
  const priced = await callTool(`Bearer ${key}`, 'get_price', { productId, quantity: 2 });
  expect(priced.status()).toBe(200);
  expect(await priced.text()).toContain('371.0000');

  // 4. Dismiss it: the list shows only the first characters, never the key.
  await created.getByRole('button', { name: 'I have saved it' }).click();
  await expect(created).toHaveCount(0);
  const row = page.locator('tbody tr').filter({ hasText: 'Acme buyer' });
  await expect(row).toContainText(`${key.slice(0, 8)}…`);
  await expect(row).toContainText('Active');
  expect(await page.locator('body').innerText()).not.toContain(key);
  await page.reload();
  await expect(page.locator('tbody tr').filter({ hasText: 'Acme buyer' })).toContainText('Active');
  // The agent's calls above show as its last use.
  await expect(page.locator('tbody tr').filter({ hasText: 'Acme buyer' })).not.toContainText(
    'Never',
  );
  expect(await page.locator('body').innerText()).not.toContain(key);

  // 5. Revoke it: the agent is turned away at once.
  await page.getByRole('button', { name: 'Revoke Acme buyer' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Revoke', exact: true }).click();
  await expect(page.locator('tbody tr').filter({ hasText: 'Acme buyer' })).toContainText('Revoked');
  await expect(page.getByRole('button', { name: 'Revoke Acme buyer' })).toHaveCount(0);
  expect((await search(`Bearer ${key}`)).status()).toBe(401);
  await expectAccessible(page);
});
