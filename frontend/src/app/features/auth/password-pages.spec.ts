import { Location } from '@angular/common';
import { HttpTestingController } from '@angular/common/http/testing';
import { Type } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { Audience } from '../../core/auth/audience';
import { AuthStore } from '../../core/auth/auth-store';
import { ACCOUNT, appTestProviders, problem } from '../../testing/test-setup';
import { ForgotPassword } from './forgot-password/forgot-password';
import { MISSING_LINK } from './password-form/password-form';
import { ResetPassword } from './reset-password/reset-password';

const NO_CONTENT = { status: 204, statusText: 'No Content' };

let http: HttpTestingController;
let fixture: ComponentFixture<unknown>;
let page: HTMLElement;

async function open(
  component: Type<unknown>,
  audience: Audience,
  fragment: string | null = null,
): Promise<void> {
  TestBed.configureTestingModule({
    providers: [
      ...appTestProviders(),
      { provide: ActivatedRoute, useValue: { snapshot: { fragment } } },
    ],
  });
  http = TestBed.inject(HttpTestingController);
  fixture = TestBed.createComponent(component);
  fixture.componentRef.setInput('audience', audience);
  page = fixture.nativeElement as HTMLElement;
  await fixture.whenStable();
}

async function send(value: string): Promise<void> {
  const input = page.querySelector('input')!;
  input.value = value;
  input.dispatchEvent(new Event('input'));
  page.querySelector('form')!.dispatchEvent(new Event('submit'));
  await fixture.whenStable();
}

const shows = (text: string) =>
  vi.waitFor(async () => {
    await fixture.whenStable();
    expect(page.textContent?.replace(/\s+/g, ' ')).toContain(text);
  });

afterEach(() => http.verify());

describe.each([
  { audience: 'supplier' as const, api: '/api/v1/auth', login: '/login' },
  { audience: 'buyer' as const, api: '/api/v1/buyer/auth', login: '/buyer/login' },
])('ForgotPassword for a $audience', ({ audience, api, login }) => {
  it('asks for a link and does not tell whether there is an account', async () => {
    await open(ForgotPassword, audience);
    await send('not an address');
    http.expectNone(`${api}/forgot-password`);
    await send('nadia@hotel.example');
    const call = http.expectOne(`${api}/forgot-password`);
    expect(call.request.body).toEqual({ email: 'nadia@hotel.example' });
    call.flush(null, { status: 202, statusText: 'Accepted' });

    await shows('If nadia@hotel.example has an account, we sent it a link');
    expect(page.querySelector(`a[href="${login}"]`)).not.toBeNull();
  });

  it('explains when there were too many attempts', async () => {
    await open(ForgotPassword, audience);
    await send('nadia@hotel.example');
    const { body, options } = problem(429, 'Too many attempts from your network.');
    http.expectOne(`${api}/forgot-password`).flush(JSON.stringify(body), options);

    await shows('Too many attempts from your network.');
    expect(page.querySelector('form')).not.toBeNull();
  });
});

describe('ResetPassword', () => {
  it('saves a new password for a supplier, who is then signed out here too', async () => {
    await open(ResetPassword, 'supplier', 'tok');
    const store = TestBed.inject(AuthStore);
    const loaded = store.refresh();
    http.expectOne('/api/v1/auth/me').flush(ACCOUNT);
    await loaded;
    await send('a brand new password');
    const call = http.expectOne('/api/v1/auth/reset-password');
    expect(call.request.body).toEqual({ token: 'tok', password: 'a brand new password' });
    call.flush(null, NO_CONTENT);

    await shows('You were signed out on every device.');
    expect(page.textContent).not.toContain('assistants');
    expect(store.isSignedIn()).toBe(false);
    expect(page.querySelector('a[href="/login"]')).not.toBeNull();
  });

  it('tells a buyer that the assistants were disconnected', async () => {
    const replaceState = vi.spyOn(Location.prototype, 'replaceState');
    await open(ResetPassword, 'buyer', 'tok');
    expect(replaceState).toHaveBeenCalledWith('/buyer/reset-password');
    await send('a brand new password');
    http.expectOne('/api/v1/buyer/auth/reset-password').flush(null, NO_CONTENT);

    await shows('Your AI assistants were disconnected too');
    expect(page.querySelector('a[href="/buyer/login"]')).not.toBeNull();
  });

  it('shows why a link does not work and where to get a new one', async () => {
    await open(ResetPassword, 'buyer', 'old');
    await send('a brand new password');
    const { body, options } = problem(422, 'This link is invalid or has expired.');
    http.expectOne('/api/v1/buyer/auth/reset-password').flush(JSON.stringify(body), options);

    await shows('This link is invalid or has expired.');
    expect(page.querySelector('a[href="/buyer/forgot-password"]')).not.toBeNull();
  });

  it('shows no form without a token', async () => {
    await open(ResetPassword, 'supplier');

    expect(page.textContent).toContain(MISSING_LINK);
    expect(page.querySelector('form')).toBeNull();
  });
});
