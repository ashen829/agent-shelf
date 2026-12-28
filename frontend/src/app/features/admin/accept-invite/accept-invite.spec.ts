import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { Location } from '@angular/common';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { MISSING_LINK } from '../../auth/password-form/password-form';
import { AcceptInvite } from './accept-invite';

describe('AcceptInvite', () => {
  async function render(fragment: string | null) {
    TestBed.configureTestingModule({
      providers: [
        ...appTestProviders(),
        { provide: ActivatedRoute, useValue: { snapshot: { fragment } } },
      ],
    });
    const replace = vi.spyOn(TestBed.inject(Location), 'replaceState');
    const fixture = TestBed.createComponent(AcceptInvite);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const choose = async (password: string) => {
      const input = page.querySelector('input')!;
      input.value = password;
      input.dispatchEvent(new Event('input'));
      page.querySelector('form')!.dispatchEvent(new Event('submit'));
      await fixture.whenStable();
    };
    return { fixture, page, replace, choose, http: TestBed.inject(HttpTestingController) };
  }

  it('takes the token out of the address bar and saves the password', async () => {
    const { fixture, page, replace, choose, http } = await render('tok');
    expect(replace).toHaveBeenCalledWith('/admin/accept-invite');

    await choose('short');
    http.expectNone('/api/v1/admin/auth/accept-invite');
    await choose('a long staff password');
    const call = http.expectOne('/api/v1/admin/auth/accept-invite');
    expect(call.request.body).toEqual({ token: 'tok', password: 'a long staff password' });
    call.flush(null, { status: 204, statusText: 'No Content' });
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.textContent).toContain('Your password is saved.');
    });
  });

  it('says when the invitation is no longer valid', async () => {
    const { fixture, page, choose, http } = await render('old');
    await choose('a long staff password');
    const { body, options } = problem(422, 'This invitation is invalid or has expired.');
    http.expectOne('/api/v1/admin/auth/accept-invite').flush(body, options);
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.querySelector('[role=alert]')?.textContent).toContain('has expired');
    });
  });

  it('shows no form without a token', async () => {
    const { page } = await render(null);

    expect(page.textContent).toContain(MISSING_LINK);
    expect(page.querySelector('form')).toBeNull();
  });
});
