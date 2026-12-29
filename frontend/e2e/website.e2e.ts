import { expect, test } from '@playwright/test';
import { expectNoViolations } from './support';

const PAGES = [
  ['/', 'Wholesale products from checked suppliers'],
  ['/for-suppliers', 'Be found when a buyer asks an AI'],
  ['/for-buyers', 'Ask your assistant to find suppliers'],
  ['/how-results-work', 'How results work'],
  ['/contact', 'Contact'],
] as const;

test.describe('without JavaScript', () => {
  test.use({ javaScriptEnabled: false });

  test('search engines and AI crawlers get the finished text', async ({ page }) => {
    for (const [path, heading] of PAGES) {
      await page.goto(path);
      await expect(page.getByRole('heading', { level: 1 })).toHaveText(heading);
      await expect(page.locator('meta[name=description]')).toHaveAttribute('content', /.{50}/);
    }
    await page.goto('/chat');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Chat');
  });
});

for (const width of [1280, 360]) {
  test(`the website works and is accessible at ${width} px`, async ({ page }) => {
    const problems: string[] = [];
    const calls: string[] = [];
    page.on('console', (message) => {
      if (message.type() === 'error') problems.push(message.text());
    });
    page.on('request', (request) => {
      const url = new URL(request.url());
      if (url.pathname.startsWith('/api/')) calls.push(url.pathname);
    });
    await page.setViewportSize({ width, height: 800 });
    for (const [path, heading] of PAGES) {
      await page.goto(path);
      await expect(page.getByRole('heading', { level: 1 })).toHaveText(heading);
      await expect(page.getByRole('contentinfo').getByText('AgentShelf is run by')).toBeVisible();
      await expectNoViolations(page);
      const overflow = await page.evaluate(
        () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
      );
      expect(overflow, `${path} scrolls sideways`).toBeLessThanOrEqual(0);
    }
    expect(problems).toEqual([]);
    expect(new Set(calls)).toEqual(new Set(['/api/v1/site', '/api/v1/shop/home']));
  });
}

test('a visitor finds the way to an account', async ({ page }) => {
  await page.goto('/');
  await page.keyboard.press('Tab');
  await page.keyboard.press('Enter');
  await expect(page.getByRole('main')).toBeFocused();

  await page.getByRole('navigation', { name: 'Website' }).getByText('For buyers').click();
  await expect(page.locator('.address code')).toHaveText(/^https?:\/\/[^/]+\/mcp$/);
  await page.getByRole('main').getByRole('link', { name: 'Create a buyer account' }).click();
  await expect(page).toHaveURL('/buyer/signup');

  await page.goto('/contact');
  await expect(page.getByRole('link', { name: 'help@agentshelf.test' })).toBeVisible();
  await page.goto('/no-such-page');
  await page.getByRole('link', { name: 'Go to the home page' }).click();
  await expect(page).toHaveURL('/');
});
