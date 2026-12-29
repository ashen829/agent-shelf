import { expect, test } from '@playwright/test';
import {
  choosePassword,
  emailText,
  expectNoViolations,
  logIn,
  logOut,
  signUp,
  signupLink,
  submitSignup,
  uniqueEmail,
} from './support';

test('a new supplier signs up and lands on their dashboard', async ({ page }) => {
  await signUp(page, 'Lanka Pipes', uniqueEmail());

  await expect(page).toHaveURL('/dashboard');
  await expect(page.getByText('Prices in LKR (Sri Lankan Rupee)')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Account menu for Lanka Pipes' })).toBeVisible();
  await expect(
    page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Dashboard' }),
  ).toHaveAttribute('aria-current', 'page');
});

test('signed-out visitors go to login and come back after signing in', async ({
  page,
  browser,
}) => {
  const email = uniqueEmail();
  const other = await browser.newContext();
  await signUp(await other.newPage(), 'Returning Ltd', email);
  await other.close();

  await page.goto('/dashboard');
  await expect(page).toHaveURL('/login?returnUrl=%2Fdashboard');

  await logIn(page, email);
  await expect(page).toHaveURL('/dashboard');
  await expect(page.getByRole('heading', { name: 'Welcome, Returning Ltd' })).toBeVisible();
});

test('the session survives a page reload', async ({ page }) => {
  await signUp(page, 'Reload Traders', uniqueEmail());

  await page.reload();

  await expect(page.getByRole('heading', { name: 'Welcome, Reload Traders' })).toBeVisible();
});

test('logging in again right after logging out works', async ({ page }) => {
  const email = uniqueEmail();
  await signUp(page, 'Relogin Supplies', email);

  await logOut(page, 'Relogin Supplies');
  // Same page, no reload: this needs a fresh CSRF token from the logout response.
  await logIn(page, email);

  await expect(page.getByRole('heading', { name: 'Welcome, Relogin Supplies' })).toBeVisible();
});

test('a wrong password shows the generic error', async ({ page, browser }) => {
  const email = uniqueEmail();
  const other = await browser.newContext();
  await signUp(await other.newPage(), 'Careful Co', email);
  await other.close();

  await page.goto('/login');
  await logIn(page, email, 'not the right password');

  await expect(page.getByRole('alert')).toHaveText('Email or password is incorrect.');
  await expect(page).toHaveURL('/login');
});

test('sign-up: nothing exists until the emailed link is opened', async ({ page }) => {
  const email = uniqueEmail();
  await submitSignup(page, 'Pending Traders', email);
  await expect(page.getByRole('status')).toContainText(email);

  // Before the link, there is no account to log in to.
  await page.goto('/login');
  await logIn(page, email);
  await expect(page.getByRole('alert')).toHaveText('Email or password is incorrect.');

  const link = await signupLink(page, email);
  await page.goto(link);
  await choosePassword(page);
  await expect(page.getByRole('heading', { name: 'Welcome, Pending Traders' })).toBeVisible();
  await expect(page).toHaveURL('/dashboard');

  // The link works once.
  await logOut(page, 'Pending Traders');
  await page.goto(link);
  await choosePassword(page);
  await expect(page.getByRole('alert')).toContainText('invalid or has expired');
  await expect(page.getByRole('link', { name: 'Sign up again' })).toBeVisible();
});

test('sign-up: a registered email gets the same answer, and a note by email', async ({
  page,
  browser,
}) => {
  const email = uniqueEmail();
  const other = await browser.newContext();
  await signUp(await other.newPage(), 'First Owner', email);
  await other.close();

  await submitSignup(page, 'Someone Else', email);

  await expect(page.getByRole('heading', { name: 'Check your email' })).toBeVisible();
  const note = await emailText(page, email, 'You already have an AgentShelf account');
  expect(note).toContain('/login');
  expect(note).not.toContain('#');
});

test('sign-up: a made-up link is refused', async ({ page }) => {
  await page.goto('/verify-email#' + 'A'.repeat(43));
  await choosePassword(page);

  await expect(page.getByRole('alert')).toContainText('invalid or has expired');
  await expect(page).toHaveURL('/verify-email');
});

test('a forgotten password is replaced with an emailed link, which signs out everywhere', async ({
  page,
  browser,
}) => {
  test.setTimeout(60_000);
  const email = uniqueEmail();
  const other = await browser.newContext();
  const elsewhere = await other.newPage();
  await signUp(elsewhere, 'Forgetful Ltd', email);

  await page.goto('/login');
  await page.getByRole('link', { name: 'Forgot your password?' }).click();
  await expect(page.getByRole('heading', { name: 'Forgot your password?' })).toBeVisible();
  await expectNoViolations(page);
  await page.getByLabel('Email').fill(email);
  await page.getByRole('button', { name: 'Send link' }).click();
  await expect(page.getByRole('status')).toContainText(email);

  const text = await emailText(page, email, 'Choose a new AgentShelf password');
  const path = /(\/reset-password#[A-Za-z0-9_-]+)/.exec(text)?.[1] ?? '';
  await page.goto(path);
  await expect(page.getByRole('heading', { name: 'Choose a new password' })).toBeVisible();
  await expect(page).toHaveURL('/reset-password');
  await expectNoViolations(page);
  await page.getByLabel('Password').fill('a brand new password');
  await page.getByRole('button', { name: 'Save password' }).click();
  await expect(page.getByRole('heading', { name: 'Your password is changed' })).toBeVisible();

  await elsewhere.reload();
  await expect(elsewhere).toHaveURL(/\/login/);
  await other.close();
  await page.getByRole('link', { name: 'Log in' }).click();
  await logIn(page, email, 'a brand new password');
  await expect(page.getByRole('heading', { name: 'Welcome, Forgetful Ltd' })).toBeVisible();
  await emailText(page, email, 'Your AgentShelf password was changed');
});
