import { Location } from '@angular/common';
import { HttpTestingController } from '@angular/common/http/testing';
import { Type } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { ActivatedRoute, Router, UrlTree } from '@angular/router';
import { of } from 'rxjs';
import {
  BuyerResponse,
  ConnectionRequestResponse,
  ConnectionResponse,
  SiteResponse,
} from '../../api/generated/models';
import { AuthStore } from '../../core/auth/auth-store';
import { buyerGuard } from '../../core/buyer/buyer-guard';
import { BuyerStore } from '../../core/buyer/buyer-store';
import { LeaveApp } from '../../shared/leave-app';
import { appTestProviders, problem, SITE } from '../../testing/test-setup';
import { BuyerAccount } from './buyer-account/buyer-account';
import { BuyerConnect } from './buyer-connect/buyer-connect';
import { BuyerConnections } from './buyer-connections/buyer-connections';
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

async function render(component: Type<unknown>, site: SiteResponse = SITE): Promise<void> {
  fixture = TestBed.createComponent(component);
  fixture.detectChanges();
  // Only the pages of a sign-up ask for it.
  http.match('/api/v1/site').forEach((request) => request.flush(site));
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
    await render(BuyerVerify, {
      ...SITE,
      buyerTerms: { url: 'https://legal.example/b', version: 'b-3' },
    });
    await shows('I accept the buyer terms');
    page.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    type('[type=password]', 'a long buyer password');
    submit();
    const call = http.expectOne('/api/v1/buyer/auth/verify-email');
    expect(call.request.body).toEqual({
      token: 'tok',
      password: 'a long buyer password',
      termsVersion: 'b-3',
    });
    call.flush(BUYER);

    expect(replace).toHaveBeenCalledWith('/buyer/verify-email');
    await shows('Your account is ready');
  });

  it('says when the link does not work or is incomplete', async () => {
    setUp('old');
    await render(BuyerVerify);
    await shows('This is the last step');
    type('[type=password]', 'a long buyer password');
    submit();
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
    fixture = TestBed.createComponent(BuyerAccount);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await vi.waitFor(() =>
      http
        .expectOne('/api/v1/buyer/connections?page=0&size=20')
        .flush({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }),
    );
    await fixture.whenStable();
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

describe('BuyerLogin for an assistant', () => {
  it('hands the request back to the server after the login', async () => {
    setUp();
    const to = vi.spyOn(TestBed.inject(LeaveApp), 'to').mockReturnValue();
    fixture = TestBed.createComponent(BuyerLogin);
    page = fixture.nativeElement as HTMLElement;
    fixture.componentRef.setInput('returnUrl', '/oauth2/authorize?client_id=x');
    await fixture.whenStable();
    expect(page.textContent).toContain('Your assistant wants to connect');
    type('[type=email]', BUYER.email);
    type('[type=password]', 'a long buyer password');
    submit();
    http.expectOne('/api/v1/buyer/auth/login').flush(BUYER);

    await vi.waitFor(() => expect(to).toHaveBeenCalledWith('/oauth2/authorize?client_id=x'));
  });
});

describe('BuyerConnect', () => {
  const URL = '/api/v1/buyer/connection-requests/s1';
  let to: ReturnType<typeof vi.spyOn>;

  async function open(more: Partial<ConnectionRequestResponse> = {}): Promise<void> {
    setUp();
    to = vi.spyOn(TestBed.inject(LeaveApp), 'to').mockReturnValue();
    fixture = TestBed.createComponent(BuyerConnect);
    page = fixture.nativeElement as HTMLElement;
    fixture.componentRef.setInput('state', 's1');
    fixture.detectChanges();
    http.expectOne(URL).flush({
      assistant: 'Claude',
      assistantHost: 'claude.ai',
      redirectHost: 'claude.ai',
      onThisComputer: false,
      scopes: ['catalog.read', 'quotes.write'],
      ...more,
    });
    await vi.waitFor(() => http.expectOne('/api/v1/buyer/me').flush(BUYER));
    await shows('Connect Claude?');
  }

  const press = (label: string) =>
    [...page.querySelectorAll('button')].find((b) => b.textContent!.trim() === label)!.click();

  it('says who asks for what, and sends the buyer back after the answer', async () => {
    await open();
    expect(page.textContent).toContain('Hotel Blue (nadia@hotel.example)');
    expect(page.textContent).toContain('Ask suppliers for quotes in your name');
    expect(page.querySelector('[role=note]')).toBeNull();

    press('Allow');
    const call = http.expectOne(URL + '/decision');
    expect(call.request.body).toEqual({ allow: true });
    call.flush({ redirectTo: 'https://claude.ai/callback?code=x' });
    await vi.waitFor(() => expect(to).toHaveBeenCalledWith('https://claude.ai/callback?code=x'));
  });

  it('warns about a program on this computer, and can refuse', async () => {
    await open({ onThisComputer: true, redirectHost: 'localhost' });
    expect(page.querySelector('[role=note]')!.textContent).toContain('your own computer');

    press('Don’t allow');
    const call = http.expectOne(URL + '/decision');
    expect(call.request.body).toEqual({ allow: false });
    const { body, options } = problem(404, 'This request is no longer valid.');
    call.flush(body, options);
    await shows('no longer valid');
    expect(to).not.toHaveBeenCalled();
  });

  it('explains a request the server refused', async () => {
    setUp();
    await render(BuyerConnect);
    await shows('We can’t connect this assistant');
  });
});

describe('BuyerConnections', () => {
  const LIST = '/api/v1/buyer/connections?page=0&size=20';
  const connected = (items: ConnectionResponse[]) =>
    http
      .expectOne(LIST)
      .flush({ items, page: 0, size: 20, totalItems: items.length, totalPages: 1 });

  async function open(): Promise<void> {
    setUp();
    fixture = TestBed.createComponent(BuyerConnections);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await Promise.resolve();
  }

  it('lists the assistants and ends one after asking', async () => {
    await open();
    connected([
      {
        id: 'c1',
        assistant: 'Claude',
        assistantHost: 'claude.ai',
        scopes: ['catalog.read'],
        connectedAt: new Date().toISOString(),
        lastUsedAt: null,
      },
    ]);
    await shows('not used yet');
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(true),
    } as never);
    page.querySelector<HTMLButtonElement>('[aria-label="Disconnect Claude"]')!.click();
    await vi.waitFor(() => {
      const call = http.expectOne('/api/v1/buyer/connections/c1');
      expect(call.request.method).toBe('DELETE');
      call.flush(null, { status: 204, statusText: 'No Content' });
    });
    await vi.waitFor(() => connected([]));
    await shows('No assistant is connected yet');
  });

  it('offers to try again when loading fails', async () => {
    await open();
    const { body, options } = problem(500, 'Something went wrong.');
    http.expectOne(LIST).flush(body, options);
    await shows('Something went wrong.');
    page.querySelector<HTMLButtonElement>('.app-alert button')!.click();
    await vi.waitFor(() => {
      fixture.detectChanges();
      connected([]);
    });
    await shows('No assistant is connected yet');
  });
});
