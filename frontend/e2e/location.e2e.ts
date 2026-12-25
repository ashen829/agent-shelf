import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { createProduct, signUp, uniqueEmail } from './support';

test('a supplier gives a product a location by pasting coordinates', async ({ page }) => {
  await signUp(page, 'Bike Hire', uniqueEmail());
  await createProduct(page, { sku: 'BIKE-1', name: 'Mountain bike', price: '25', stockQty: 4 });
  const products = await (await page.request.get('/api/v1/products')).json();
  await page.goto(`/catalog/${products.items[0].id}`);

  const location = page.getByRole('region', { name: 'Location' });
  await location.getByLabel('Place name').fill('Peradeniya Road, Kandy');
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(location.getByRole('alert')).toContainText('Add the coordinates');

  await location.getByLabel('Coordinates').fill('80.633728 7.290572 1');
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(location).toContainText('Write latitude, longitude');

  await location.getByLabel('Coordinates').fill('7.290572, 80.633728');
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(page).toHaveURL(/\/catalog$/);

  await page.goto(`/catalog/${products.items[0].id}`);
  await expect(location.getByLabel('Coordinates')).toHaveValue('7.290572, 80.633728');
  const saved = await (await page.request.get(`/api/v1/products/${products.items[0].id}`)).json();
  expect(saved.location).toEqual({
    name: 'Peradeniya Road, Kandy',
    latitude: 7.290572,
    longitude: 80.633728,
  });

  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);
});
