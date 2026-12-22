import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { signUp, uniqueEmail } from './support';

async function expectAccessible(page: Page): Promise<void> {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);
}

test('price list columns become fields of a new category', async ({ page }) => {
  test.setTimeout(60_000);
  await signUp(page, 'Import Motors', uniqueEmail());

  await page.goto('/catalog/import');
  await page.locator('input[type=file]').setInputFiles({
    name: 'cars.csv',
    mimeType: 'text/csv',
    buffer: Buffer.from(
      [
        'SKU,Name,Price,Fuel,Doors',
        'CAR-1,Estate,100,Diesel,5',
        'CAR-2,Hatchback,90,Petrol,3',
        'CAR-3,Saloon,95,Diesel,five',
        'CAR-4,Coupe,99,Petrol,3',
      ].join('\n'),
      'utf-8',
    ),
  });
  await expect(page.getByRole('heading', { name: 'Match the columns' })).toBeVisible();

  // Every row goes into a new category; Fuel becomes a choice, Doors a number.
  await page.getByLabel('Category for every row (optional)').fill('Vehicles');
  await expect(
    page.getByText('A new category: it is created when the import starts'),
  ).toBeVisible();
  const fuel = page.getByRole('listitem').filter({ hasText: 'Fuel' });
  await fuel.getByRole('combobox', { name: 'Use for' }).click();
  await page.getByRole('option', { name: 'New field…' }).click();
  await expect(fuel.getByRole('combobox', { name: 'Type' })).toContainText('One choice');
  await expect(fuel).toContainText('Choices from the file: Diesel, Petrol');

  const doors = page.getByRole('listitem').filter({ hasText: 'Doors' });
  await doors.getByRole('combobox', { name: 'Use for' }).click();
  await page.getByRole('option', { name: 'New field…' }).click();
  await doors.getByRole('combobox', { name: 'Type' }).click();
  await page.getByRole('option', { name: 'Number', exact: true }).click();
  await expectAccessible(page);

  await page.getByRole('button', { name: 'Import 4 rows' }).click();
  await expect(page.getByRole('status')).toHaveText('Done, some rows have errors', {
    timeout: 30_000,
  });
  await expect(page.locator('.counts')).toContainText('Added3');
  const errors = page.getByRole('table', { name: 'Rows that could not be imported' });
  await expect(errors).toContainText('Doors');
  await expect(errors).toContainText('must be a number');

  // The category has the new fields, and the products their values.
  const categories = await (await page.request.get('/api/v1/categories')).json();
  expect(categories.items.map((c: { name: string }) => c.name)).toEqual(['Vehicles']);
  const products = await (await page.request.get('/api/v1/products?sort=SKU')).json();
  expect(products.items[0].attributes).toEqual({ fuel: 'Diesel', doors: '5' });
  expect(products.items[1].attributes).toEqual({ fuel: 'Petrol', doors: '3' });
});
