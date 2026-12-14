import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { createProduct, signUp, uniqueEmail } from './support';

async function expectAccessible(page: Page): Promise<void> {
  // A click leaves a ripple and a focus layer fading on the button; mid-fade, axe can measure the
  // text against a half-drawn overlay and report a contrast failure that no user ever sees.
  await page.mouse.move(0, 0);
  await page.waitForFunction(() =>
    document.getAnimations().every((animation) => animation.playState !== 'running'),
  );
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  expect(
    results.violations.map(
      (v) => `${v.id}: ${v.help} (${v.nodes.map((n) => n.target.join(' ')).join(', ')})`,
    ),
  ).toEqual([]);
}

test('rules: set a minimum and an area, try orders, and hold a deep quantity price back', async ({
  page,
}) => {
  test.setTimeout(90_000);
  await signUp(page, 'Rule Traders', uniqueEmail());
  await createProduct(page, {
    sku: 'CEM-50',
    name: 'Cement 50 kg bag',
    category: 'Cement',
    unit: 'bag',
    price: '100',
    stockQty: 500,
  });

  // A quantity price 20% below the base price, set before any maximum discount exists.
  await page.goto('/catalog');
  await page.getByRole('link', { name: 'Edit CEM-50' }).click();
  await page.getByRole('link', { name: 'Quantity prices' }).click();
  await page.getByRole('button', { name: 'Add a quantity price' }).click();
  await page.getByLabel('Quantity price 1, from quantity').fill('50');
  await page.getByLabel('Quantity price 1, price each').fill('80');
  await page.getByRole('button', { name: 'Save' }).click();
  await expect(page.getByText('Saved the quantity prices.')).toBeVisible();

  // 1. The Rules page, from the sidebar. Set a minimum order and one delivery area.
  await page.getByRole('link', { name: 'Rules', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Rules', level: 1 })).toBeVisible();
  await expect(page.getByText('No areas: you deliver anywhere.')).toBeVisible();
  await page.getByLabel('Minimum order value (LKR)').fill('1000');
  await page.getByPlaceholder('Add an area and press Enter').fill('  Colombo ');
  await page.getByPlaceholder('Add an area and press Enter').press('Enter');
  await expect(page.getByRole('button', { name: 'Remove Colombo' })).toBeVisible();
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByText('Saved the rules.')).toBeVisible();
  // Scan once the message has gone: mid-animation its colours fail the contrast check.
  await expect(page.getByText('Saved the rules.')).toBeHidden({ timeout: 10_000 });
  await expectAccessible(page);

  // 2. Try an order below the minimum.
  const result = page.locator('.result');
  await page.getByLabel('Product').fill('CEM');
  await page.getByRole('option', { name: /CEM-50/ }).click();
  await page.getByLabel('Quantity').fill('5');
  await page.getByLabel('Delivery area', { exact: true }).fill('colombo');
  await page.getByRole('button', { name: 'Check the order' }).click();
  await expect(result).toContainText('You would not accept this order yet.');
  await expect(result).toContainText('Below the minimum of');
  // The supplier's own spelling comes back, whatever letter case was typed.
  await expect(result).toContainText('You deliver to Colombo');

  // 3. Enough to meet the minimum, but to an area the supplier doesn't deliver to.
  await page.getByLabel('Quantity').fill('20');
  await page.getByLabel('Delivery area', { exact: true }).fill('Kandy');
  await page.getByRole('button', { name: 'Check the order' }).click();
  await expect(result).toContainText("You don't deliver to Kandy");
  await expect(result).toContainText('Met the minimum of');

  // 4. The right area: accepted, with the quantity price.
  await page.getByLabel('Quantity').fill('50');
  await page.getByLabel('Delivery area', { exact: true }).fill('COLOMBO');
  await page.getByRole('button', { name: 'Check the order' }).click();
  await expect(result).toContainText('You would accept this order.');
  await expect(result).toContainText('80.00');
  await expect(result).toContainText('quantity price from 50');
  await expectAccessible(page);

  // 5. A maximum discount of 10%: the 20% quantity price is held at 90.00.
  await page.getByLabel('Maximum discount (%)').fill('10');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByText('Saved the rules.')).toBeVisible();
  await expect(page.getByText('1 product has a quantity price deeper')).toBeVisible();
  await page.getByRole('button', { name: 'Check the order' }).click();
  await expect(result).toContainText('90.00');
  await expect(result).toContainText('held at your maximum discount');

  // 6. The product's quantity prices page says so too.
  await page.goto('/catalog');
  await page.getByRole('link', { name: 'Edit CEM-50' }).click();
  await page.getByRole('link', { name: 'Quantity prices' }).click();
  await expect(page.locator('.limit')).toContainText('10');
  await expect(page.locator('.examples')).toContainText('held at your maximum discount');
});
