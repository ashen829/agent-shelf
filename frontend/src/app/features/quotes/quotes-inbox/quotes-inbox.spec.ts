import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { QuotePage, QuoteResponse } from '../../../api/generated/models';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { QuotesInbox } from './quotes-inbox';

const money = (amount: string) => ({ amount, currency: 'LKR' });

const PENDING: QuoteResponse = {
  id: '0193a0b4-0000-7000-8000-0000000000c1',
  buyerRef: 'PO-1001',
  agentName: 'Acme buyer',
  status: 'PENDING',
  deliveryArea: 'Colombo',
  notes: 'Please <b>hurry</b>\nThanks',
  subtotal: money('4000.0000'),
  itemCount: 2,
  expiresAt: '2026-12-12T10:00:00Z',
  createdAt: '2026-12-05T10:00:00Z',
  items: [
    {
      productId: '0193a0b4-0000-7000-8000-0000000000a1',
      sku: 'PVC-20',
      name: 'PVC pipe 20 mm',
      quantity: 20,
      unitPrice: money('180.0000'),
      lineTotal: money('3600.0000'),
      tierMinQuantity: 10,
      limitedByMaxDiscount: true,
      stockAtRequest: 120,
      shortOnStock: false,
    },
    {
      productId: '0193a0b4-0000-7000-8000-0000000000a2',
      sku: 'ELB-20',
      name: 'Elbow 20 mm',
      quantity: 10,
      unitPrice: money('40.0000'),
      lineTotal: money('400.0000'),
      limitedByMaxDiscount: false,
      stockAtRequest: 4,
      shortOnStock: true,
    },
  ],
};

function quotePage(items: QuoteResponse[]): QuotePage {
  return { items, page: 0, size: 20, totalItems: items.length, totalPages: 1 };
}

describe('QuotesInbox', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<QuotesInbox>;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const expectList = () => http.expectOne((r) => r.method === 'GET' && r.url === '/api/v1/quotes');

  const settle = async () => {
    await fixture.whenStable();
    fixture.detectChanges();
  };

  async function render(items: QuoteResponse[] = []) {
    fixture = TestBed.createComponent(QuotesInbox);
    await vi
      .waitFor(() => {
        fixture.detectChanges();
        return expectList();
      })
      .then((request: TestRequest) => request.flush(quotePage(items)));
    await settle();
    return fixture.nativeElement as HTMLElement;
  }

  it('says so when there are no quotes', async () => {
    const element = await render([]);

    expect(element.querySelector('h1')?.textContent).toBe('Quotes');
    expect(element.textContent).toContain('No quotes yet');
  });

  const LISTED: QuoteResponse = { ...PENDING, items: [] };

  it('lists quotes with agent, status and total', async () => {
    const element = await render([LISTED]);

    const row = element.querySelector('.quote') as HTMLElement;
    expect(row.textContent).toContain('Acme buyer');
    expect(row.textContent).toContain('Waiting for you');
    expect(row.textContent).toContain('2 lines');
    expect(row.textContent).toContain('4,000.00');
    expect(element.querySelector('table')).toBeNull();
  });

  it('opens a quote to show the agent text as plain text, and the lines', async () => {
    const element = await render([LISTED]);

    (element.querySelector('.summary') as HTMLButtonElement).click();
    const request = await vi.waitFor(() => {
      fixture.detectChanges();
      return http.expectOne(`/api/v1/quotes/${PENDING.id}`);
    });
    request.flush(PENDING);
    await settle();

    const detail = element.querySelector('.detail') as HTMLElement;
    expect(element.querySelector('.summary')?.getAttribute('aria-expanded')).toBe('true');
    expect(detail.textContent).toContain('more than you had in stock');
    expect(detail.textContent).toContain('From the agent: reference');
    expect(detail.textContent).toContain('PO-1001');
    expect(detail.textContent).toContain('Colombo');
    expect(detail.textContent).toContain('From the agent: notes');
    expect(detail.querySelector('.notes')?.textContent).toBe('Please <b>hurry</b>\nThanks');
    expect(detail.querySelector('b')).toBeNull();
    const lines = [...detail.querySelectorAll('tbody tr')].map((r) => r.textContent ?? '');
    expect(lines).toHaveLength(2);
    expect(lines[0]).toContain('PVC-20');
    expect(lines[0]).toContain('Held at your maximum discount');
    expect(lines[1]).toContain('Only 4 in stock');

    (element.querySelector('.summary') as HTMLButtonElement).click();
    await settle();
    expect(element.querySelector('.detail')).toBeNull();
  });

  it('filters by status and goes back to the first page', async () => {
    const element = await render([LISTED]);

    const toggle = [...element.querySelectorAll('mat-button-toggle button')].find((b) =>
      b.textContent?.includes('Approved'),
    ) as HTMLButtonElement;
    toggle.click();

    const request = await vi.waitFor(() => {
      fixture.detectChanges();
      return http.expectOne((r) => r.url === '/api/v1/quotes');
    });
    expect(request.request.params.get('status')).toBe('APPROVED');
    expect(request.request.params.get('page')).toBe('0');
    request.flush(quotePage([]));
    await settle();

    expect(element.textContent).toContain('No quotes with this status.');
  });

  it('says so when a quote cannot be opened', async () => {
    const element = await render([LISTED]);

    (element.querySelector('.summary') as HTMLButtonElement).click();
    const failed = problem(404, 'Quote not found.');
    (
      await vi.waitFor(() => {
        fixture.detectChanges();
        return http.expectOne(`/api/v1/quotes/${PENDING.id}`);
      })
    ).flush(failed.body, failed.options);
    await settle();

    expect(element.querySelector('.detail [role=alert]')?.textContent).toContain('not found');
  });

  it('says so when the quotes cannot be loaded', async () => {
    fixture = TestBed.createComponent(QuotesInbox);
    const failed = problem(500, 'Something went wrong. Try again in a moment.');
    (
      await vi.waitFor(() => {
        fixture.detectChanges();
        return expectList();
      })
    ).flush(failed.body, failed.options);
    await settle();

    expect(
      (fixture.nativeElement as HTMLElement).querySelector('[role=alert]')?.textContent,
    ).toContain('Something went wrong');
  });
});
