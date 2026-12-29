import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ReviewItem, ReviewPage } from '../../../api/generated/models';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { ReviewList } from './review-list';

const WAITING: ReviewItem = {
  id: '0193a0b4-0000-7000-8000-0000000000d1',
  status: 'LISTED',
  name: 'Lanka Pipes',
  country: 'LK',
  changesInReview: true,
  submittedAt: '2026-12-01T10:00:00Z',
};

describe('ReviewList', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ReviewList>;
  let page: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ReviewList);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  async function answer(items: ReviewItem[]) {
    const call = await vi.waitFor(() => http.expectOne((r) => r.url === '/api/v1/admin/listings'));
    const body: ReviewPage = {
      items,
      page: 0,
      size: 25,
      totalItems: items.length,
      totalPages: 1,
    };
    call.flush(body);
    await fixture.whenStable();
    return call.request.params;
  }

  it('starts with the suppliers who wait and links to each', async () => {
    const params = await answer([WAITING]);

    expect(params.get('filter')).toBe('WAITING');
    expect(params.has('name')).toBe(false);
    expect(page.querySelector('.row a')!.getAttribute('href')).toBe(
      `/admin/listings/${WAITING.id}`,
    );
    expect(page.textContent).toContain('Sri Lanka');
    expect(page.textContent).toContain('New company details');
  });

  it('searches by name', async () => {
    await answer([]);
    expect(page.textContent).toContain('Nobody is waiting');

    page.querySelector<HTMLInputElement>('input[type=search]')!.value = ' pipes ';
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();

    expect((await answer([])).get('name')).toBe('pipes');
    expect(page.textContent).toContain('No listings match');
  });

  it('offers to try again when loading fails', async () => {
    const { body, options } = problem(500, 'An unexpected error occurred.');
    (await vi.waitFor(() => http.expectOne((r) => r.url === '/api/v1/admin/listings'))).flush(
      body,
      options,
    );
    await fixture.whenStable();

    page.querySelector<HTMLButtonElement>('[role=alert] button')!.click();
    fixture.detectChanges();
    await answer([WAITING]);
    expect(page.textContent).toContain('Lanka Pipes');
  });
});
