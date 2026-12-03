import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { FlagPage, FlagResponse } from '../../../api/generated/models';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { ProductFlags } from './product-flags';

const JOB_ID = '0193a0b4-0000-7000-8000-0000000000e1';
const LIST = `/api/v1/enrichment/jobs/${JOB_ID}/flags`;

const DUPLICATE: FlagResponse = {
  id: '0193a0b4-0000-7000-8000-00000000d001',
  kind: 'DUPLICATE',
  productId: '0193a0b4-0000-7000-8000-0000000000a1',
  productSku: 'PVC-20',
  productName: 'PVC pipe 20 mm',
  otherProductId: '0193a0b4-0000-7000-8000-0000000000a2',
  otherProductSku: 'PVC-20B',
  otherProductName: 'PVC Pipe 20 mm',
  reason: 'The name is 100% like "PVC Pipe 20 mm" (PVC-20B).',
  status: 'OPEN',
};
const ODD: FlagResponse = {
  id: '0193a0b4-0000-7000-8000-00000000d002',
  kind: 'ODD_PRICE',
  productId: '0193a0b4-0000-7000-8000-0000000000a3',
  productSku: 'SEAL-1',
  productName: 'Foam sealant',
  otherProductId: null,
  otherProductSku: null,
  otherProductName: null,
  reason:
    'The price 5000 is about 50 times higher than the median (100) of "Pipes" products sold per m.',
  status: 'OPEN',
};

function page(items: FlagResponse[]): FlagPage {
  return {
    items,
    page: 0,
    size: 25,
    totalItems: items.length,
    totalPages: 1,
    counts: { open: items.length, dismissed: 3 },
  };
}

describe('ProductFlags', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function expectList(): TestRequest {
    return http.expectOne((r) => r.url === LIST && r.method === 'GET');
  }

  async function render(items: FlagResponse[]) {
    const fixture = TestBed.createComponent(ProductFlags);
    fixture.componentRef.setInput('jobId', JOB_ID);
    fixture.detectChanges();
    const request = await vi.waitFor(() => expectList());
    expect(request.request.params.get('status')).toBe('OPEN');
    request.flush(page(items));
    await fixture.whenStable();
    fixture.detectChanges();
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('lists flags with their reasons and links to the products', async () => {
    const { element } = await render([DUPLICATE, ODD]);

    const rows = element.querySelectorAll('.flag');
    expect(rows).toHaveLength(2);
    expect(rows[0].textContent).toContain('Possible duplicate');
    expect(rows[0].textContent).toContain('PVC-20');
    expect(rows[0].textContent).toContain('is 100% like');
    expect(rows[0].querySelector(`a[href="/catalog/${DUPLICATE.productId}"]`)).not.toBeNull();
    expect(rows[0].querySelector(`a[href="/catalog/${DUPLICATE.otherProductId}"]`)).not.toBeNull();
    expect(rows[0].textContent).toContain('Compare with');
    expect(rows[1].textContent).toContain('Odd price');
    expect(rows[1].textContent).toContain('50 times higher');
    expect(rows[1].textContent).not.toContain('Compare with');
    expect(element.textContent).toMatch(/To look at\s+\(2\)/);
    expect(element.textContent).toMatch(/Dismissed\s+\(3\)/);
  });

  it('dismisses a flag and reloads the list', async () => {
    const { fixture, element } = await render([DUPLICATE]);

    (
      element.querySelector(
        'button[aria-label="Dismiss possible duplicate for PVC-20"]',
      ) as HTMLButtonElement
    ).click();
    const dismiss = http.expectOne(`/api/v1/enrichment/flags/${DUPLICATE.id}/dismiss`);
    expect(dismiss.request.method).toBe('POST');
    dismiss.flush({ ...DUPLICATE, status: 'DISMISSED' });
    const reload = await vi.waitFor(() => expectList());
    reload.flush(page([]));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.textContent).toContain('Nothing to look at');
    expect(document.body.textContent).toContain('Dismissed the possible duplicate for PVC-20.');
  });

  it("shows the server's message when dismissing fails", async () => {
    const { fixture, element } = await render([ODD]);

    (
      element.querySelector(
        'button[aria-label="Dismiss odd price for SEAL-1"]',
      ) as HTMLButtonElement
    ).click();
    const refused = problem(409, 'This flag has already been dismissed.');
    http
      .expectOne(`/api/v1/enrichment/flags/${ODD.id}/dismiss`)
      .flush(refused.body, refused.options);
    (await vi.waitFor(() => expectList())).flush(page([]));
    await fixture.whenStable();

    expect(document.body.textContent).toContain('already been dismissed');
  });

  it('filters by kind and shows dismissed flags without a button', async () => {
    const { fixture, element } = await render([DUPLICATE]);
    const component = fixture.componentInstance as unknown as {
      filterKind(k: 'ODD_PRICE'): void;
      showStatus(s: 'DISMISSED'): void;
    };

    component.filterKind('ODD_PRICE');
    component.showStatus('DISMISSED');
    const request = await vi.waitFor(() => expectList());
    expect(request.request.params.get('kind')).toBe('ODD_PRICE');
    expect(request.request.params.get('status')).toBe('DISMISSED');
    request.flush(page([{ ...ODD, status: 'DISMISSED' }]));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelectorAll('.flag')).toHaveLength(1);
    expect(element.querySelector('.flag button')).toBeNull();
  });

  it('explains when a filter matches nothing', async () => {
    const { fixture, element } = await render([DUPLICATE]);
    const component = fixture.componentInstance as unknown as { filterKind(k: 'ODD_PRICE'): void };

    component.filterKind('ODD_PRICE');
    (await vi.waitFor(() => expectList())).flush(page([]));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.textContent).toContain('No flags match');
  });
});
