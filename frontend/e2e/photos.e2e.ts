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
  await expect(photos).toContainText('No photos or videos yet');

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

test('a supplier adds a video link to a product', async ({ page }) => {
  await signUp(page, 'Video Supplies', uniqueEmail());
  await createProduct(page, { sku: 'DESK-1', name: 'Standing desk', price: '300', stockQty: 2 });
  const products = await (await page.request.get('/api/v1/products')).json();
  await page.goto(`/catalog/${products.items[0].id}`);
  const media = page.getByRole('region', { name: 'Photos and videos' });

  await media.getByLabel('Video link').fill('https://evil.test/watch?v=dQw4w9WgXcQ');
  await media.getByRole('button', { name: 'Add video' }).click();
  await expect(media.getByRole('alert')).toContainText('YouTube or Vimeo');

  await media.getByLabel('Video link').fill('https://youtu.be/dQw4w9WgXcQ?si=share');
  await media.getByRole('button', { name: 'Add video' }).click();
  const link = media.getByRole('link', { name: /Watch on YouTube/ });
  await expect(link).toHaveAttribute('href', 'https://www.youtube.com/watch?v=dQw4w9WgXcQ');
  await expect(link).toHaveAttribute('target', '_blank');

  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);
});

test('a supplier adds photos to many products by SKU and sees them in the list', async ({
  page,
}) => {
  test.setTimeout(60_000);
  await signUp(page, 'Bulk Supplies', uniqueEmail());
  await createProduct(page, { sku: 'LAMP-1', name: 'Desk lamp', price: '40', stockQty: 3 });
  await createProduct(page, { sku: 'LAMP-2', name: 'Floor lamp', price: '90', stockQty: 1 });
  await page.goto('/catalog');

  await page.getByRole('button', { name: 'Add photos by SKU' }).click();
  const dialog = page.getByRole('dialog', { name: 'Add photos by SKU' });
  await dialog.locator('input[type=file]').setInputFiles([
    { name: 'LAMP-1.png', mimeType: 'image/png', buffer: png(300, 300, [200, 160, 40]) },
    { name: 'lamp-2_2.png', mimeType: 'image/png', buffer: png(300, 300, [40, 120, 200]) },
    { name: 'SOFA-9.png', mimeType: 'image/png', buffer: png(300, 300, [90, 90, 90]) },
  ]);
  await expect(dialog.getByRole('status')).toContainText('2 added, 1 not added');
  await expect(dialog.getByRole('listitem').filter({ hasText: 'LAMP-1.png' })).toContainText(
    'Added to LAMP-1',
  );
  await expect(dialog.getByRole('listitem').filter({ hasText: 'lamp-2_2.png' })).toContainText(
    'Added to LAMP-2',
  );
  await expect(dialog.getByRole('listitem').filter({ hasText: 'SOFA-9.png' })).toContainText(
    'No product has the SKU SOFA-9',
  );

  const results = await new AxeBuilder({ page })
    .include('mat-dialog-container')
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);

  await dialog.getByRole('button', { name: 'Done' }).click();
  // Processing runs in the background: the thumbnails show up once it is done.
  await expect(async () => {
    await page.reload();
    await expect(page.locator('img.cover')).toHaveCount(2, { timeout: 1000 });
  }).toPass({ timeout: 20_000 });
});
