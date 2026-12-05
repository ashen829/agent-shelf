import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { createProduct, signUp, uniqueEmail } from './support';

async function expectAccessible(page: Page): Promise<void> {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);
}

test('quantity prices: add two, watch the example prices, save and find them again', async ({
  page,
}) => {
  test.setTimeout(60_000);
  await signUp(page, 'Tier Traders', uniqueEmail());
  await createProduct(page, {
    sku: 'PVC-20',
    name: 'PVC pipe 20 mm',
    category: 'Pipes',
    unit: 'm',
    price: '185.50',
    stockQty: 100,
  });

  // 1. From the catalog to the product, then to its quantity prices.
  await page.goto('/catalog');
  await page.getByRole('link', { name: 'Edit PVC-20' }).click();
  await page.getByRole('link', { name: 'Quantity prices' }).click();
  await expect(page.getByRole('heading', { name: 'Quantity prices', level: 1 })).toBeVisible();
  await expect(page.locator('.intro')).toContainText('185.50');
  await expect(page.getByText('No quantity prices yet')).toBeVisible();
  const examples = page.locator('.examples tbody tr');
  await expect(examples.first()).toContainText('Base price');

  // 2. Two quantity prices: the examples are worked out by the server as the supplier types.
  await page.getByRole('button', { name: 'Add a quantity price' }).click();
  await page.getByLabel('Quantity price 1, from quantity').fill('50');
  await page.getByLabel('Quantity price 1, price each').fill('170');
  await page.getByRole('button', { name: 'Add a quantity price' }).click();
  await page.getByLabel('Quantity price 2, from quantity').fill('200');
  await page.getByLabel('Quantity price 2, price each').fill('150.25');
  const row = (quantity: number) =>
    page.locator('.examples tbody tr').filter({ hasText: new RegExp(`^\\s*${quantity}(?!\\d)`) });
  await expect(row(200)).toContainText('From 200');
  await expect(row(200)).toContainText('150.25');
  await expect(row(200)).toContainText('19% off');
  await expect(row(50)).toContainText('170.00');
  // 100 units reach the 50 tier and pay for all 100 units at that price.
  await expect(row(100)).toContainText('17,000.00');
  await expectAccessible(page);

  // 3. A price that is not lower than the tier below it is explained, and can't be saved.
  await page.getByLabel('Quantity price 2, price each').fill('175');
  await expect(page.locator('.examples [role=alert]')).toContainText(
    'must be lower than the price for 50 or more',
  );
  await page.getByRole('button', { name: 'Save' }).click();
  // The server refuses the save too, with the same reason, above the form.
  await expect(page.getByRole('alert').filter({ hasNotText: "can't be used yet" })).toContainText(
    'must be lower than the price for 50 or more',
  );
  await page.getByLabel('Quantity price 2, price each').fill('150.25');
  await expect(page.locator('.examples [role=alert]')).toHaveCount(0);

  // 4. Save, reload the page: the quantity prices are still there.
  await page.getByRole('button', { name: 'Save' }).click();
  await expect(page.getByText('Saved the quantity prices.')).toBeVisible();
  await page.reload();
  await expect(page.getByLabel('Quantity price 1, from quantity')).toHaveValue('50');
  await expect(page.getByLabel('Quantity price 2, price each')).toHaveValue('150.25');
  await expect(page.getByRole('button', { name: 'Save' })).toBeDisabled();

  // 5. The catalog marks products that have quantity prices.
  await page.goto('/catalog');
  await expect(page.getByRole('link', { name: 'Bulk prices' })).toBeVisible();
});
