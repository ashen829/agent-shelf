import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { createProduct, signUp, uniqueEmail } from './support';

test('a supplier adds, edits, archives and restores a product', async ({ page }) => {
  await signUp(page, 'Catalog Hardware', uniqueEmail());

  await page
    .getByRole('navigation', { name: 'Main' })
    .getByRole('link', { name: 'Catalog' })
    .click();
  await expect(page.getByRole('heading', { name: 'No products yet' })).toBeVisible();

  // Add
  await page.getByRole('link', { name: 'Add product' }).first().click();
  await page.getByLabel('SKU').fill('SCREW-4X40');
  await page.getByLabel('Name', { exact: true }).fill('Wood screw 4 x 40 mm');
  await page.getByLabel('Unit').fill('pcs');
  await page.getByLabel('Price').fill('0.0125');
  await page.getByLabel('Stock').fill('5000');
  await page.getByRole('button', { name: 'Add product' }).click();

  await expect(page).toHaveURL('/catalog');
  const row = page.getByRole('row', { name: /SCREW-4X40/ });
  await expect(row).toContainText('0.0125');
  await expect(row).toContainText('/ pcs');

  // Edit
  await row.getByRole('link', { name: 'Edit SCREW-4X40' }).click();
  await expect(page.getByLabel('Price')).toHaveValue('0.0125');
  await page.getByLabel('Price').fill('0.011');
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(page.getByRole('row', { name: /SCREW-4X40/ })).toContainText('0.011');

  // Archive
  await page.getByRole('button', { name: 'Archive SCREW-4X40' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Archive' }).click();
  await expect(page.getByRole('heading', { name: 'No products yet' })).toBeVisible();

  // Restore
  await page.getByRole('radio', { name: 'Archived' }).click();
  await page.getByRole('button', { name: 'Restore SCREW-4X40' }).click();
  await page.getByRole('radio', { name: 'Active' }).click();
  await expect(page.getByRole('row', { name: /SCREW-4X40/ })).toBeVisible();
});

test('a duplicate SKU is shown under the SKU field', async ({ page }) => {
  await signUp(page, 'Duplicate Traders', uniqueEmail());

  for (const name of ['First pipe', 'Second pipe']) {
    await page.goto('/catalog/new');
    await page.getByLabel('SKU').fill('PVC-20');
    await page.getByLabel('Name', { exact: true }).fill(name);
    await page.getByLabel('Price').fill('4.50');
    await page.getByRole('button', { name: 'Add product' }).click();
  }

  await expect(page.getByText('Another product already uses SKU PVC-20.')).toBeVisible();
  await expect(page).toHaveURL('/catalog/new');
});

test.describe('on a phone', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('each product is a card that is still a readable table', async ({ page }) => {
    await signUp(page, 'Phone Hardware', uniqueEmail());
    await createProduct(page, {
      sku: 'PVC-20',
      name: 'PVC pipe 20 mm',
      category: 'Pipes',
      unit: 'm',
      price: '185.50',
      stockQty: 0,
    });
    await page.goto('/catalog');

    const row = page.getByRole('row', { name: /PVC-20/ });
    await expect(row).toContainText('PVC pipe 20 mm');
    await expect(row).toContainText('Out of stock');
    await expect(row.getByRole('link', { name: 'Edit PVC-20' })).toBeVisible();
    // Laid out as a card: the cells stack instead of sitting side by side.
    const name = await row.getByRole('cell', { name: /PVC pipe 20 mm/ }).boundingBox();
    const category = await row.getByRole('cell', { name: 'Pipes' }).boundingBox();
    expect(category!.y).toBeGreaterThan(name!.y);
    // Still a table with its column names, for screen readers.
    await expect(page.getByRole('columnheader', { name: 'Price' })).toHaveCount(1);

    const results = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
      .analyze();
    expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);
  });
});
