import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { BuyerList } from './buyer-list';

const buyer = (id: string, companyName: string, status: string) => ({
  id,
  companyName,
  contactName: 'Nadia Perera',
  country: 'LK',
  email: `${id}@hotel.example`,
  status,
  createdAt: '2026-12-01T10:00:00Z',
  version: 2,
});

describe('BuyerList', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<BuyerList>;
  let page: HTMLElement;

  async function list(items: object[]) {
    const call = await vi.waitFor(() =>
      http.expectOne((r) => r.method === 'GET' && r.url === '/api/v1/admin/buyers'),
    );
    call.flush({ items, page: 0, size: 25, totalItems: items.length, totalPages: 1 });
    await fixture.whenStable();
    return call.request;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(BuyerList);
    page = fixture.nativeElement as HTMLElement;
  });

  afterEach(() => http.verify());

  function answer(reason: string) {
    return vi
      .spyOn(TestBed.inject(MatDialog), 'open')
      .mockReturnValue({ afterClosed: () => of(reason) } as never);
  }

  const named = (name: string) =>
    page.querySelector<HTMLButtonElement>(`button[aria-label="${name}"]`)!;

  it('starts with the search from the link', async () => {
    fixture.componentRef.setInput('search', 'nadia@hotel.example');
    fixture.detectChanges();

    const request = await list([]);

    expect(request.params.get('search')).toBe('nadia@hotel.example');
    expect(page.textContent).toContain('No buyers match');
  });

  it('suspends an active buyer and lifts a suspension, each with a reason', async () => {
    fixture.detectChanges();
    const both = [buyer('1', 'Hotel Blue', 'ACTIVE'), buyer('2', 'Hotel Red', 'SUSPENDED')];
    await list(both);
    answer('Spam');

    named('Suspend Hotel Blue').click();
    const suspend = await vi.waitFor(() => http.expectOne('/api/v1/admin/buyers/1/suspend'));
    expect(suspend.request.body).toEqual({ version: 2, reason: 'Spam' });
    suspend.flush(both[0]);
    await list(both);

    named('Lift the suspension of Hotel Red').click();
    const lift = await vi.waitFor(() => http.expectOne('/api/v1/admin/buyers/2/lift'));
    lift.flush(both[1]);
    await list(both);
  });

  it('does nothing without a reason, and shows why it was refused', async () => {
    fixture.detectChanges();
    await list([buyer('1', 'Hotel Blue', 'ACTIVE')]);
    const dialog = answer('');
    named('Suspend Hotel Blue').click();
    await fixture.whenStable();
    dialog.mockReturnValue({ afterClosed: () => of('Spam') } as never);
    named('Suspend Hotel Blue').click();

    const { body, options } = problem(422, 'This buyer is already suspended.');
    (await vi.waitFor(() => http.expectOne('/api/v1/admin/buyers/1/suspend'))).flush(body, options);

    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.querySelector('[role=alert]')?.textContent).toContain('already suspended');
    });
  });
});
