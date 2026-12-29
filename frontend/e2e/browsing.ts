import { expect, Page } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { createCategory, createProduct, expectNoViolations } from './support';

const SIZE = { key: 'size', label: 'Size', type: 'NUMBER', unit: 'mm', marketplaceVisible: true };
const COLOUR = { key: 'colour', label: 'Colour', type: 'TEXT', marketplaceVisible: true };

async function fits(page: Page): Promise<void> {
  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
  );
  expect(overflow, `${page.url()} scrolls sideways`).toBeLessThanOrEqual(0);
}

/**
 * Subcategories, filters by details, variants and comparing (ADR 0039, 0040), for a listed supplier
 * who allows visitors.
 */
export async function browseAndCompare(supplier: Page, visitor: Page, buyer: Page): Promise<void> {
  const run = randomUUID().slice(0, 8);
  const bath = `Bath ${run}`;
  const taps = `Taps ${run}`;
  await createCategory(supplier, { name: bath, fields: [] });
  await createCategory(supplier, { name: taps, fields: [SIZE, COLOUR] });
  await supplier.goto('/categories');
  await supplier.getByRole('link', { name: `Edit ${taps}` }).click();
  await supplier.getByRole('combobox', { name: 'Part of' }).click();
  await supplier.getByRole('option', { name: bath }).click();
  await expectNoViolations(supplier);
  await supplier.getByRole('button', { name: 'Save changes' }).click();
  await expect(supplier.getByText(`In ${bath}`)).toBeVisible();
  await expectNoViolations(supplier);

  const tap = (size: number, colour: string) =>
    createProduct(supplier, {
      sku: `TAP-${size}-${colour}`,
      name: `Tap ${size} mm ${colour}`,
      price: '12.50',
      stockQty: 5,
      category: taps,
      variantGroup: 'Tap',
      attributes: { size, colour },
    });
  await tap(15, 'Chrome');
  await tap(20, 'Chrome');
  await tap(20, 'Black');
  await createProduct(supplier, {
    sku: 'TAP-HOSE',
    name: 'Shower hose',
    price: '9.00',
    stockQty: 5,
    category: taps,
    attributes: { size: 15 },
  });

  // The category on top holds what is in the one under it, and the variants are one card.
  const heading = (name: string) => visitor.getByRole('heading', { name, level: 1 });
  await visitor.setViewportSize({ width: 1280, height: 800 });
  await visitor.goto(`/shop?category=${encodeURIComponent(bath)}`);
  await expect(visitor.getByText('2 products', { exact: true })).toBeVisible();
  await expect(visitor.getByText('3 variants')).toBeVisible();
  await visitor.getByRole('checkbox', { name: /^20 mm/ }).check();
  await expect(visitor.getByText('1 product', { exact: true })).toBeVisible();
  await expect(visitor.getByText('2 variants')).toBeVisible();
  await expect(visitor).toHaveURL(/f=size:20/);
  await expectNoViolations(visitor);

  // From one variant to the others.
  await visitor
    .locator('app-product-grid')
    .getByRole('link', { name: /^Tap 20 mm/ })
    .click();
  await visitor
    .getByRole('group', { name: 'Size' })
    .getByRole('link', { name: '15 mm', exact: true })
    .click();
  await expect(heading('Tap 15 mm Chrome')).toBeVisible();
  await expect(
    visitor.getByRole('group', { name: 'Size' }).getByRole('link', { name: '15 mm', exact: true }),
  ).toHaveAttribute('aria-current', 'true');
  await expectNoViolations(visitor);
  await visitor.getByRole('group', { name: 'Colour' }).getByRole('link', { name: 'Black' }).click();
  await expect(heading('Tap 20 mm Black')).toBeVisible();

  // Next to each other, on a phone too, and the address works for a buyer.
  await visitor.getByRole('button', { name: 'Compare', exact: true }).click();
  await visitor.goto(`/shop?category=${encodeURIComponent(taps)}`);
  await visitor.getByRole('checkbox', { name: 'Compare Shower hose' }).check();
  await expect(visitor.getByText('2 of 4 chosen to compare')).toBeVisible();
  await expectNoViolations(visitor);
  await visitor.getByRole('link', { name: 'Compare', exact: true }).click();
  await expect(heading('Compare products')).toBeVisible();
  await expect(visitor.getByRole('row', { name: /^Size/ })).toContainText('20 mm');
  await expect(visitor.getByRole('row', { name: /^Price/ })).toContainText('By quote');
  await expectNoViolations(visitor);
  await visitor.setViewportSize({ width: 360, height: 780 });
  await expectNoViolations(visitor);
  await fits(visitor);

  await buyer.goto(`/buyer/compare${new URL(visitor.url()).search}`);
  await expect(buyer.getByRole('row', { name: /^Colour/ })).toContainText('Black');
  await expectNoViolations(buyer);
  await fits(buyer);
  await buyer.getByRole('button', { name: 'Remove Shower hose' }).click();
  await expect(buyer.getByRole('columnheader')).toHaveCount(1);
}
