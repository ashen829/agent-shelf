import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AuthStore } from '../../core/auth/auth-store';
import {
  AgentKeyPage,
  InsightsResponse,
  ProductPage,
  QuotePage,
  QuoteResponse,
  SettingsResponse,
} from '../../api/generated/models';
import { ACCOUNT, appTestProviders, problem } from '../../testing/test-setup';
import { Dashboard, setupSteps } from './dashboard';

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
    declined: 0,
    expired: 0,
    pending: 0,
    approvalPercent: null,
  },
  topSearches: [],
  missedSearches: [],
  agents: [],
};

const NO_QUOTES: QuotePage = { items: [], page: 0, size: 5, totalItems: 0, totalPages: 0 };
const NO_PRODUCTS: ProductPage = { items: [], page: 0, size: 1, totalItems: 0, totalPages: 0 };
const NO_KEYS: AgentKeyPage = { items: [], page: 0, size: 50, totalItems: 0, totalPages: 0 };
const NO_RULES: SettingsResponse = {
  currency: 'EUR',
  deliveryAreas: [],
  productsLimitedByMaxDiscount: 0,
  quoteExpiryDays: 7,
  version: null,
};

function quote(id: string, agentName: string, amount: string): QuoteResponse {
  return {
    id,
    agentName,
    pricesHidden: false,
    belowMinimum: false,
    canOffer: false,
    messagesOpen: false,
    unreadMessages: 0,
    buyerRef: 'b-1',
    createdAt: new Date(Date.now() - 5 * 60_000).toISOString(),
    expiresAt: new Date(Date.now() + 3 * 86_400_000).toISOString(),
    itemCount: 2,
    items: [],
    status: 'PENDING',
    subtotal: { amount, currency: 'EUR' },
    deliveryArea: 'Colombo',
    version: 0,
  };
}

interface Answers {
  quotes?: QuotePage;
  insights?: InsightsResponse;
  products?: ProductPage;
  rules?: SettingsResponse;
  keys?: AgentKeyPage;
}

describe('Dashboard', () => {
  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    const done = TestBed.inject(AuthStore).refresh();
    TestBed.inject(HttpTestingController).expectOne('/api/v1/auth/me').flush(ACCOUNT);
    await done;
  });

  /** Renders the page and answers each of its requests. */
  async function render(answers: Answers = {}): Promise<HTMLElement> {
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Dashboard);
    const one = (url: string): Promise<TestRequest> =>
      vi.waitFor(() => {
        fixture.detectChanges();
        return http.expectOne((r) => r.url === url);
      });
    (await one('/api/v1/quotes')).flush(answers.quotes ?? NO_QUOTES);
    (await one('/api/v1/insights')).flush(answers.insights ?? EMPTY);
    (await one('/api/v1/products')).flush(answers.products ?? NO_PRODUCTS);
    (await one('/api/v1/rules/settings')).flush(answers.rules ?? NO_RULES);
    (await one('/api/v1/agent-keys')).flush(answers.keys ?? NO_KEYS);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('greets the supplier and shows their currency', async () => {
    const page = await render();

    expect(page.querySelector('h1')?.textContent).toContain('Welcome, Acme Hardware');
    expect(page.textContent).toContain('Prices in EUR (Euro)');
  });

  it('asks only for quotes that wait for an answer', async () => {
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Dashboard);
    const request = await vi.waitFor(() => {
      fixture.detectChanges();
      return http.expectOne((r) => r.url === '/api/v1/quotes');
    });

    expect(request.request.params.get('status')).toBe('PENDING');
    expect(request.request.params.get('size')).toBe('5');
  });

  it('lists waiting quotes with their total and how many more there are', async () => {
    const page = await render({
      quotes: {
        items: [quote('q1', 'Acme buyer', '1250.5000'), quote('q2', 'Beta agent', '80.0000')],
        page: 0,
        size: 5,
        totalItems: 7,
        totalPages: 2,
      },
    });

    const rows = [...page.querySelectorAll('.quote-row')];
    expect(rows).toHaveLength(2);
    expect(rows[0].textContent).toContain('Acme buyer');
    expect(rows[0].textContent).toContain('€1,250.50');
    expect(rows[0].textContent).toContain('to Colombo');
    expect(rows[0].textContent).toContain('Received 5 minutes ago');
    expect(page.querySelector('.more')?.textContent).toContain('5 more waiting');
    // Each row opens its quote on the Quotes page.
    expect(rows[0].getAttribute('href')).toBe('/quotes?open=q1');
  });

  it('says so when no quotes are waiting', async () => {
    const page = await render();

    expect(page.textContent).toContain('No quotes are waiting.');
  });

  it('shows the setup steps a new supplier still has to do, with links', async () => {
    const page = await render();

    const steps = [...page.querySelectorAll('.step')];
    expect(steps).toHaveLength(3);
    expect(page.textContent).toContain('0 of 3 done');
    expect(steps[0].querySelector('a')?.getAttribute('href')).toBe('/catalog/import');
    expect(steps[1].querySelector('a')?.getAttribute('href')).toBe('/rules');
    expect(steps[2].querySelector('a')?.getAttribute('href')).toBe('/agent-access');
  });

  it('hides the setup steps once all are done', async () => {
    const page = await render({
      products: { ...NO_PRODUCTS, totalItems: 12 },
      rules: { ...NO_RULES, version: 3 },
      keys: {
        ...NO_KEYS,
        totalItems: 1,
        items: [
          {
            id: 'k',
            name: 'Acme',
            keyPrefix: 'ash_abcd',
            status: 'ACTIVE',
            createdAt: '2026-12-01T00:00:00Z',
          },
        ],
      },
    });

    expect(page.querySelectorAll('.step')).toHaveLength(0);
    expect(page.textContent).not.toContain('Finish setting up');
  });

  it('shows the last 7 days as four numbers and what buyers did not find', async () => {
    const page = await render({
      insights: {
        ...EMPTY,
        totals: {
          ...EMPTY.totals,
          calls: 10,
          searches: 8,
          searchesWithoutResults: 3,
          quotes: 2,
          approvalPercent: 50,
        },
        missedSearches: [
          {
            terms: { query: 'drones', category: 'Toys', filters: [], nearPlace: false },
            times: 3,
            lastAt: '2026-12-18T10:00:00Z',
          },
        ],
      },
    });

    const numbers = [...page.querySelectorAll('.numbers app-stat dd:first-of-type')].map((d) =>
      d.textContent?.trim(),
    );
    expect(numbers).toEqual(['8', '3', '2', '50%']);
    expect(page.querySelector('.missed')?.textContent).toContain('drones · In Toys');
    expect(page.querySelector('.missed')?.textContent).toContain('3 times');
    expect(page.querySelector('a[href="/insights"]')).not.toBeNull();
  });

  it('explains the empty activity area instead of showing zeros', async () => {
    const page = await render();

    expect(page.textContent).toContain('No agent activity yet');
    expect(page.querySelector('.numbers')).toBeNull();
  });

  it('says so when quotes or activity cannot be loaded', async () => {
    const failed = problem(500, 'Something went wrong.');
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Dashboard);
    for (const url of ['/api/v1/quotes', '/api/v1/insights']) {
      (
        await vi.waitFor(() => {
          fixture.detectChanges();
          return http.expectOne((r) => r.url === url);
        })
      ).flush(failed.body, failed.options);
    }
    http.expectOne((r) => r.url === '/api/v1/products').flush(NO_PRODUCTS);
    http.expectOne((r) => r.url === '/api/v1/rules/settings').flush(NO_RULES);
    http.expectOne((r) => r.url === '/api/v1/agent-keys').flush(NO_KEYS);
    await fixture.whenStable();
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent;
    expect(text).toContain('Quotes could not be loaded');
    expect(text).toContain('Agent activity could not be loaded');
  });
});

describe('setupSteps', () => {
  it('shows nothing until every answer is in, so a failed request never shows a to-do list', () => {
    expect(setupSteps({ products: null, rulesSaved: true, activeKeys: true })).toEqual([]);
    expect(setupSteps({ products: 3, rulesSaved: null, activeKeys: true })).toEqual([]);
  });

  it('marks each step done from the data', () => {
    const steps = setupSteps({ products: 5, rulesSaved: false, activeKeys: true });

    expect(steps.map((s) => s.done)).toEqual([true, false, true]);
  });

  it('shows nothing once all steps are done', () => {
    expect(setupSteps({ products: 1, rulesSaved: true, activeKeys: true })).toEqual([]);
  });
});
