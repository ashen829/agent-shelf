import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { appTestProviders } from '../../../testing/test-setup';
import { AdminLog } from './admin-log';

describe('AdminLog', () => {
  it('shows who did what, to whom and why', async () => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AdminLog);
    fixture.detectChanges();
    const line = {
      adminEmail: 'staff@agentshelf.example',
      targetId: 't',
      targetName: 'Lanka Pipes',
      createdAt: '2026-12-01T10:00:00Z',
    };
    (await vi.waitFor(() => http.expectOne((r) => r.url === '/api/v1/admin/log'))).flush({
      items: [
        { ...line, id: '1', action: 'LISTING_SUSPENDED', reason: 'Fraud.' },
        { ...line, id: '2', action: 'SOMETHING_NEW' },
      ],
      page: 0,
      size: 25,
      totalItems: 2,
      totalPages: 1,
    });
    await fixture.whenStable();

    const text = (fixture.nativeElement as HTMLElement).textContent!;
    expect(text).toContain('Suspended a listing: Lanka Pipes');
    expect(text).toContain('Fraud.');
    expect(text).toContain('SOMETHING_NEW');
    http.verify();
  });
});
