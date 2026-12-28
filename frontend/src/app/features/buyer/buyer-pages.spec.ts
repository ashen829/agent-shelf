import { Location } from '@angular/common';
import { HttpTestingController } from '@angular/common/http/testing';
import { Type } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, UrlTree } from '@angular/router';
import { BuyerResponse } from '../../api/generated/models';
import { AuthStore } from '../../core/auth/auth-store';
import { buyerGuard } from '../../core/buyer/buyer-guard';
import { BuyerStore } from '../../core/buyer/buyer-store';
import { appTestProviders, problem } from '../../testing/test-setup';
import { BuyerAccount } from './buyer-account/buyer-account';
import { BuyerLogin } from './buyer-login/buyer-login';
import { BuyerSignup } from './buyer-signup/buyer-signup';
import { BuyerVerify } from './buyer-verify/buyer-verify';

const BUYER: BuyerResponse = {
  id: 'b1',
  companyName: 'Hotel Blue',
  contactName: 'Nadia Perera',
  country: 'LK',
  email: 'nadia@hotel.example',
  version: 0,
};

let http: HttpTestingController;
let fixture: ComponentFixture<unknown>;
let page: HTMLElement;

function setUp(fragment: string | null = null): void {
  TestBed.configureTestingModule({
    providers: [
      ...appTestProviders(),
      { provide: ActivatedRoute, useValue: { snapshot: { fragment } } },
    ],
  });
  http = TestBed.inject(HttpTestingController);
}

async function render(component: Type<unknown>): Promise<void> {
  fixture = TestBed.createComponent(component);
  page = fixture.nativeElement as HTMLElement;
  await fixture.whenStable();
}

function type(selector: string, value: string): void {
  const input = page.querySelector<HTMLInputElement>(selector)!;
  input.value = value;
  input.dispatchEvent(new Event('input'));
}

const submit = () => page.querySelector('form')!.dispatchEvent(new Event('submit'));

const shows = (text: string) =>
  vi.waitFor(async () => {
    await fixture.whenStable();
    expect(page.textContent).toContain(text);
  });

afterEach(() => http.verify());

describe('BuyerLogin', () => {
  it('signs in, ends a supplier session and opens the account', async () => {
    setUp();
    const clear = vi.spyOn(TestBed.inject(AuthStore), 'clear');
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    await render(BuyerLogin);
    type('[type=email]', BUYER.email);
    type('[type=password]', 'a long buyer password');
    submit();
    http.expectOne('/api/v1/buyer/auth/login').flush(BUYER);

    await vi.waitFor(() => expect(navigate).toHaveBeenCalledWith('/buyer/account'));
    expect(clear).toHaveBeenCalled();
  });

  it('shows why it failed', async () => {
    setUp();
    await render(BuyerLogin);
    submit();
    type('[type=email]', BUYER.email);
    type('[type=password]', 'wrong');
    submit();
    const { body, options } = problem(401, 'Email or password is incorrect.');
    http.expectOne('/api/v1/buyer/auth/login').flush(body, options);

    await shows('Email or password is incorrect.');
  });
});

describe('BuyerSignup', () => {
  async function fill(): Promise<void> {
    setUp();
    await render(BuyerSignup);
    type('[autocomplete=organization]', BUYER.companyName);
    type('[autocomplete=name]', BUYER.contactName);
    page.querySelector<HTMLElement>('.mat-mdc-select-trigger')!.click();
    await fixture.whenStable();
    [...document.querySelectorAll<HTMLElement>('mat-option')]
      .find((o) => o.textContent!.trim() === 'Sri Lanka')!
      .click();
    type('[type=email]', BUYER.email);
    type('[type=password]', 'a long buyer password');
    submit();
  }

  it('sends the form and asks to check the email', async () => {
    await fill();
    const call = http.expectOne('/api/v1/buyer/auth/signup');
    expect(call.request.body).toEqual({
      companyName: 'Hotel Blue',
      contactName: 'Nadia Perera',
      country: 'LK',
      email: BUYER.email,
      password: 'a long buyer password',
    });
    call.flush(null, { status: 202, statusText: 'Accepted' });

    await shows('We sent a link to nadia@hotel.example');
  });

  it('shows a field error from the server under its input', async () => {
    await fill();
    const { body, options } = problem(400, 'Invalid.', [
      { field: 'companyName', message: 'must be different' },
    ]);
    http.expectOne('/api/v1/buyer/auth/signup').flush(body, options);

    await shows('must be different');
    expect(page.querySelector('[role=alert].app-alert')).toBeNull();
  });
});

describe('BuyerVerify', () => {
  it('takes the token out of the address bar and creates the account', async () => {
    setUp('tok');
    const replace = vi.spyOn(TestBed.inject(Location), 'replaceState');
    await render(BuyerVerify);
    const call = http.expectOne('/api/v1/buyer/auth/verify-email');
    expect(call.request.body).toEqual({ token: 'tok' });
    call.flush(BUYER);

    expect(replace).toHaveBeenCalledWith('/buyer/verify-email');
    await shows('Your account is ready');
  });

  it('says when the link does not work or is incomplete', async () => {
    setUp('old');
    await render(BuyerVerify);
    const { body, options } = problem(422, 'This link is invalid or has expired.');
    http.expectOne('/api/v1/buyer/auth/verify-email').flush(body, options);
    await shows('invalid or has expired');

    TestBed.resetTestingModule();
    setUp();
    await render(BuyerVerify);
    await shows('This link is incomplete.');
  });
});

describe('BuyerAccount', () => {
  beforeEach(async () => {
    setUp();
    const loaded = TestBed.inject(BuyerStore).refresh();
    http.expectOne('/api/v1/buyer/me').flush(BUYER);
    await loaded;
    await render(BuyerAccount);
  });

  it('saves changed details with their version', async () => {
    expect(page.querySelector<HTMLButtonElement>('[type=submit]')!.disabled).toBe(true);
    type('[autocomplete=organization]', 'Hotel Green');
    submit();
    const call = http.expectOne('/api/v1/buyer/me');
    expect(call.request.body).toEqual({
      companyName: 'Hotel Green',
      contactName: 'Nadia Perera',
      country: 'LK',
      version: 0,
    });
    call.flush({ ...BUYER, companyName: 'Hotel Green', version: 1 });

    await vi.waitFor(() => expect(TestBed.inject(BuyerStore).buyer()?.version).toBe(1));
  });

  it('offers the latest version after a conflict', async () => {
    type('[autocomplete=organization]', 'Hotel Green');
    submit();
    const { body, options } = problem(409, 'Changed.');
    http.expectOne('/api/v1/buyer/me').flush(body, options);
    await shows('changed in another window');

    page.querySelector<HTMLButtonElement>('.app-alert button')!.click();
    http.expectOne('/api/v1/buyer/me').flush({ ...BUYER, companyName: 'Hotel Red', version: 2 });
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.querySelector<HTMLInputElement>('[autocomplete=organization]')!.value).toBe(
        'Hotel Red',
      );
      expect(page.querySelector('.app-alert')).toBeNull();
    });
  });
});

describe('buyerGuard', () => {
  it('sends strangers to the buyer login', async () => {
    setUp();
    const result = TestBed.runInInjectionContext(() =>
      buyerGuard({} as never, { url: '/buyer/account' } as never),
    ) as Promise<boolean | UrlTree>;
    const { body, options } = problem(401, 'No.');
    http.expectOne('/api/v1/buyer/me').flush(body, options);

    expect(String(await result)).toBe('/buyer/login?returnUrl=%2Fbuyer%2Faccount');
  });
});
