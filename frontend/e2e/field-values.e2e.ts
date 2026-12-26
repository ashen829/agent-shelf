import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { createCategory, createProduct, signUp, uniqueEmail } from './support';

const VEHICLES = {
  name: 'Vehicles',
  fields: [
    { key: 'make', label: 'Make', type: 'TEXT', required: true },
    { key: 'year', label: 'Year', type: 'NUMBER' },
    { key: 'automatic', label: 'Automatic', type: 'YES_NO' },
    { key: 'registered', label: 'Registered', type: 'DATE' },
    { key: 'fuel', label: 'Fuel', type: 'CHOICE', choices: ['Petrol', 'Diesel'] },
  ],
};

async function expectNoViolations(page: Page): Promise<void> {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  expect(
    results.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target).join(', ')}`),
  ).toEqual([]);
}

async function choose(page: Page, label: string, option: string): Promise<void> {
  await page.getByRole('combobox', { name: label }).click();
  await page.getByRole('option', { name: option, exact: true }).click();
}

test('a supplier fills in a category’s fields and filters the catalog by them', async ({
  page,
}) => {
  test.setTimeout(60_000);
  await signUp(page, 'Field Motors', uniqueEmail());
  await createCategory(page, VEHICLES);
  await createProduct(page, {
    sku: 'CAR-2',
    name: 'Petrol hatchback',
    category: 'Vehicles',
    price: '3900000',
    stockQty: 1,
    attributes: { make: 'Honda', year: 2021, fuel: 'Petrol', automatic: false },
  });

  // Add a car with its fields.
  await page.goto('/catalog/new');
  await page.getByLabel('SKU').fill('CAR-1');
  await page.getByLabel('Name', { exact: true }).fill('Diesel estate');
  await page.getByLabel('Category').fill('Vehicles');
  await page.getByRole('option', { name: 'Vehicles' }).click();
  await expect(page.getByRole('heading', { name: 'Vehicles details' })).toBeVisible();
  await page.getByLabel('Make').fill('Toyota');
  await page.getByLabel('Year').fill('2018');
  await choose(page, 'Automatic', 'Yes');
  await page.getByLabel('Registered').fill('2018-06-01');
  await choose(page, 'Fuel', 'Diesel');
  await page.getByLabel('Price').fill('4500000');
  await page.getByLabel('Stock').fill('1');
  await expectNoViolations(page);
  await page.getByRole('button', { name: 'Add product' }).click();
  await expect(page).toHaveURL('/catalog');

  // The values were stored exactly as entered.
  const products = await (await page.request.get('/api/v1/products?sort=SKU')).json();
  expect(products.items[0].attributes).toEqual({
    make: 'Toyota',
    year: '2018',
    automatic: true,
    registered: '2018-06-01',
    fuel: 'Diesel',
  });

  // Search finds the field text, and the field filters narrow the list.
  await page.goto('/catalog?q=diesel');
  await expect(page.getByRole('row', { name: /CAR-1/ })).toBeVisible();
  await expect(page.getByRole('row', { name: /CAR-2/ })).toHaveCount(0);

  await page.goto('/catalog?category=Vehicles');
  await page.getByRole('button', { name: /More filters for Vehicles/ }).click();
  await choose(page, 'Fuel', 'Petrol');
  await page.keyboard.press('Escape');
  await page.getByRole('group', { name: 'Year' }).getByLabel('From').fill('2020');
  await expectNoViolations(page);
  await page.getByRole('button', { name: 'Apply filters' }).click();

  await expect(page.getByRole('row', { name: /CAR-2/ })).toBeVisible();
  await expect(page.getByRole('row', { name: /CAR-1/ })).toHaveCount(0);
  await expect(page).toHaveURL(/filters=/);
  await expect(
    page.getByRole('button', { name: /Hide filters for Vehicles \(2 on\)/ }),
  ).toBeVisible();
});

test('moving a product to another category asks before dropping its values', async ({ page }) => {
  await signUp(page, 'Mover Motors', uniqueEmail());
  await createCategory(page, VEHICLES);
  await createProduct(page, {
    sku: 'CAR-1',
    name: 'Estate',
    category: 'Vehicles',
    price: '100',
    stockQty: 1,
    attributes: { make: 'Toyota', fuel: 'Diesel' },
  });
  const products = await (await page.request.get('/api/v1/products')).json();

  await page.goto(`/catalog/${products.items[0].id}`);
  await expect(page.getByRole('heading', { name: 'Vehicles details' })).toBeVisible();
  await page.getByLabel('Category').fill('Boats');
  await expect(page.getByRole('status')).toContainText('Make: Toyota');
  await expect(page.getByRole('status')).toContainText('Fuel: Diesel');

  await page.getByRole('button', { name: 'Save changes' }).click();
  const dialog = page.getByRole('dialog', { name: 'Remove values?' });
  await expect(dialog).toContainText('Make, Fuel');
  await dialog.getByRole('button', { name: 'Save and remove' }).click();

  await expect(page).toHaveURL('/catalog');
  const after = await (await page.request.get('/api/v1/products')).json();
  expect(after.items[0].category).toBe('Boats');
  expect(after.items[0].attributes).toEqual({});
});
