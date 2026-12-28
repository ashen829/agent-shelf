import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { createCategory, createProduct, signUp, uniqueEmail } from './support';

async function expectAccessible(page: Page): Promise<void> {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);
}

function product(sku: string, name: string, category: string | null, price = '100') {
  return { sku, name, category, unit: 'pcs', price, stockQty: 10 };
}

test('review AI suggestions: approve one, reject one, approve the rest', async ({ page }) => {
  // The backend started by Playwright uses a fake AI model (profile `e2e`). A real stack, such as
  // the Docker one, would call Claude and cost money.
  test.skip(!!process.env['E2E_BASE_URL'], 'Needs the fake AI model of the e2e profile');
  test.setTimeout(60_000);
  await signUp(page, 'Review Traders', uniqueEmail());
  await createProduct(page, product('PVC-20', 'PVC PIPE 20MM', 'Pipes'));
  await createProduct(page, product('TAPE-1', 'PTFE TAPE', null));
  await createProduct(page, product('VLV-1', 'BRASS VALVE', 'Valves'));
  await createProduct(page, product('GATE-1', 'Gate valve', 'Valves'));

  // 1. Ask for suggestions from the catalog page.
  await page.goto('/catalog');
  await page.getByRole('button', { name: 'Suggest fixes' }).click();
  await expect(page.getByRole('link', { name: 'Review suggestions' })).toBeVisible({
    timeout: 30_000,
  });
  await expect(page.getByRole('status').first()).toContainText('4 suggestions are ready');

  // 2. The review page lists them by product.
  await page.getByRole('link', { name: 'Review suggestions' }).click();
  await expect(page.getByRole('heading', { name: 'AI suggestions', level: 1 })).toBeVisible();
  await expect(page.getByRole('radio', { name: /To review\s+\(4\)/ })).toBeChecked();
  await expect(page.getByRole('region', { name: /PVC-20/ })).toContainText('Pvc pipe 20mm');
  await expectAccessible(page);

  // 3. Approve one suggestion: the product changes.
  await page.getByRole('button', { name: 'Approve name of PVC-20' }).click();
  await expect(page.getByText('Approved the name of PVC-20.')).toBeVisible();
  await expect(page.getByRole('radio', { name: /To review\s+\(3\)/ })).toBeVisible();
  await expect(page.getByRole('region', { name: /PVC-20/ })).toHaveCount(0);

  // 4. Reject one: nothing changes.
  await page.getByRole('button', { name: 'Reject category of TAPE-1' }).click();
  await expect(page.getByRole('radio', { name: /To review\s+\(2\)/ })).toBeVisible();

  // 5. Approve everything that is left, after a question.
  await page.getByRole('button', { name: /^Approve all \(2\)/ }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Approve all' }).click();
  await expect(page.getByText('Approved 2 suggestions.')).toBeVisible();
  await expect(page.getByText('Nothing left to review')).toBeVisible();
  await page.getByRole('radio', { name: /Approved/ }).click();
  await expect(page.getByRole('radio', { name: /Approved\s+\(3\)/ })).toBeChecked();
  await expect(page.getByRole('region', { name: /TAPE-1/ })).toContainText('Ptfe tape');

  // 6. The catalog shows the approved changes and keeps the rejected one out.
  await page.getByRole('link', { name: '← Catalog' }).click();
  await expect(page.getByRole('row', { name: /PVC-20/ })).toContainText('Pvc pipe 20mm');
  await expect(page.getByRole('row', { name: /TAPE-1/ })).toContainText('Ptfe tape');
  await expect(page.getByRole('row', { name: /TAPE-1/ })).not.toContainText('General');
  await expect(page.getByRole('row', { name: /VLV-1/ })).toContainText('Brass valve');
  await expect(page.getByRole('row', { name: /GATE-1/ })).toContainText('Gate valve');
});

test('flags: a possible duplicate and a price of zero, and dismissing one', async ({ page }) => {
  test.skip(!!process.env['E2E_BASE_URL'], 'Needs the fake AI model of the e2e profile');
  test.setTimeout(60_000);
  await signUp(page, 'Flag Traders', uniqueEmail());
  await createProduct(page, product('GV-1', 'Gate valve 1 inch', 'Valves'));
  await createProduct(page, product('GV-2', 'gate valve 1 inch', 'Valves'));
  await createProduct(page, product('GV-3', 'Gate valve 2 inch', 'Valves'));
  await createProduct(page, product('FREE-1', 'Free sample', 'Samples', '0'));

  // Nothing to fix in the names, so the check finds no suggestions, only flags.
  await page.goto('/catalog');
  await page.getByRole('button', { name: 'Suggest fixes' }).click();
  await expect(page.getByRole('status').first()).toContainText('No fixes needed', {
    timeout: 30_000,
  });
  await page
    .getByRole('navigation', { name: 'Main' })
    .getByRole('link', { name: 'AI suggestions' })
    .click();
  await expect(page.locator('.summary')).toContainText('It cost less than $0.0001');

  await page.getByRole('radio', { name: /Flags\s+\(2\)/ }).click();
  await expect(page.getByRole('radio', { name: /To look at\s+\(2\)/ })).toBeChecked();
  const duplicate = page.locator('.flag', { hasText: 'Possible duplicate' });
  await expect(duplicate).toContainText('is 100% like');
  await expect(page.locator('.flag', { hasText: 'Odd price' })).toContainText('The price is 0.');
  // 1 inch and 2 inch gate valves are different products.
  await expect(page.locator('.flag')).toHaveCount(2);
  await expectAccessible(page);

  await page.getByRole('button', { name: /Dismiss possible duplicate/ }).click();
  await expect(page.getByRole('radio', { name: /To look at\s+\(1\)/ })).toBeVisible();
  await expect(page.getByRole('radio', { name: /Dismissed\s+\(1\)/ })).toBeVisible();
  await expect(page.locator('.flag')).toHaveCount(1);

  // Flags change nothing: both gate valves are still in the catalog.
  await page
    .getByRole('navigation', { name: 'Main' })
    .getByRole('link', { name: 'Catalog' })
    .click();
  await expect(page.getByRole('row', { name: /GV-1/ })).toBeVisible();
  await expect(page.getByRole('row', { name: /GV-2/ })).toBeVisible();
});

test('approve a value for an empty custom field', async ({ page }) => {
  test.skip(!!process.env['E2E_BASE_URL'], 'Needs the fake AI model of the e2e profile');
  test.setTimeout(60_000);
  await signUp(page, 'Field Traders', uniqueEmail());
  await createCategory(page, {
    name: 'Vehicles',
    fields: [
      {
        key: 'transmission',
        label: 'Transmission',
        type: 'CHOICE',
        required: false,
        choices: ['Automatic', 'Manual'],
      },
    ],
  });
  await createProduct(page, product('CAR-1', 'Corolla 2015 automatic', 'Vehicles'));

  await page.goto('/catalog');
  await page.getByRole('button', { name: 'Suggest fixes' }).click();
  await page.getByRole('link', { name: 'Review suggestions' }).click({ timeout: 30_000 });
  const car = page.getByRole('region', { name: /CAR-1/ });
  await expect(car).toContainText('Transmission');
  await expect(car).toContainText('Automatic');
  await expectAccessible(page);
  await page.getByRole('button', { name: 'Approve transmission of CAR-1' }).click();
  await expect(page.getByText('Approved the transmission of CAR-1.')).toBeVisible();

  await page.getByRole('link', { name: '← Catalog' }).click();
  await page
    .getByRole('link', { name: /CAR-1|Corolla/ })
    .first()
    .click();
  await expect(page.getByLabel('Transmission')).toContainText('Automatic');
});
