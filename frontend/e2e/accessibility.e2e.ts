import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { createProduct, signUp, uniqueEmail } from './support';

/** WCAG 2.1 A and AA rules: contrast, labels, landmarks, names of buttons and links, and more. */
async function expectNoViolations(page: Page): Promise<void> {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  const summary = results.violations.map(
    (v) =>
      `${v.id} (${v.impact}): ${v.help} — ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`,
  );
  expect(summary).toEqual([]);
}

test('login and sign-up pages are accessible', async ({ page }) => {
  await page.goto('/login');
  await expect(page.getByRole('heading', { name: 'Log in' })).toBeVisible();
  await expectNoViolations(page);

  await page.goto('/signup');
  await expect(page.getByRole('heading', { name: 'Create your supplier account' })).toBeVisible();
  await expectNoViolations(page);
});

/** Every signed-in page, with a product so its edit and quantity-price pages exist. */
async function expectAllPagesAccessible(page: Page): Promise<void> {
  await createProduct(page, {
    sku: 'PVC-20',
    name: 'PVC pipe 20 mm',
    category: 'Pipes',
    unit: 'm',
    price: '185.50',
    stockQty: 0,
  });
  const products = await (await page.request.get('/api/v1/products')).json();
  const id = products.items[0].id as string;
  // Saving the product created its category "Pipes".
  const categories = await (await page.request.get('/api/v1/categories')).json();
  const categoryId = categories.items[0].id as string;

  const pages: [string, string][] = [
    ['/catalog', 'Catalog'],
    ['/catalog/new', 'Add product'],
    [`/catalog/${id}`, 'Edit product'],
    [`/catalog/${id}/prices`, 'Quantity prices'],
    ['/categories', 'Categories'],
    ['/categories/new', 'New category'],
    [`/categories/${categoryId}`, 'Edit category'],
    ['/catalog/import', 'Import a price list'],
    ['/catalog/imports', 'Imports'],
    ['/suggestions', 'AI suggestions'],
    ['/rules', 'Rules'],
    ['/quotes', 'Quotes'],
    ['/insights', 'Insights'],
    ['/agent-access', 'Agent access'],
    ['/marketplace', 'Marketplace'],
  ];
  for (const [path, heading] of pages) {
    await page.goto(path);
    await expect(page.getByRole('heading', { name: heading, level: 1 })).toBeVisible();
    await expectNoViolations(page);
  }
}

test('signed-in pages are accessible', async ({ page }) => {
  test.setTimeout(90_000);
  await signUp(page, 'Accessible Supplies', uniqueEmail());
  await expectNoViolations(page);
  await expectAllPagesAccessible(page);
});

test.describe('on a phone', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('the compact layout and every page are accessible', async ({ page }) => {
    test.setTimeout(90_000);
    await signUp(page, 'Small Screen Ltd', uniqueEmail());
    await expectNoViolations(page);

    // The menu, opened.
    await page.getByRole('button', { name: 'Menu', exact: true }).click();
    await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible();
    await expectNoViolations(page);
    await page.keyboard.press('Escape');

    await expectAllPagesAccessible(page);
  });
});
