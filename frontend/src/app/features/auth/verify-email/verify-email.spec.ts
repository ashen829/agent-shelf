import { Location } from '@angular/common';
import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthStore } from '../../../core/auth/auth-store';
import { ACCOUNT, appTestProviders, problem } from '../../../testing/test-setup';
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

  async function open(fragment: string | null): Promise<void> {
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
    expect(request.request.body).toEqual({ token: TOKEN, password: 'a long enough password' });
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

  it('says so when the link has no token, and shows no form', async () => {
    await open(null);

    expect(page.querySelector('[role=alert]')?.textContent).toContain(MISSING_LINK);
    expect(page.querySelector('form')).toBeNull();
  });
});
