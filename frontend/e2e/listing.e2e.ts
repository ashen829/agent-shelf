import { expect, test } from '@playwright/test';
import { createProduct, png, signUp, uniqueEmail } from './support';

test('marketplace: fill in a listing, send it for review and withdraw it', async ({ page }) => {
  test.setTimeout(60_000);
  await signUp(page, 'Lanka Pipes', uniqueEmail());
  await createProduct(page, {
    sku: 'PVC-20',
    name: 'PVC pipe 20 mm',
    unit: 'm',
    price: '185.50',
    stockQty: 10,
  });

  await page.getByRole('link', { name: 'Marketplace', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Marketplace', level: 1 })).toBeVisible();
  await expect(page.getByLabel('Company name')).toHaveValue('Lanka Pipes');
  // Nothing is shown to strangers until the supplier says so.
  await expect(page.getByRole('checkbox', { name: 'Show prices' })).not.toBeChecked();
  await expect(page.getByRole('button', { name: 'Send for review' })).toBeDisabled();

  // The logo is processed in the background, and needs no saving.
  await page.getByLabel('Logo file').setInputFiles({
    name: 'logo.png',
    mimeType: 'image/png',
    buffer: png(300, 300, [40, 90, 150]),
  });
  await expect(page.getByRole('img', { name: 'Your logo' })).toBeVisible({ timeout: 20_000 });

  // Saved half-finished, then the server says what is missing.
  await page.getByLabel('Business registration number').fill('PV 00123');
  await page.getByLabel('What you sell').fill('Pipes and fittings for builders.');
  await page.getByLabel('City').fill('Colombo');
  await page.getByRole('combobox', { name: 'Country' }).click();
  await page.getByRole('option', { name: 'Sri Lanka' }).click();
  await page.getByRole('checkbox', { name: 'Show prices' }).check();
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByText('Saved your listing.')).toBeVisible();
  await page.getByRole('button', { name: 'Send for review' }).click();
  await expect(page.getByText('Add your website')).toBeVisible();

  await page.getByLabel('Website').fill('lankapipes.example.com');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByLabel('Website')).toHaveValue('https://lankapipes.example.com');
  await page.getByRole('button', { name: 'Send for review' }).click();
  await expect(page.getByText('In review', { exact: true })).toBeVisible();
  await expect(page.getByLabel('Company name')).toBeDisabled();
  await expect(page.getByRole('button', { name: 'Replace logo' })).toBeDisabled();

  await page.reload();
  await expect(page.getByText('In review', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Withdraw' }).click();
  await expect(page.getByLabel('Company name')).toBeEnabled();
  await expect(page.getByRole('checkbox', { name: 'Show prices' })).toBeChecked();
});
