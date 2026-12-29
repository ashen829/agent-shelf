import { expect, test } from '@playwright/test';
import { execFile } from 'node:child_process';
import path from 'node:path';
import { promisify } from 'node:util';
import { logIn, PASSWORD } from './support';

/**
 * M7's "done when": suppliers from three industries set up templates, import products with custom
 * fields and add photos, and an agent finds their products by a custom field and by distance. The
 * loader does all of it through the API and fails if any step does.
 */
test('the demo data loads and an agent finds the products', async ({ page, baseURL }) => {
  test.setTimeout(120_000);
  const script = path.resolve(path.dirname(test.info().file), '../../infra/demo/load.mjs');
  const { stdout } = await promisify(execFile)(process.execPath, [script], {
    env: {
      ...process.env,
      DEMO_BASE_URL: baseURL,
      DEMO_MAILPIT_URL: process.env['E2E_MAILPIT_URL'] ?? 'http://localhost:8025',
      DEMO_PASSWORD: PASSWORD,
      DEMO_PHOTOS: '2',
    },
  });
  expect(stdout.match(/An agent asking for .* finds \d+ products/g)).toHaveLength(4);

  const email = /demo-vehicles-\S+@agentshelf\.test/.exec(stdout)?.[0] ?? '';
  await page.goto('/login');
  await logIn(page, email);
  await expect(page.getByRole('heading', { name: 'Welcome, Lakmal Motors (demo)' })).toBeVisible();
  // Photos are processed in the background: the thumbnail shows up once that is done.
  await expect(async () => {
    await page.goto('/catalog?q=CAR-0001');
    await expect(page.getByRole('cell', { name: 'CAR-0001', exact: true })).toBeVisible();
    await expect(page.locator('img.cover')).toHaveCount(1, { timeout: 1000 });
  }).toPass({ timeout: 20_000 });
});
