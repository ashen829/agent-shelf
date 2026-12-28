import { expect, test } from '@playwright/test';
import { choosePassword, emailText, expectNoViolations, logIn, uniqueEmail } from './support';

test('a buyer signs up, changes the profile, and is nobody in the supplier dashboard', async ({
  page,
}) => {
  test.setTimeout(60_000);
  const email = uniqueEmail();
  await page.goto('/buyer/account');
  await expect(page).toHaveURL(/\/buyer\/login/);
  await expectNoViolations(page);
  await page.getByRole('link', { name: 'Create a buyer account' }).click();
  await page.getByLabel('Company name').fill('Hotel Blue');
  await page.getByLabel('Your name').fill('Nadia Perera');
  await page.getByRole('combobox', { name: 'Country' }).click();
  await page.getByRole('option', { name: 'Sri Lanka' }).click();
  await page.getByLabel('Email').fill(email);
  await expectNoViolations(page);
  await page.getByRole('button', { name: 'Continue' }).click();
  await expect(page.getByRole('heading', { name: 'Check your email' })).toBeVisible();

  const text = await emailText(page, email, 'Finish signing up for AgentShelf');
  const path = /(\/buyer\/verify-email#[A-Za-z0-9_-]+)/.exec(text)?.[1] ?? '';
  await page.goto(path);
  await expect(page.getByRole('heading', { name: 'Choose a password' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Read the buyer terms' })).toBeVisible();
  await page.getByLabel('Password').fill('a long enough password');
  await page.getByRole('button', { name: 'Create account' }).click();
  await expect(page.getByText('Accept the buyer terms to create your account.')).toBeVisible();
  await expectNoViolations(page);
  await choosePassword(page);
  await expect(page.getByRole('heading', { name: 'Your account is ready' })).toBeVisible();
  await expect(page).toHaveURL('/buyer/verify-email');
  await page.getByRole('link', { name: 'Go to your account' }).click();

  await page.getByLabel('Company name').fill('Hotel Green');
  await page.getByRole('button', { name: 'Save' }).click();
  await expect(page.getByText('Saved your details.')).toBeVisible();
  await page.setViewportSize({ width: 390, height: 844 });
  await page.reload();
  await expect(page.getByLabel('Company name')).toHaveValue('Hotel Green');
  await expectNoViolations(page);

  await page.goto('/catalog');
  await expect(page).toHaveURL(/\/login/);
  await page.goto('/buyer');
  await page.getByRole('button', { name: 'Log out' }).click();
  await expect(page).toHaveURL('/buyer/login');
  await logIn(page, email);
  await expect(page.getByRole('heading', { name: 'Your account' })).toBeVisible();
});
