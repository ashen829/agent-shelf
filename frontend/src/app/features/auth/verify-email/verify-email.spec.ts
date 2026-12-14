import { Location } from '@angular/common';
import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { AuthStore } from '../../../core/auth/auth-store';
import { ACCOUNT, appTestProviders, problem } from '../../../testing/test-setup';
import { MISSING_LINK, VerifyEmail } from './verify-email';

const TOKEN = 'A'.repeat(43);

describe('VerifyEmail', () => {
  let http: HttpTestingController;
  let navigateByUrl: ReturnType<typeof vi.spyOn>;
  let replaceState: ReturnType<typeof vi.spyOn>;
  let fixture: ComponentFixture<VerifyEmail>;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
    navigateByUrl = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    replaceState = vi.spyOn(TestBed.inject(Location), 'replaceState');
  });

  afterEach(() => http.verify());

  async function open(token?: string): Promise<HTMLElement> {
    fixture = TestBed.createComponent(VerifyEmail);
    if (token !== undefined) {
      fixture.componentRef.setInput('token', token);
    }
    fixture.detectChanges();
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  const settle = async () => {
    await fixture.whenStable();
    fixture.detectChanges();
  };

  it('finishes the sign-up, signs in and opens the app', async () => {
    const element = await open(TOKEN);
    expect(element.querySelector('h1')?.textContent).toContain('Creating your account');

    const request = await vi.waitFor(() => http.expectOne('/api/v1/auth/verify-email'));
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ token: TOKEN });
    request.flush(ACCOUNT);

    await vi.waitFor(() => expect(navigateByUrl).toHaveBeenCalledWith('/'));
    expect(TestBed.inject(AuthStore).isSignedIn()).toBe(true);
  });

  it('takes the token out of the address bar', async () => {
    await open(TOKEN);

    expect(replaceState).toHaveBeenCalledWith('/verify-email');
    (await vi.waitFor(() => http.expectOne('/api/v1/auth/verify-email'))).flush(ACCOUNT);
  });

  it("shows the server's message when the link is invalid or expired", async () => {
    const element = await open(TOKEN);

    const { body, options } = problem(
      422,
      'This link is invalid or has expired. Sign up again to get a new one.',
    );
    (await vi.waitFor(() => http.expectOne('/api/v1/auth/verify-email'))).flush(body, options);
    await vi.waitFor(async () => {
      await settle();
      expect(element.querySelector('[role=alert]')?.textContent).toContain(
        'invalid or has expired',
      );
    });

    expect(element.querySelector('a[href="/signup"]')).not.toBeNull();
    expect(navigateByUrl).not.toHaveBeenCalled();
  });

  it('says so when the link has no token, and sends nothing', async () => {
    const element = await open();
    await settle();

    expect(element.querySelector('[role=alert]')?.textContent).toContain(MISSING_LINK);
    http.expectNone('/api/v1/auth/verify-email');
  });
});
