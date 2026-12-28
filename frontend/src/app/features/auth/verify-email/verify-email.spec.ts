import { Location } from '@angular/common';
import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthStore } from '../../../core/auth/auth-store';
import { SiteResponse } from '../../../api/generated/models';
import { SiteInfo } from '../../../core/site/site-info';
import { ACCOUNT, appTestProviders, problem, SITE } from '../../../testing/test-setup';
import { MISSING_LINK } from '../password-form/password-form';
import { VerifyEmail } from './verify-email';

const TOKEN = 'A'.repeat(43);
const URL = '/api/v1/auth/verify-email';

describe('VerifyEmail', () => {
  let http: HttpTestingController;
  let navigateByUrl: ReturnType<typeof vi.spyOn>;
  let replaceState: ReturnType<typeof vi.spyOn>;
  let fixture: ComponentFixture<VerifyEmail>;
  let page: HTMLElement;

  async function open(fragment: string | null, site: SiteResponse | null = SITE): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        ...appTestProviders(),
        { provide: ActivatedRoute, useValue: { snapshot: { fragment } } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    navigateByUrl = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    replaceState = vi.spyOn(TestBed.inject(Location), 'replaceState');
    fixture = TestBed.createComponent(VerifyEmail);
    const request = http.expectOne('/api/v1/site');
    if (site) {
      request.flush(site);
    } else {
      const { body, options } = problem(503, 'Not now.');
      request.flush(body, options);
    }
    await TestBed.inject(SiteInfo).load();
    page = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  }

  async function choose(password: string): Promise<void> {
    const input = page.querySelector('input')!;
    input.value = password;
    input.dispatchEvent(new Event('input'));
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
  }

  afterEach(() => http.verify());

  it('creates the account with the chosen password, signs in and opens the app', async () => {
    await open(TOKEN);
    expect(replaceState).toHaveBeenCalledWith('/verify-email');
    http.expectNone(URL);

    await choose('a long enough password');
    const request = http.expectOne(URL);
    expect(request.request.body).toEqual({
      token: TOKEN,
      password: 'a long enough password',
      termsVersion: null,
    });
    request.flush(ACCOUNT);

    await vi.waitFor(() => expect(navigateByUrl).toHaveBeenCalledWith('/dashboard'));
    expect(TestBed.inject(AuthStore).isSignedIn()).toBe(true);
  });

  it('sends nothing while the password is too short or too long for the server', async () => {
    await open(TOKEN);

    await choose('short');
    await choose('é'.repeat(40));

    http.expectNone(URL);
    expect(page.querySelector('mat-error')?.textContent).toContain('Use 12 to 64 characters.');
  });

  it("shows the server's message when the link is invalid or expired", async () => {
    await open(TOKEN);
    await choose('a long enough password');

    const { body, options } = problem(422, 'This link is invalid or has expired.');
    http.expectOne(URL).flush(body, options);

    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.querySelector('[role=alert]')?.textContent).toContain('invalid or has expired');
    });
    expect(page.querySelector('a[href="/signup"]')).not.toBeNull();
    expect(navigateByUrl).not.toHaveBeenCalled();
  });

  it('needs the supplier agreement accepted when there is one, and sends its version', async () => {
    await open(TOKEN, {
      ...SITE,
      supplierAgreement: { url: 'https://legal.example/s', version: 's-2' },
    });
    const box = page.querySelector<HTMLInputElement>('input[type=checkbox]')!;
    expect(box.checked).toBe(false);
    expect(page.querySelector('a[href="https://legal.example/s"]')).not.toBeNull();

    await choose('a long enough password');
    http.expectNone(URL);
    expect(page.querySelector('[role=alert]')?.textContent).toContain(
      'Accept the supplier agreement',
    );

    box.click();
    await choose('a long enough password');
    const request = http.expectOne(URL);
    expect(request.request.body.termsVersion).toBe('s-2');
    request.flush(ACCOUNT);
  });

  it('shows no form when it can’t tell what there is to accept', async () => {
    await open(TOKEN, null);

    expect(page.querySelector('[role=alert]')?.textContent).toContain('Reload it');
    expect(page.querySelector('form')).toBeNull();
  });

  it('says so when the link has no token, and shows no form', async () => {
    await open(null);

    expect(page.querySelector('[role=alert]')?.textContent).toContain(MISSING_LINK);
    expect(page.querySelector('form')).toBeNull();
  });
});
