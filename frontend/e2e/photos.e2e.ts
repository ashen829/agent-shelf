import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { createProduct, png, signUp, uniqueEmail } from './support';

test('a supplier adds, describes, reorders and deletes product photos', async ({ page }) => {
  test.setTimeout(60_000);
  await signUp(page, 'Photo Supplies', uniqueEmail());
  await createProduct(page, { sku: 'CHAIR-1', name: 'Oak chair', price: '120', stockQty: 4 });
  const products = await (await page.request.get('/api/v1/products')).json();
  await page.goto(`/catalog/${products.items[0].id}`);

  const photos = page.getByRole('region', { name: 'Photos' });
  await expect(photos).toContainText('No photos yet');

  // Two photos at once; they are processed in the background, then shown.
  await page.locator('input[type=file]').setInputFiles([
    { name: 'front.png', mimeType: 'image/png', buffer: png(640, 480, [180, 120, 60]) },
    { name: 'side.png', mimeType: 'image/png', buffer: png(480, 640, [60, 90, 150]) },
  ]);
  await expect(photos.getByRole('img')).toHaveCount(2, { timeout: 20_000 });

  // A file that is not an image is refused with a reason.
  await page.locator('input[type=file]').setInputFiles({
    name: 'logo.png',
    mimeType: 'image/png',
    buffer: Buffer.from('<svg xmlns="http://www.w3.org/2000/svg"/>'),
  });
  await expect(photos).toContainText('logo.png: This file is not a JPEG, PNG or WebP image.');

  // Describe the first photo.
  await photos.getByLabel('Alt text, photo 1').fill('Oak chair, front');
  await photos.getByRole('button', { name: 'Save alt text' }).click();
  await expect(photos.getByRole('img', { name: 'Oak chair, front' })).toBeVisible();

  // Move it after the second, and the order sticks after a reload.
  await photos.getByRole('button', { name: 'Move photo 1 later' }).click();
  await expect(photos.getByRole('img').nth(1)).toHaveAttribute('alt', 'Oak chair, front');
  await page.reload();
  await expect(photos.getByRole('img').nth(1)).toHaveAttribute('alt', 'Oak chair, front');

  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);

  // Delete it.
  await photos.getByRole('button', { name: 'Delete photo 2' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Delete photo' }).click();
  await expect(photos.getByRole('img')).toHaveCount(1);
  await expect(photos.getByRole('img', { name: 'Oak chair, front' })).toHaveCount(0);
});
