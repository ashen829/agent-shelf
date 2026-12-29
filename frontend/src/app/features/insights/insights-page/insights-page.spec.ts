import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { InsightsResponse } from '../../../api/generated/models';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { InsightsPage, percentText } from './insights-page';

const words = (query: string) => ({ query, category: null, filters: [], nearPlace: false });

const REPORT: InsightsResponse = {
  days: 30,
  since: '2026-11-05T10:00:00Z',
  totals: {
    calls: 12,
    searches: 9,
    searchesWithoutResults: 2,
    quotes: 4,
    approved: 1,
    rejected: 1,
    declined: 0,
    expired: 0,
    pending: 2,
    approvalPercent: 50,
  },
  topSearches: [
    {
      terms: words('<b>pvc</b> pipe'),
      times: 5,
      averageResults: 3.5,
      lastAt: '2026-12-04T10:00:00Z',
    },
  ],
  missedSearches: [
    { terms: words('gold bars'), times: 2, lastAt: '2026-12-03T10:00:00Z' },
    {
      terms: {
        query: null,
        category: 'Vehicles',
        filters: [{ key: 'fuel', value: '<i>Diesel</i>' }],
        nearPlace: true,
      },
      times: 1,
      lastAt: '2026-12-03T10:00:00Z',
    },
  ],
  agents: [
    {
      agentId: '0193a0b4-0000-7000-8000-0000000000b1',
      agentName: 'Acme buyer',
      calls: 12,
      searches: 9,
      refusedCalls: 1,
      quotes: 4,
      approved: 1,
      rejected: 1,
      declined: 0,
      expired: 0,
      pending: 2,
      approvalPercent: 50,
    },
  ],
};

const EMPTY: InsightsResponse = {
  ...REPORT,
  totals: { ...REPORT.totals, calls: 0, searches: 0, quotes: 0, approvalPercent: null },
  topSearches: [],
  missedSearches: [],
  agents: [],
};

describe('InsightsPage', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<InsightsPage>;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const expectReport = (days: number) =>
    vi.waitFor(() => {
      fixture.detectChanges();
      return http.expectOne(
        (r) => r.url === '/api/v1/insights' && r.params.get('days') === `${days}`,
      );
    });

  async function render(report: InsightsResponse = REPORT) {
    fixture = TestBed.createComponent(InsightsPage);
    (await expectReport(30)).flush(report);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows the four numbers and the three tables', async () => {
    const page = await render();

    const numbers = [...page.querySelectorAll('.numbers div')].map((d) => d.textContent ?? '');
    expect(numbers[0]).toContain('9');
    expect(numbers[1]).toContain('2');
    expect(numbers[2]).toContain('4');
    expect(numbers[3]).toContain('50%');
    expect(page.querySelectorAll('table')).toHaveLength(3);
    expect(page.textContent).toContain('gold bars');
    expect(page.querySelector('tbody th')?.textContent).toBe('Acme buyer');
  });

  it('shows search text from agents as plain text', async () => {
    const page = await render();

    expect(page.querySelector('.query')?.textContent?.trim()).toBe('<b>pvc</b> pipe');
    expect(page.querySelector('.query b')).toBeNull();
  });

  it('shows the category, filters and place of a search, as plain text', async () => {
    const page = await render();

    const row = [...page.querySelectorAll('.query')].at(-1);
    expect(row?.querySelector('.words')?.textContent).toBe('Any product');
    expect(row?.querySelector('.details')?.textContent).toBe(
      'In Vehicles · fuel: <i>Diesel</i> · near a place',
    );
  });

  it('says so when there is nothing yet, and shows a dash for the approval rate', async () => {
    const page = await render(EMPTY);

    expect(page.querySelectorAll('table')).toHaveLength(0);
    expect(page.textContent).toContain('No searches with results');
    expect(page.textContent).toContain('Every search found something');
    expect(page.textContent).toContain('No agent has used your catalog');
    expect(page.querySelectorAll('.numbers div')[3].textContent).toContain('–');
  });

  it('loads the chosen period', async () => {
    const page = await render();

    (
      page.querySelectorAll('mat-button-toggle')[0].querySelector('button') as HTMLButtonElement
    ).click();
    (await expectReport(7)).flush({ ...REPORT, days: 7 });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page.querySelector('.numbers')).not.toBeNull();
  });

  it('says so when the report cannot be loaded', async () => {
    fixture = TestBed.createComponent(InsightsPage);
    const failed = problem(500, 'Something went wrong. Try again in a moment.');
    (await expectReport(30)).flush(failed.body, failed.options);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(
      (fixture.nativeElement as HTMLElement).querySelector('[role=alert]')?.textContent,
    ).toContain('Something went wrong');
  });

  it('formats the approval rate', () => {
    expect(percentText(null)).toBe('–');
    expect(percentText(undefined)).toBe('–');
    expect(percentText(0)).toBe('0%');
    expect(percentText(67)).toBe('67%');
  });
});
