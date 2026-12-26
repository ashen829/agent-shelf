import { expect, test } from '@playwright/test';
import { createProduct, signUp, uniqueEmail } from './support';

test('a supplier builds a category from a template, uses it on a product and renames it', async ({
  page,
}) => {
  await signUp(page, 'Categories Motors', uniqueEmail());

  await page
    .getByRole('navigation', { name: 'Main' })
    .getByRole('link', { name: 'Categories' })
    .click();
  await expect(page.getByRole('heading', { name: 'No categories yet' })).toBeVisible();

  // Start from the Vehicles template and add a field of our own.
  await page.getByRole('link', { name: 'Create a category' }).click();
  await expect(page.getByRole('heading', { name: 'New category', level: 1 })).toBeVisible();
  await page.getByRole('combobox', { name: 'Template' }).click();
  await page.getByRole('option', { name: 'Vehicles' }).click();
  await expect(page.getByLabel('Category name')).toHaveValue('Vehicles');
  await expect(page.getByRole('group', { name: /^Field 8:/ })).toBeVisible();

  await page.getByRole('button', { name: 'Add field' }).click();
  const added = page.getByRole('group', { name: /^Field 9:/ });
  await added.getByLabel('Label').fill('Seats');
  await expect(added.getByLabel('Key')).toHaveValue('seats');
  await added.getByRole('combobox', { name: 'Type' }).click();
  await page.getByRole('option', { name: 'Number' }).click();
  await page.getByRole('button', { name: 'Create category' }).click();

  await expect(page).toHaveURL('/categories');
  const row = page.getByRole('row', { name: /Vehicles/ });
  await expect(row).toContainText('9');

  // A product picks the category from the suggestions.
  await page.goto('/catalog/new');
  await page.getByLabel('SKU').fill('CAR-1');
  await page.getByLabel('Name', { exact: true }).fill('City hatchback');
  await page.getByLabel('Category').fill('veh');
  await page.getByRole('option', { name: 'Vehicles' }).click();
  // The Vehicles template asks for make, model and year (slice 7b).
  await expect(page.getByRole('heading', { name: 'Vehicles details' })).toBeVisible();
  await page.getByLabel('Make').fill('Toyota');
  await page.getByLabel('Model').fill('Yaris');
  await page.getByLabel('Year').fill('2019');
  await page.getByLabel('Price').fill('4500000');
  await page.getByLabel('Stock').fill('2');
  await page.getByRole('button', { name: 'Add product' }).click();
  await expect(page).toHaveURL('/catalog');

  await page.goto('/categories');
  await expect(page.getByRole('row', { name: /Vehicles/ })).toContainText('1');

  // Rename it: the key of a saved field is locked, and the product follows the new name.
  await page.getByRole('link', { name: 'Edit Vehicles' }).click();
  await expect(page.getByRole('heading', { name: 'Edit category', level: 1 })).toBeVisible();
  await expect(page.getByLabel('Key').first()).toBeDisabled();
  await page.getByLabel('Category name').fill('Cars');
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(page).toHaveURL('/categories');
  await expect(page.getByRole('row', { name: /Cars/ })).toBeVisible();

  await page.goto('/catalog');
  await expect(page.getByRole('row', { name: /CAR-1/ })).toContainText('Cars');
});

test('a category name can only be used once', async ({ page }) => {
  await signUp(page, 'Twin Names Ltd', uniqueEmail());

  for (const name of ['Pipes', 'pipes']) {
    await page.goto('/categories/new');
    await page.getByLabel('Category name').fill(name);
    await page.getByRole('button', { name: 'Create category' }).click();
  }

  await expect(page.getByText('Another category already uses this name.')).toBeVisible();
  await expect(page).toHaveURL('/categories/new');
});

test('leaving a changed form asks first', async ({ page }) => {
  await signUp(page, 'Careful Traders', uniqueEmail());
  await page.goto('/categories/new');
  await page.getByLabel('Category name').fill('Draft');

  await page.getByRole('link', { name: 'Cancel' }).click();
  const dialog = page.getByRole('dialog', { name: 'Leave without saving?' });
  await expect(dialog).toBeVisible();

  await dialog.getByRole('button', { name: 'Cancel' }).click();
  await expect(page).toHaveURL('/categories/new');
  await expect(page.getByLabel('Category name')).toHaveValue('Draft');

  await page.getByRole('link', { name: 'Cancel' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Leave page' }).click();
  await expect(page).toHaveURL('/categories');
});

test('a category that still has products cannot be deleted', async ({ page }) => {
  await signUp(page, 'In Use Supplies', uniqueEmail());
  await createProduct(page, {
    sku: 'PVC-20',
    name: 'PVC pipe 20 mm',
    category: 'Pipes',
    price: '185.50',
    stockQty: 3,
  });

  await page.goto('/categories');
  await page.getByRole('link', { name: 'Edit Pipes' }).click();
  await page.getByRole('button', { name: 'Delete category' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Delete category' }).click();

  await expect(page.getByRole('alert')).toContainText('1 product uses this category');
  await expect(page).toHaveURL(/\/categories\/.+/);
});

test.describe('on a phone', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('each category is a card that is still a readable table', async ({ page }) => {
    await signUp(page, 'Phone Categories', uniqueEmail());
    await createProduct(page, {
      sku: 'PVC-20',
      name: 'PVC pipe 20 mm',
      category: 'Pipes',
      price: '185.50',
      stockQty: 3,
    });

    await page.goto('/categories');

    const row = page.getByRole('row', { name: /Pipes/ });
    await expect(row).toBeVisible();
    await expect(row).toContainText('Active products: 1');
    await expect(page.getByRole('link', { name: 'Edit Pipes' })).toBeVisible();
    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
    );
    expect(overflow).toBeLessThanOrEqual(0);
  });
});
