import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { ReviewResponse } from '../../../api/generated/models';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { ReviewDetail } from './review-detail';

const ID = '0193a0b4-0000-7000-8000-0000000000d1';
const URL = `/api/v1/admin/listings/${ID}`;
const IN_REVIEW: ReviewResponse = {
  id: ID,
  status: 'IN_REVIEW',
  accountName: 'Lanka Pipes Ltd',
  name: 'Lanka Pipes',
  website: 'https://lankapipes.example.com',
  registrationNumber: 'PV 1',
  summary: '<b>Pipes</b>',
  city: 'Colombo',
  country: 'LK',
  contactEmail: 'sales@example.com',
  changesInReview: false,
  submittedAt: '2026-12-01T10:00:00Z',
  version: 3,
};

describe('ReviewDetail', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ReviewDetail>;
  let page: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function history() {
    (await vi.waitFor(() => http.expectOne((r) => r.url === '/api/v1/admin/log'))).flush({
      items: [
        {
          id: '1',
          adminEmail: 'staff@agentshelf.example',
          action: 'LISTING_SENT_BACK',
          targetId: ID,
          targetName: 'Lanka Pipes',
          reason: 'No website.',
          createdAt: '2026-12-01T09:00:00Z',
        },
      ],
      page: 0,
      size: 20,
      totalItems: 1,
      totalPages: 1,
    });
    await fixture.whenStable();
  }

  async function render(listing: ReviewResponse) {
    fixture = TestBed.createComponent(ReviewDetail);
    fixture.componentRef.setInput('id', ID);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    (await vi.waitFor(() => http.expectOne(URL))).flush(listing);
    http
      .expectOne((r) => r.url === `${URL}/products`)
      .flush({
        items: [
          {
            id: 'p1',
            sku: 'CAR-1',
            name: 'Aqua',
            category: 'Cars',
            fields: [{ label: 'Year', value: '2015' }],
          },
        ],
        page: 0,
        size: 10,
        totalItems: 1,
        totalPages: 1,
      });
    await history();
  }

  const button = (name: string) =>
    [...page.querySelectorAll('button')].find((b) => b.textContent!.trim() === name);

  it('shows the company, its products and what staff did before', async () => {
    await render(IN_REVIEW);

    expect(page.textContent).toContain('PV 1');
    expect(page.textContent).toContain('Sri Lanka');
    expect(page.textContent).toContain('<b>Pipes</b>');
    expect(page.textContent).toContain('Year: 2015');
    expect(page.textContent).toContain('Sent a listing back');
    expect(page.querySelector('dd a')!.getAttribute('rel')).toContain('noopener');
    expect(button('Suspend listing')).toBeUndefined();
  });

  it('approves only after all four checks', async () => {
    await render(IN_REVIEW);
    expect(button('Approve')!.disabled).toBe(true);

    page.querySelectorAll<HTMLInputElement>('input[type=checkbox]').forEach((c) => c.click());
    await fixture.whenStable();
    button('Approve')!.click();

    const call = http.expectOne(`${URL}/approve`);
    expect(call.request.body).toEqual({
      version: 3,
      registrationChecked: true,
      websiteChecked: true,
      contactChecked: true,
      productsChecked: true,
    });
    call.flush({ ...IN_REVIEW, status: 'LISTED', submittedAt: null, version: 4 });
    await history();

    expect(button('Approve')).toBeUndefined();
    expect(button('Suspend listing')).toBeDefined();
  });

  it('sends back with the reason, and says when the listing changed meanwhile', async () => {
    await render(IN_REVIEW);
    const open = vi
      .spyOn(TestBed.inject(MatDialog), 'open')
      .mockReturnValue({ afterClosed: () => of('Not your website.') } as never);

    button('Send back')!.click();
    expect(open).toHaveBeenCalled();
    const call = await vi.waitFor(() => http.expectOne(`${URL}/send-back`));
    expect(call.request.body).toEqual({ version: 3, reason: 'Not your website.' });
    const { body, options } = problem(409, 'Changed.');
    call.flush(body, options);
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.textContent).toContain('Nothing was decided');
    });
  });

  it('decides nothing when the dialog is cancelled', async () => {
    await render({ ...IN_REVIEW, status: 'SUSPENDED' });
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(undefined),
    } as never);

    button('Lift suspension')!.click();
    await fixture.whenStable();

    http.expectNone(`${URL}/lift`);
  });

  it('puts new company details next to the ones buyers see', async () => {
    await render({
      ...IN_REVIEW,
      status: 'LISTED',
      changesInReview: true,
      name: 'Big Bank',
      checked: {
        name: 'Lanka Pipes',
        website: IN_REVIEW.website,
        registrationNumber: 'PV 1',
        contactEmail: 'old@example.com',
      },
    });

    const texts = (tag: string) => [...page.querySelectorAll(tag)].map((e) => e.textContent);
    expect(texts('del')).toEqual(['Lanka Pipes', 'old@example.com']);
    expect(texts('ins')).toEqual(['Big Bank', 'sales@example.com']);
    expect(button('Send back')).toBeDefined();
  });
});
