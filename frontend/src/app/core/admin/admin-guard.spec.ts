import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, UrlTree } from '@angular/router';
import { appTestProviders, problem } from '../../testing/test-setup';
import { adminGuard } from './admin-guard';

describe('adminGuard', () => {
  const run = () =>
    TestBed.runInInjectionContext(() =>
      adminGuard({} as never, { url: '/admin/log' } as never),
    ) as Promise<boolean | UrlTree>;

  beforeEach(() => TestBed.configureTestingModule({ providers: appTestProviders() }));

  it('lets staff in', async () => {
    const result = run();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/admin/auth/me')
      .flush({ id: '1', email: 'staff@agentshelf.example' });

    expect(await result).toBe(true);
  });

  it.each([401, 403])('sends everyone else to the staff login (%i)', async (status) => {
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate');
    const result = run();
    const { body, options } = problem(status, 'No.');
    TestBed.inject(HttpTestingController).expectOne('/api/v1/admin/auth/me').flush(body, options);

    expect(String(await result)).toBe('/admin/login?returnUrl=%2Fadmin%2Flog');
    expect(navigate).not.toHaveBeenCalled();
  });
});
