import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { QuotePage } from '../../../api/generated/models';
import { ACCOUNT, appTestProviders } from '../../../testing/test-setup';
import { AuthStore } from '../../auth/auth-store';

function pendingPage(total: number): QuotePage {
  return { items: [], page: 0, size: 1, totalItems: total, totalPages: total > 0 ? total : 0 };
}

describe('Shell', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
    const done = TestBed.inject(AuthStore).refresh();
    http.expectOne('/api/v1/auth/me').flush(ACCOUNT);
    await done;
  });

  async function open(pending: number, unread = 0): Promise<HTMLElement> {
    const harness = await RouterTestingHarness.create('/insights');
    const requests = http.match((r) => r.url === '/api/v1/quotes');
    expect(requests.length).toBeGreaterThan(1);
    requests.forEach((r) =>
      r.flush(pendingPage(r.request.params.get('status') === 'PENDING' ? pending : unread)),
    );
    // The page's own requests stay unanswered: wait for the count, not for the whole page.
    await vi.waitFor(() => {
      harness.detectChanges();
      if (pending > 0) {
        expect(harness.fixture.nativeElement.querySelector('.badge')).not.toBeNull();
      }
      if (unread > 0) {
        expect(harness.fixture.nativeElement.querySelector('.dot')).not.toBeNull();
      }
    });
    return harness.fixture.nativeElement as HTMLElement;
  }

  function link(page: HTMLElement, label: string): HTMLAnchorElement | undefined {
    return [...page.querySelectorAll<HTMLAnchorElement>('nav[aria-label=Main] a')].find(
      (a) => a.querySelector('.label')?.textContent?.trim() === label,
    );
  }

  it('groups the navigation under Products and Buyers', async () => {
    const page = await open(0);

    const headings = [...page.querySelectorAll('nav .group-heading')].map((h) => h.textContent);
    expect(headings).toEqual(['Products', 'Buyers']);
    expect(page.querySelectorAll('nav a')).toHaveLength(8);
    expect(link(page, 'Categories')?.getAttribute('href')).toBe('/categories');
  });

  it('shows how many quotes wait, without changing the link’s name', async () => {
    const page = await open(3);
    const quotes = link(page, 'Quotes');

    const badge = quotes?.querySelector('.badge');
    expect(badge?.textContent?.trim()).toBe('3');
    expect(badge?.getAttribute('aria-hidden')).toBe('true');
    const described = page.querySelector(`#${quotes?.getAttribute('aria-describedby')}`);
    expect(described?.textContent).toContain('3 quotes wait for your answer');
    // The description lives outside the link, so the link's name stays "Quotes".
    expect(quotes?.contains(described ?? null)).toBe(false);
    expect(quotes?.textContent?.replace(badge?.textContent ?? '', '').trim()).toBe('Quotes');
  });

  it('marks new messages with a dot, and says so', async () => {
    const page = await open(1, 2);
    const quotes = link(page, 'Quotes');
    const described = page.querySelector(`#${quotes?.getAttribute('aria-describedby')}`);
    expect(described?.textContent).toBe(
      '1 quote waits for your answer, 2 quotes have new messages',
    );
  });

  it('shows no badge when nothing waits', async () => {
    const page = await open(0);

    expect(link(page, 'Quotes')?.querySelector('.badge')).toBeNull();
    expect(link(page, 'Quotes')?.hasAttribute('aria-describedby')).toBe(false);
  });

  it('asks to accept a new supplier agreement, and stops asking afterwards', async () => {
    const store = TestBed.inject(AuthStore);
    const again = store.refresh();
    const termsToAccept = { url: 'https://legal.example/s', version: 's-3' };
    http.expectOne('/api/v1/auth/me').flush({ ...ACCOUNT, termsToAccept });
    await again;
    const page = await open(0);
    const notice = page.querySelector('app-terms-notice')!;
    expect(notice.querySelector('a')?.getAttribute('href')).toBe('https://legal.example/s');

    notice.querySelector('button')!.click();
    const request = http.expectOne('/api/v1/auth/accept-terms');
    expect(request.request.body).toEqual({ version: 's-3' });
    request.flush({ ...ACCOUNT, termsToAccept: null });

    await vi.waitFor(() => expect(store.account()?.termsToAccept).toBeNull());
  });
});
