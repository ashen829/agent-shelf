import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import {
  EnrichmentJobResponse,
  SuggestionPage,
  SuggestionResponse,
} from '../../../api/generated/models';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { SuggestionsReview } from './suggestions-review';

const JOB_ID = '0193a0b4-0000-7000-8000-0000000000e1';
const LIST = `/api/v1/enrichment/jobs/${JOB_ID}/suggestions`;

const JOB: EnrichmentJobResponse = {
  id: JOB_ID,
  status: 'COMPLETED',
  model: 'claude-haiku-5-5',
  productsTotal: 20,
  productsFailed: 0,
  suggestionsCreated: 3,
  suggestionsDropped: 0,
  inputTokens: 0,
  outputTokens: 0,
  cacheReadTokens: 0,
  cacheWriteTokens: 0,
  costAmount: '0.001103',
  costCurrency: 'USD',
  flagsCreated: 2,
  failureMessage: null,
  createdAt: '2026-11-20T10:00:00Z',
  submittedAt: '2026-11-20T10:00:05Z',
  finishedAt: '2026-11-20T10:06:00Z',
};

function suggestion(over: Partial<SuggestionResponse>): SuggestionResponse {
  return {
    id: '0193a0b4-0000-7000-8000-00000000f001',
    productId: '0193a0b4-0000-7000-8000-0000000000a1',
    productSku: 'PVC-20',
    productName: 'PVC PIPE 20MM',
    field: 'NAME',
    attributeKey: null,
    attributeLabel: null,
    oldValue: 'PVC PIPE 20MM',
    newValue: 'PVC pipe 20 mm',
    reason: 'Fixed the letter case.',
    confidence: 0.9,
    status: 'PENDING',
    ...over,
  };
}

const NAME = suggestion({});
const CATEGORY = suggestion({
  id: '0193a0b4-0000-7000-8000-00000000f002',
  field: 'CATEGORY',
  oldValue: null,
  newValue: 'Pipes',
  reason: 'Added a category.',
  confidence: 0.6,
});
const OTHER = suggestion({
  id: '0193a0b4-0000-7000-8000-00000000f003',
  productId: '0193a0b4-0000-7000-8000-0000000000a2',
  productSku: 'TAPE-1',
  productName: 'PTFE TAPE',
  newValue: 'PTFE tape',
});

function page(items: SuggestionResponse[], pending = items.length): SuggestionPage {
  return {
    items,
    page: 0,
    size: 25,
    totalItems: items.length,
    totalPages: 1,
    counts: { pending, approved: 4, rejected: 1, outdated: 2 },
  };
}

describe('SuggestionsReview', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function expectList(): TestRequest {
    return http.expectOne((r) => r.url === LIST && r.method === 'GET');
  }

  async function render(overview: { enabled: boolean; latestJob: EnrichmentJobResponse | null }) {
    const fixture = TestBed.createComponent(SuggestionsReview);
    fixture.detectChanges();
    http.expectOne('/api/v1/enrichment').flush(overview);
    fixture.detectChanges();
    // whenStable() would wait for the list request this triggers, so callers flush it first.
    const settle = async () => {
      await fixture.whenStable();
      fixture.detectChanges();
    };
    return { fixture, element: fixture.nativeElement as HTMLElement, settle };
  }

  /** The list request the page sends once it knows the job (or after a reload). */
  async function nextList(items: SuggestionResponse[], pending = items.length) {
    const request = await vi.waitFor(() => expectList());
    request.flush(page(items, pending));
  }

  async function renderList(items: SuggestionResponse[]) {
    const view = await render({ enabled: true, latestJob: JOB });
    await nextList(items);
    await view.settle();
    return view;
  }

  function click(element: HTMLElement, selector: string): void {
    (element.querySelector(selector) as HTMLButtonElement).click();
  }

  it("groups a product's suggestions and shows old and new values", async () => {
    const { element } = await renderList([NAME, CATEGORY, OTHER]);

    const groups = element.querySelectorAll('.group');
    expect(groups).toHaveLength(2);
    expect(groups[0].textContent).toContain('PVC-20');
    expect(groups[0].querySelectorAll('.change')).toHaveLength(2);
    expect(groups[0].textContent).toContain('PVC PIPE 20MM');
    expect(groups[0].textContent).toContain('PVC pipe 20 mm');
    expect(groups[0].textContent).toContain('empty');
    expect(groups[0].textContent).toContain('90% sure');
    expect(groups[1].textContent).toContain('TAPE-1');
    expect(element.querySelector('.summary')?.textContent).toContain('It cost $0.0011');
    expect(element.textContent).toMatch(/To review\s+\(3\)/);
    expect(element.textContent).toMatch(/Approved\s+\(4\)/);
    expect(element.textContent).toMatch(/Not applied\s+\(2\)/);
  });

  it("names a custom field by the supplier's own label", async () => {
    const { element } = await renderList([
      suggestion({
        field: 'ATTRIBUTE',
        attributeKey: 'mileage',
        attributeLabel: 'Mileage (km)',
        oldValue: null,
        newValue: '45000',
      }),
    ]);

    const change = element.querySelector('.change');
    expect(change?.querySelector('.field')?.textContent).toBe('Mileage (km)');
    expect(change?.textContent).toContain('45000');
    expect(element.querySelector('[aria-label="Approve mileage (km) of PVC-20"]')).not.toBeNull();
  });

  it('asks only for the to-review suggestions at first', async () => {
    const { settle } = await render({ enabled: true, latestJob: JOB });

    const request = await vi.waitFor(() => expectList());
    expect(request.request.params.get('status')).toBe('PENDING');
    expect(request.request.params.get('page')).toBe('0');
    expect(request.request.params.get('size')).toBe('25');
    expect(request.request.params.has('minConfidence')).toBe(false);
    request.flush(page([]));
    await settle();
  });

  it('approves one suggestion and reloads the list', async () => {
    const { element, settle } = await renderList([NAME]);

    click(element, 'button[aria-label="Approve name of PVC-20"]');
    const request = http.expectOne(`/api/v1/enrichment/suggestions/${NAME.id}/approve`);
    expect(request.request.method).toBe('POST');
    request.flush({ ...NAME, status: 'APPROVED' });
    await nextList([], 0);
    await settle();
    expect(element.textContent).toContain('Nothing left to review');
  });

  it('says when an approved suggestion was not applied', async () => {
    const { element, settle } = await renderList([NAME]);

    click(element, 'button[aria-label="Approve name of PVC-20"]');
    http
      .expectOne(`/api/v1/enrichment/suggestions/${NAME.id}/approve`)
      .flush({ ...NAME, status: 'OUTDATED' });
    await nextList([]);
    await settle();

    expect(document.body.textContent).toContain('was changed since this was suggested');
  });

  it('rejects one suggestion', async () => {
    const { element, settle } = await renderList([NAME]);

    click(element, 'button[aria-label="Reject name of PVC-20"]');
    http
      .expectOne(`/api/v1/enrichment/suggestions/${NAME.id}/reject`)
      .flush({ ...NAME, status: 'REJECTED' });
    await nextList([]);
    await settle();
  });

  it("shows the server's message when a decision fails", async () => {
    const { element, settle } = await renderList([NAME]);

    click(element, 'button[aria-label="Approve name of PVC-20"]');
    const refused = problem(409, 'This suggestion has already been reviewed.');
    http
      .expectOne(`/api/v1/enrichment/suggestions/${NAME.id}/approve`)
      .flush(refused.body, refused.options);
    await nextList([]);
    await settle();
    expect(document.body.textContent).toContain('already been reviewed');
  });

  it('filters by field and confidence from the first page', async () => {
    const { fixture, settle } = await renderList([NAME]);
    const component = fixture.componentInstance as unknown as {
      filterField(f: 'CATEGORY'): void;
      filterConfidence(v: number): void;
    };

    component.filterField('CATEGORY');
    component.filterConfidence(0.8);

    const request = await vi.waitFor(() => expectList());
    expect(request.request.params.get('field')).toBe('CATEGORY');
    expect(request.request.params.get('minConfidence')).toBe('0.8');
    request.flush(page([]));
    await settle();
    expect(fixture.nativeElement.textContent).toContain('No suggestions match');
  });

  it('approves everything after confirmation, asking again while some remain', async () => {
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(true),
    } as ReturnType<MatDialog['open']>);
    const { element, settle } = await renderList([NAME, OTHER]);
    expect(element.querySelector('.approve-all')?.textContent).toContain('Approve all (2)');

    click(element, '.approve-all');
    const first = await vi.waitFor(() =>
      http.expectOne(`/api/v1/enrichment/jobs/${JOB_ID}/suggestions/approve-all`),
    );
    expect(first.request.body).toEqual({ field: null, minConfidence: null });
    first.flush({ approved: 500, outdated: 3, remaining: 12 });
    const second = await vi.waitFor(() =>
      http.expectOne(`/api/v1/enrichment/jobs/${JOB_ID}/suggestions/approve-all`),
    );
    second.flush({ approved: 12, outdated: 0, remaining: 0 });
    await nextList([], 0);
    await settle();
    expect(document.body.textContent).toContain('Approved 512 suggestions');
    expect(document.body.textContent).toContain('3 left alone');
  });

  it('does not approve everything when the question is cancelled', async () => {
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(false),
    } as ReturnType<MatDialog['open']>);
    const { element, settle } = await renderList([NAME]);

    click(element, '.approve-all');
    await settle();

    http.expectNone((r) => r.method === 'POST');
  });

  it('switches to the flags of the last check', async () => {
    const { fixture, element, settle } = await renderList([NAME]);
    expect(element.querySelector('app-product-flags')).toBeNull();
    expect(element.textContent).toMatch(/Flags\s+\(2\)/);

    const buttons = element.querySelectorAll<HTMLButtonElement>('.views button');
    buttons[1].click();
    fixture.detectChanges();

    expect(element.querySelector('app-product-flags')).not.toBeNull();
    const request = await vi.waitFor(() =>
      http.expectOne((r) => r.url === `/api/v1/enrichment/jobs/${JOB_ID}/flags`),
    );
    request.flush({
      items: [],
      page: 0,
      size: 25,
      totalItems: 0,
      totalPages: 0,
      counts: { open: 0, dismissed: 0 },
    });
    await settle();
    expect(element.textContent).toContain('Nothing to look at');
  });

  it('explains each state before there is anything to review', async () => {
    const off = await render({ enabled: false, latestJob: null });
    await off.settle();
    expect(off.element.textContent).toContain('not switched on');
    off.fixture.destroy();

    const none = await render({ enabled: true, latestJob: null });
    await none.settle();
    expect(none.element.textContent).toContain('No suggestions yet');
    none.fixture.destroy();

    const running = await render({ enabled: true, latestJob: { ...JOB, status: 'SUBMITTED' } });
    await running.settle();
    expect(running.element.textContent).toContain('AI is checking your products');
    running.fixture.destroy();

    const failed = await render({
      enabled: true,
      latestJob: { ...JOB, status: 'FAILED', failureMessage: 'It took too long.' },
    });
    await failed.settle();
    expect(failed.element.textContent).toContain('It took too long.');
  });
});
