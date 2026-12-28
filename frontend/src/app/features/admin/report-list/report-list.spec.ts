import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { ReportList } from './report-list';

const REPORT = {
  id: 'r1',
  listingId: 'l1',
  supplierName: 'Lanka Pipes',
  productName: 'PVC pipe',
  buyerId: 'b1',
  buyerCompany: 'Hotel Blue',
  buyerEmail: 'nadia@hotel.example',
  reason: 'WRONG_INFORMATION',
  details: 'Not <b>PVC</b>.',
  createdAt: '2026-12-01T10:00:00Z',
  closedAt: null,
  version: 3,
};

describe('ReportList', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ReportList>;
  let page: HTMLElement;

  async function list(items: object[]) {
    const call = await vi.waitFor(() =>
      http.expectOne((r) => r.method === 'GET' && r.url === '/api/v1/admin/reports'),
    );
    call.flush({ items, page: 0, size: 25, totalItems: items.length, totalPages: 1 });
    await fixture.whenStable();
    return call.request;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ReportList);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('shows what was reported as plain text, with links to both sides', async () => {
    await list([REPORT]);

    expect(page.querySelector('.details')?.textContent).toBe('Not <b>PVC</b>.');
    expect(page.textContent).toContain('Wrong information');
    const links = [...page.querySelectorAll('.who a')].map((a) => a.getAttribute('href'));
    expect(links).toEqual(['/admin/listings/l1', '/admin/buyers?search=nadia@hotel.example']);
  });

  it('closes a report with a note', async () => {
    await list([REPORT]);
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of('The supplier fixed it.'),
    } as never);

    page.querySelector<HTMLButtonElement>('.row button')!.click();
    const call = await vi.waitFor(() => http.expectOne('/api/v1/admin/reports/r1/close'));
    expect(call.request.body).toEqual({ version: 3, note: 'The supplier fixed it.' });
    call.flush({ ...REPORT, closedAt: '2026-12-02T10:00:00Z' });
    await list([]);

    expect(page.textContent).toContain('No open reports');
  });

  it('says why a report could not be closed', async () => {
    await list([REPORT]);
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of('Done'),
    } as never);

    page.querySelector<HTMLButtonElement>('.row button')!.click();
    const call = await vi.waitFor(() => http.expectOne('/api/v1/admin/reports/r1/close'));
    const { body, options } = problem(409, 'This report changed since you opened the page.');
    call.flush(body, options);

    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.querySelector('[role=alert]')?.textContent).toContain('This report changed');
    });
  });
});
