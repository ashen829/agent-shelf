import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { QuotePage, QuoteResponse, SettingsResponse } from '../../../api/generated/models';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { QuotesInbox } from './quotes-inbox';

const money = (amount: string) => ({ amount, currency: 'LKR' });

const PENDING: QuoteResponse = {
  id: '0193a0b4-0000-7000-8000-0000000000c1',
  version: 0,
  buyerRef: 'PO-1001',
  agentName: 'Acme buyer',
  pricesHidden: false,
  belowMinimum: false,
  canOffer: false,
  messagesOpen: false,
  unreadMessages: 0,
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
      removed: false,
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
      removed: false,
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

  /** The menu's count of waiting quotes (PendingQuotes): one quote, page size 1. */
  const isCount = (r: {
    method: string;
    url: string;
    params: { get(name: string): string | null };
  }) =>
    r.method === 'GET' &&
    r.url === '/api/v1/quotes' &&
    (r.params.get('status') === 'PENDING' || r.params.get('unread') === 'true') &&
    r.params.get('size') === '1';

  afterEach(() => {
    http.match(isCount).forEach((r) => r.flush(quotePage([])));
    http.match((r) => /\/(messages|seen)$/.test(r.url));
    http.verify();
  });

  const expectList = () =>
    http.expectOne((r) => r.method === 'GET' && r.url === '/api/v1/quotes' && !isCount(r));

  /** What the conversation of a marketplace quote answers. */
  let messages: object[] = [];
  beforeEach(() => (messages = []));

  const settle = async () => {
    for (let i = 0; i < 3; i++) {
      fixture.detectChanges();
      await Promise.resolve();
      http.match((r) => r.url.endsWith('/messages')).forEach((r) => r.flush({ items: messages }));
      http.match((r) => r.url.endsWith('/seen')).forEach((r) => r.flush(null));
      await new Promise((done) => setTimeout(done));
    }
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

  it('opens the quote named in the link, as the dashboard sends it', async () => {
    fixture = TestBed.createComponent(QuotesInbox);
    fixture.componentRef.setInput('open', PENDING.id);
    await vi
      .waitFor(() => {
        fixture.detectChanges();
        return expectList();
      })
      .then((request: TestRequest) => request.flush(quotePage([LISTED])));
    await vi
      .waitFor(() => {
        fixture.detectChanges();
        return http.expectOne(`/api/v1/quotes/${PENDING.id}`);
      })
      .then((request: TestRequest) => request.flush(PENDING));
    await settle();

    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('.summary')?.getAttribute('aria-expanded')).toBe('true');
    expect(element.querySelector('.detail')).not.toBeNull();
  });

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

  it('shows who asks in a quote from the marketplace', async () => {
    const quote: QuoteResponse = {
      ...PENDING,
      agentName: 'Claude',
      pricesHidden: true,
      belowMinimum: true,
      buyer: {
        companyName: 'Hotel <b>Blue</b>',
        contactName: 'Nadia Perera',
        country: 'LK',
        email: 'nadia@hotel.example',
      },
    };
    const element = await render([{ ...quote, items: [] }]);
    expect(element.querySelector('.agent')?.textContent).toBe('Hotel <b>Blue</b>');
    expect(element.querySelector('.meta')?.textContent).toContain('From the marketplace');

    (element.querySelector('.summary') as HTMLButtonElement).click();
    await vi
      .waitFor(() => {
        fixture.detectChanges();
        return http.expectOne(`/api/v1/quotes/${PENDING.id}`);
      })
      .then((request: TestRequest) => request.flush(quote));
    await settle();

    const detail = element.querySelector('.detail') as HTMLElement;
    expect(detail.textContent).toContain('Hotel <b>Blue</b>, Sri Lanka');
    expect(detail.textContent).toContain('Nadia Perera');
    expect(detail.textContent).toContain('the buyer sees them when you approve');
    expect(detail.querySelector('a')?.getAttribute('href')).toBe('mailto:nadia@hotel.example');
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

  const SETTINGS: SettingsResponse = {
    minimumOrder: money('5000.0000'),
    quoteExpiryDays: 7,
    deliveryAreas: [],
    currency: 'LKR',
    version: 1,
    productsLimitedByMaxDiscount: 0,
  };

  async function openPending() {
    const element = await render([LISTED]);
    (element.querySelector('.summary') as HTMLButtonElement).click();
    (
      await vi.waitFor(() => {
        fixture.detectChanges();
        return http.expectOne(`/api/v1/quotes/${PENDING.id}`);
      })
    ).flush(PENDING);
    await settle();
    return element;
  }

  function button(element: HTMLElement, text: string): HTMLButtonElement {
    return [...element.querySelectorAll('button')].find((b) =>
      b.textContent?.includes(text),
    ) as HTMLButtonElement;
  }

  function field(element: HTMLElement, label: string): HTMLInputElement {
    return element.querySelector(`[aria-label="${label}"]`) as HTMLInputElement;
  }

  function type(input: HTMLInputElement | HTMLTextAreaElement, value: string): void {
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  async function startApprove(element: HTMLElement) {
    button(element, 'Approve…').click();
    (
      await vi.waitFor(() => {
        fixture.detectChanges();
        return http.expectOne('/api/v1/rules/settings');
      })
    ).flush(SETTINGS);
    await settle();
  }

  it('offers approve and reject only on a pending quote', async () => {
    const element = await openPending();

    expect(button(element, 'Approve…')).toBeTruthy();
    expect(button(element, 'Reject…')).toBeTruthy();
  });

  it('shows a live total, warns below the minimum, and checks every field', async () => {
    const element = await openPending();
    await startApprove(element);

    expect(element.querySelector('.total-line')?.textContent).toContain('4,000.00');
    expect(element.querySelector('.warn')?.textContent).toContain('below your minimum order');
    expect(field(element, 'Unit price of PVC-20').value).toBe('180');

    type(field(element, 'Quantity of PVC-20'), '40');
    await settle();
    expect(element.querySelector('.total-line')?.textContent).toContain('7,600.00');
    expect(element.querySelector('.warn')).toBeNull();

    type(field(element, 'Unit price of ELB-20'), '0');
    await settle();
    expect(element.textContent).toContain('Use an amount above 0');
    expect(element.querySelector('.total-line')?.textContent).toContain('–');
    expect(button(element, 'Approve quote').disabled).toBe(true);

    element.querySelector<HTMLInputElement>('[aria-label="Keep ELB-20"]')?.click();
    await settle();
    expect(button(element, 'Approve quote').disabled).toBe(false);
    element.querySelector<HTMLInputElement>('[aria-label="Keep PVC-20"]')?.click();
    await settle();
    expect(element.textContent).toContain('Keep at least one line');
    expect(button(element, 'Approve quote').disabled).toBe(true);
  });

  it('works without a minimum order', async () => {
    const element = await openPending();
    button(element, 'Approve…').click();
    (
      await vi.waitFor(() => {
        fixture.detectChanges();
        return http.expectOne('/api/v1/rules/settings');
      })
    ).flush({ ...SETTINGS, minimumOrder: null });
    await settle();

    expect(element.querySelector('.total-line')?.textContent).toContain('4,000.00');
    expect(element.querySelector('.warn')).toBeNull();
  });

  it('approves the kept lines with the changed values and shows the result', async () => {
    const element = await openPending();
    await startApprove(element);
    type(field(element, 'Quantity of PVC-20'), '12');
    type(field(element, 'Unit price of PVC-20'), '170.5');
    element.querySelector<HTMLInputElement>('[aria-label="Keep ELB-20"]')?.click();
    type(element.querySelector('textarea') as HTMLTextAreaElement, ' Friday ');
    await settle();

    button(element, 'Approve quote').click();

    const request = await vi.waitFor(() =>
      http.expectOne((r) => r.method === 'POST' && r.url.endsWith('/approve')),
    );
    expect(request.request.body).toEqual({
      version: 0,
      lines: [{ productId: PENDING.items[0].productId, quantity: 12, unitPrice: '170.5' }],
      message: 'Friday',
    });
    const approved: QuoteResponse = {
      ...PENDING,
      version: 1,
      status: 'APPROVED',
      decidedAt: '2026-12-05T11:00:00Z',
      supplierMessage: 'Friday',
      finalSubtotal: money('2046.0000'),
      items: [
        {
          ...PENDING.items[0],
          finalQuantity: 12,
          finalUnitPrice: money('170.5000'),
          finalLineTotal: money('2046.0000'),
        },
        { ...PENDING.items[1], removed: true },
      ],
    };
    request.flush(approved);
    await vi.waitFor(() => expectList().flush(quotePage([{ ...LISTED, status: 'APPROVED' }])));
    await settle();

    const detail = element.querySelector('.detail') as HTMLElement;
    expect(detail.textContent).toContain('Your message');
    expect(detail.textContent).toContain('Friday');
    expect(detail.textContent).toContain('Removed');
    expect(detail.textContent).toContain('12 ×');
    expect(detail.textContent).toContain('Approved total');
    expect(button(element, 'Approve…')).toBeUndefined();
    expect(element.querySelector('.status')?.textContent).toContain('Approved');
  });

  it('follows a decided quote to its new status when viewing waiting quotes', async () => {
    const element = await render([LISTED]);
    [...element.querySelectorAll('mat-button-toggle button')]
      .find((b) => b.textContent?.includes('Waiting for you'))
      ?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    (
      await vi.waitFor(() => {
        fixture.detectChanges();
        return expectList();
      })
    ).flush(quotePage([LISTED]));
    await settle();
    (element.querySelector('.summary') as HTMLButtonElement).click();
    (
      await vi.waitFor(() => {
        fixture.detectChanges();
        return http.expectOne(`/api/v1/quotes/${PENDING.id}`);
      })
    ).flush(PENDING);
    await settle();
    button(element, 'Reject…').click();
    await settle();
    type(element.querySelector('textarea') as HTMLTextAreaElement, 'No');
    await settle();
    button(element, 'Reject quote').click();

    (await vi.waitFor(() => http.expectOne((r) => r.method === 'POST'))).flush({
      ...PENDING,
      version: 1,
      status: 'REJECTED',
      supplierMessage: 'No',
      decidedAt: '2026-12-05T11:00:00Z',
    });
    const reloaded = await vi.waitFor(() => {
      fixture.detectChanges();
      return expectList();
    });
    expect(reloaded.request.params.get('status')).toBe('REJECTED');
    reloaded.flush(quotePage([{ ...LISTED, status: 'REJECTED' }]));
    await settle();

    expect(element.querySelector('.detail')?.textContent).toContain('Your reason');
    // The menu's counts (waiting quotes, new messages) are asked for again right away.
    expect(http.match(isCount).length).toBe(2);
  });

  it('rejects with a reason, and needs one', async () => {
    const element = await openPending();
    button(element, 'Reject…').click();
    await settle();
    expect(button(element, 'Reject quote').disabled).toBe(true);

    type(element.querySelector('textarea') as HTMLTextAreaElement, ' Out of stock ');
    await settle();
    button(element, 'Reject quote').click();

    const request = await vi.waitFor(() =>
      http.expectOne((r) => r.method === 'POST' && r.url.endsWith('/reject')),
    );
    expect(request.request.body).toEqual({ version: 0, reason: 'Out of stock' });
    request.flush({
      ...PENDING,
      version: 1,
      status: 'REJECTED',
      supplierMessage: 'Out of stock',
      decidedAt: '2026-12-05T11:00:00Z',
    });
    await vi.waitFor(() => expectList().flush(quotePage([{ ...LISTED, status: 'REJECTED' }])));
    await settle();
    expect(element.querySelector('.detail')).not.toBeNull();

    expect(element.querySelector('.detail')?.textContent).toContain('Your reason');
    expect(button(element, 'Reject…')).toBeUndefined();
  });

  it("shows the server's message when a decision is refused", async () => {
    const element = await openPending();
    button(element, 'Reject…').click();
    await settle();
    type(element.querySelector('textarea') as HTMLTextAreaElement, 'No');
    await settle();
    button(element, 'Reject quote').click();

    const refused = problem(422, 'This quote has expired, so it can not be decided any more.');
    (await vi.waitFor(() => http.expectOne((r) => r.method === 'POST'))).flush(
      refused.body,
      refused.options,
    );
    await settle();

    expect(element.querySelector('.detail [role=alert]')?.textContent).toContain('expired');
  });

  it('explains a lost update and loads the latest version', async () => {
    const element = await openPending();
    button(element, 'Reject…').click();
    await settle();
    type(element.querySelector('textarea') as HTMLTextAreaElement, 'No');
    await settle();
    button(element, 'Reject quote').click();

    const conflict = problem(409, 'Someone else changed this.');
    (await vi.waitFor(() => http.expectOne((r) => r.method === 'POST'))).flush(
      conflict.body,
      conflict.options,
    );
    await settle();
    expect(element.querySelector('.detail [role=alert]')?.textContent).toContain(
      'Someone else changed this quote',
    );

    button(element, 'Load the latest version').click();
    (
      await vi.waitFor(() => {
        fixture.detectChanges();
        return http.expectOne(`/api/v1/quotes/${PENDING.id}`);
      })
    ).flush({ ...PENDING, version: 3 });
    await settle();
    expect(element.querySelector('.detail [role=alert]')).toBeNull();
    expect(element.querySelector('textarea')).toBeNull();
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

  const FROM_BUYER: QuoteResponse = {
    ...PENDING,
    canOffer: true,
    messagesOpen: true,
    unreadMessages: 2,
    buyer: {
      companyName: 'Hotel Blue',
      contactName: 'Nadia Perera',
      country: 'LK',
      email: 'nadia@hotel.example',
    },
  };

  async function openRow(quote: QuoteResponse): Promise<HTMLElement> {
    const element = await render([{ ...quote, items: [] }]);
    (element.querySelector('.summary') as HTMLButtonElement).click();
    await expectSoon(`/api/v1/quotes/${quote.id}`, quote);
    return element;
  }

  async function expectSoon(url: string, body: object): Promise<TestRequest> {
    const request = await vi.waitFor(() => {
      fixture.detectChanges();
      return http.expectOne((r) => r.url === url);
    });
    request.flush(body);
    await settle();
    return request;
  }

  it('sends the buyer an offer with the changed lines', async () => {
    const element = await openRow(FROM_BUYER);
    button(element, 'Make an offer…').click();
    await expectSoon('/api/v1/rules/settings', SETTINGS);
    expect(element.textContent).toContain('The buyer then accepts or declines it');
    type(field(element, 'Quantity of PVC-20'), '12');
    element.querySelector<HTMLInputElement>('[aria-label="Keep ELB-20"]')?.click();
    await settle();

    button(element, 'Send offer').click();

    const offered: QuoteResponse = {
      ...FROM_BUYER,
      version: 1,
      status: 'OFFERED',
      decidedAt: '2026-12-05T11:00:00Z',
      finalSubtotal: money('2160.0000'),
      supplierMessage: 'Only 12 left',
      items: [
        {
          ...PENDING.items[0],
          finalQuantity: 12,
          finalUnitPrice: money('180.0000'),
          finalLineTotal: money('2160.0000'),
        },
        { ...PENDING.items[1], removed: true },
      ],
    };
    const sent = await vi.waitFor(() => http.expectOne(`/api/v1/quotes/${PENDING.id}/offer`));
    sent.flush(offered);
    expect(sent.request.body).toEqual({
      version: 0,
      lines: [{ productId: PENDING.items[0].productId, quantity: 12, unitPrice: '180' }],
      message: null,
    });
    await vi.waitFor(() => expectList().flush(quotePage([{ ...offered, items: [] }])));
    await settle();
    expect(element.querySelector('.status')?.textContent).toContain('Waiting for the buyer');
    expect(element.textContent).toContain('Offered total');
    expect(element.querySelector('.summary .total')?.textContent).toContain('2,160.00');
    expect(button(element, 'Approve…')).toBeUndefined();
    expect(button(element, 'Withdraw offer…')).toBeTruthy();

    // A new offer starts from the one it replaces.
    button(element, 'Change offer…').click();
    await expectSoon('/api/v1/rules/settings', SETTINGS);
    expect(field(element, 'Quantity of PVC-20').value).toBe('12');
    expect(element.querySelector<HTMLInputElement>('[aria-label="Keep ELB-20"]')?.checked).toBe(
      false,
    );
  });

  it('makes no offer on a quote of an agent key, and has no messages there', async () => {
    const element = await openPending();
    expect(button(element, 'Make an offer…')).toBeUndefined();
    expect(element.querySelector('app-conversation')).toBeNull();
  });

  it('marks new messages in the list until the quote was opened', async () => {
    messages = [
      { id: 'm1', author: 'BUYER', text: 'Is it UV proof?', createdAt: PENDING.createdAt },
    ];
    const element = await render([{ ...FROM_BUYER, items: [] }]);
    expect(element.querySelector('.meta')?.textContent).toContain('2 new messages');
    (element.querySelector('.summary') as HTMLButtonElement).click();
    await expectSoon(`/api/v1/quotes/${PENDING.id}`, FROM_BUYER);

    expect(element.querySelector('app-conversation')?.textContent).toContain('Is it UV proof?');
    expect(element.querySelector('.meta')?.textContent).not.toContain('new message');
  });

  it('filters quotes with new messages', async () => {
    const element = await render([LISTED]);
    button(element, 'New messages').click();
    const request = await vi.waitFor(() => {
      fixture.detectChanges();
      return expectList();
    });
    expect(request.request.params.get('unread')).toBe('true');
    expect(request.request.params.has('status')).toBe(false);
    request.flush(quotePage([]));
    await settle();
    expect(element.textContent).toContain('No new messages.');
  });

  it('keeps an answered quote open although it is no longer in the list of new messages', async () => {
    const element = await openRow(FROM_BUYER);
    button(element, 'Make an offer…').click();
    await expectSoon('/api/v1/rules/settings', SETTINGS);
    button(element, 'Send offer').click();
    const offered: QuoteResponse = { ...FROM_BUYER, version: 1, status: 'OFFERED' };
    (await vi.waitFor(() => http.expectOne((r) => r.url.endsWith('/offer')))).flush(offered);
    await vi.waitFor(() => expectList().flush(quotePage([])));
    await settle();

    expect(button(element, 'Change offer…')).toBeTruthy();
    (element.querySelector('.summary') as HTMLButtonElement).click();
    await settle();
    expect(element.querySelector('.quote')).toBeNull();
  });

  it('shows a linked quote that is not on this page of the list', async () => {
    fixture = TestBed.createComponent(QuotesInbox);
    fixture.componentRef.setInput('open', PENDING.id);
    (
      await vi.waitFor(() => {
        fixture.detectChanges();
        return expectList();
      })
    ).flush(quotePage([{ ...LISTED, id: 'another' }]));
    await expectSoon(`/api/v1/quotes/${PENDING.id}`, PENDING);

    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelectorAll('.quote')).toHaveLength(2);
    expect(element.querySelector('.quote .detail')).not.toBeNull();
  });
});
