import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ChatResponse, SiteResponse } from '../../../api/generated/models';
import { appTestProviders, problem, SITE } from '../../../testing/test-setup';

const API = '/api/v1/visitor/chats';
const CHAT: ChatResponse = {
  id: 'c1',
  title: 'Pipes?',
  full: false,
  turns: [
    {
      id: 't1',
      question: 'Pipes?',
      status: 'ANSWERED',
      answer: 'This one.',
      products: [
        {
          id: 'p1',
          sku: 'PVC-20',
          name: 'PVC pipe 20 mm',
          unit: 'm',
          inStock: null,
          thumbnailUrl: null,
          supplierId: 's1',
          supplierName: 'Lanka Pipes',
          supplierCity: null,
        },
      ],
      suggested: [],
      goneProducts: 0,
      askedAt: '2026-12-01T08:00:00Z',
    },
  ],
};
CHAT.turns[0].suggested = [{ product: CHAT.turns[0].products[0], quantity: 200 }];

describe('VisitorChat', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  const main = () => harness.fixture.nativeElement.querySelector('main') as HTMLElement;
  const text = () => main().textContent.replace(/\s+/g, ' ');
  const shows = (part: string) =>
    vi.waitFor(async () => {
      await harness.fixture.whenStable();
      harness.detectChanges();
      expect(text()).toContain(part);
    });
  const answer = (url: string, body: object) =>
    vi.waitFor(() => {
      harness.detectChanges();
      http.expectOne(url).flush(body);
    });

  async function open(url: string, site: Partial<SiteResponse> = {}): Promise<void> {
    harness = await RouterTestingHarness.create(url);
    await answer('/api/v1/site', { ...SITE, ...site });
  }

  async function nobodySignedIn(): Promise<void> {
    const { body, options } = problem(401, 'Authentication required.');
    await vi.waitFor(() => http.expectOne('/api/v1/buyer/me').flush(body, options));
  }

  it('shows a visitor their chats, without prices, stock or anything to send', async () => {
    await open('/chat?chat=c1');
    await nobodySignedIn();
    await answer(`${API}?page=0&size=20`, {
      items: [{ id: 'c1', title: 'Pipes?', lastAskedAt: '2026-12-01T08:00:00Z' }],
      page: 0,
      size: 20,
      totalItems: 1,
      totalPages: 1,
    });
    await answer(`${API}/allowance`, { left: 4, perDay: 5 });
    await answer(`${API}/c1`, CHAT);

    await shows('PVC pipe 20 mm');
    await shows('Log in as a buyer to see prices and stock.');
    expect(text()).toContain('To send this, create a free buyer account.');
    expect(text()).toContain('4 of 5 questions left today.');
    for (const part of ['Price by quote', 'In stock', 'Out of stock', 'Add to your request']) {
      expect(text()).not.toContain(part);
    }
    expect(main().querySelector('a[href^="/buyer/products"]')).toBeNull();
    expect(main().querySelectorAll('h1')).toHaveLength(1);
  });

  it('takes a signed-in buyer to the same chat in their account', async () => {
    const go = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    await open('/chat?chat=c1');
    await vi.waitFor(() => http.expectOne('/api/v1/buyer/me').flush({ id: 'b1' }));

    await vi.waitFor(() =>
      expect(go).toHaveBeenCalledWith(['/buyer/chat'], {
        queryParams: { chat: 'c1' },
        replaceUrl: true,
      }),
    );
  });

  it('says so when only buyers may chat', async () => {
    await open('/chat', { chatForVisitors: false });
    await nobodySignedIn();
    await shows('The chat is open to buyers with an account.');
    expect(main().querySelector('a[href="/buyer/signup"]')).not.toBeNull();
  });

  it('says so when the chat is closed', async () => {
    await open('/chat', { chatOpen: false, chatForVisitors: false });
    await shows('The chat isn’t open yet.');
  });

  it('asks for a reload when nothing is known', async () => {
    harness = await RouterTestingHarness.create('/chat');
    const { body, options } = problem(503, 'Not now.');
    await vi.waitFor(() => http.expectOne('/api/v1/site').flush(body, options));
    await shows('Please reload the page.');
  });
});
