import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AuthStore } from '../../core/auth/auth-store';
import { InsightsResponse } from '../../api/generated/models';
import { ACCOUNT, appTestProviders, problem } from '../../testing/test-setup';
import { Dashboard } from './dashboard';

describe('Dashboard', () => {
  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    const done = TestBed.inject(AuthStore).refresh();
    TestBed.inject(HttpTestingController).expectOne('/api/v1/auth/me').flush(ACCOUNT);
    await done;
  });

  const EMPTY: InsightsResponse = {
    days: 7,
    since: '2026-11-28T10:00:00Z',
    totals: {
      calls: 0,
      searches: 0,
      searchesWithoutResults: 0,
      quotes: 0,
      approved: 0,
      rejected: 0,
      expired: 0,
      pending: 0,
      approvalPercent: null,
    },
    topSearches: [],
    missedSearches: [],
    agents: [],
  };

  async function render(report: InsightsResponse = EMPTY): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(Dashboard);
    const request = await vi.waitFor(() => {
      fixture.detectChanges();
      return TestBed.inject(HttpTestingController).expectOne(
        (r) => r.url === '/api/v1/insights' && r.params.get('days') === '7',
      );
    });
    request.flush(report);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('greets the supplier and shows their currency', async () => {
    const page = await render();

    expect(page.querySelector('h1')?.textContent).toContain('Welcome, Acme Hardware');
    expect(page.textContent).toContain('Prices in EUR (Euro)');
  });

  it('marks only account creation as done and labels the later steps', async () => {
    const steps = [...(await render()).querySelectorAll('.step')];

    expect(steps).toHaveLength(5);
    expect(steps.filter((s) => s.classList.contains('done'))).toHaveLength(1);
    expect(steps[0].textContent).toContain('(done)');
    expect(steps[1].querySelector('a')?.getAttribute('href')).toBe('/catalog/import');
    expect(steps[2].textContent).toContain('Coming in M2');
  });

  it('explains the empty activity area and links to Insights', async () => {
    const page = await render();

    expect(page.textContent).toContain('No activity yet.');
    expect(page.querySelector('a[href="/insights"]')).not.toBeNull();
  });

  it('shows the last 7 days as four numbers', async () => {
    const page = await render({
      ...EMPTY,
      totals: {
        ...EMPTY.totals,
        calls: 10,
        searches: 8,
        searchesWithoutResults: 3,
        quotes: 2,
        approvalPercent: 50,
      },
    });

    const numbers = [...page.querySelectorAll('.numbers dd')].map((d) => d.textContent?.trim());
    expect(numbers).toEqual(['8', '3', '2', '50%']);
  });

  it('says so when activity cannot be loaded', async () => {
    const fixture = TestBed.createComponent(Dashboard);
    const failed = problem(500, 'Something went wrong.');
    (
      await vi.waitFor(() => {
        fixture.detectChanges();
        return TestBed.inject(HttpTestingController).expectOne('/api/v1/insights?days=7');
      })
    ).flush(failed.body, failed.options);
    await fixture.whenStable();
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('could not be loaded');
  });
});
