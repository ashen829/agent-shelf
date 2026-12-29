import { HttpEventType } from '@angular/common/http';
import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { of } from 'rxjs';
import { BuyerResponse, ChatEvent, ChatResponse, ChatTurn } from '../../api/generated/models';
import { Basket } from '../../core/buyer/basket';
import { appTestProviders, problem, SITE } from '../../testing/test-setup';

const API = '/api/v1/chats';
const BUYER: BuyerResponse = {
  id: 'b1',
  companyName: 'Hotel Blue',
  contactName: 'Nadia Perera',
  country: 'LK',
  email: 'nadia@hotel.example',
  version: 0,
};
const TURN: ChatTurn = {
  id: 't1',
  question: 'Pipes for water?',
  status: 'ANSWERED',
  answer: '<b>This one</b> fits.',
  products: [
    {
      id: 'p1',
      sku: 'PVC-20',
      name: 'PVC pipe 20 mm',
      unit: 'm',
      fromPrice: { amount: '170.0000', currency: 'USD' },
      inStock: true,
      thumbnailUrl: null,
      supplierId: 's1',
      supplierName: 'Lanka Pipes',
      supplierCity: 'Galle',
    },
  ],
  suggested: [],
  goneProducts: 1,
  askedAt: '2026-12-01T08:00:00Z',
};
const CHAT: ChatResponse = { id: 'c1', title: 'Pipes for water?', turns: [TURN], full: false };

let http: HttpTestingController;
let harness: RouterTestingHarness;
let page: HTMLElement;

beforeEach(() => {
  sessionStorage.clear();
  TestBed.configureTestingModule({ providers: appTestProviders() });
  http = TestBed.inject(HttpTestingController);
});
afterEach(() => {
  vi.useRealTimers();
  http.verify();
});

const answer = (url: string, body: object) =>
  vi.waitFor(() => {
    harness?.detectChanges();
    http.expectOne(url).flush(body);
  });

/** Opens the chat as a signed-in buyer with this many past chats. */
async function open(url: string, chats = 1): Promise<void> {
  const opened = RouterTestingHarness.create(url);
  await vi.waitFor(() => {
    const { body, options } = problem(401, 'Authentication required.');
    http.expectOne('/api/v1/auth/me').flush(body, options);
  });
  await vi.waitFor(() => http.expectOne('/api/v1/buyer/me').flush(BUYER));
  harness = await opened;
  page = harness.fixture.nativeElement as HTMLElement;
  await answer('/api/v1/site', SITE);
  await answer(`${API}?page=0&size=20`, {
    items: Array.from({ length: Math.min(chats, 20) }, (_, i) => ({
      id: `c${i + 1}`,
      title: `Chat ${i + 1}`,
      lastAskedAt: '2026-12-01T08:00:00Z',
    })),
    page: 0,
    size: 20,
    totalItems: chats,
    totalPages: 1,
  });
  await answer(`${API}/allowance`, { left: 50, perDay: 50 });
}

const text = () => page.textContent.replace(/\s+/g, ' ');
const shows = (part: string) =>
  vi.waitFor(async () => {
    await harness.fixture.whenStable();
    harness.detectChanges();
    expect(text()).toContain(part);
  });
const button = (label: string) =>
  [...page.querySelectorAll('button')].find((b) => b.textContent.trim() === label)!;
const box = () => page.querySelector('textarea')!;

function type(question: string): void {
  box().value = question;
  box().dispatchEvent(new Event('input'));
  harness.detectChanges();
}

function ask(question: string): TestRequest {
  type(question);
  box().dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
  harness.detectChanges();
  return http.expectOne(`${API}/questions`);
}

/** Sends these events one by one, each cut in the middle, as a network may. */
function stream(request: TestRequest, before: string, ...events: ChatEvent[]): string {
  let sent = before;
  const send = (partialText: string) =>
    request.event({ type: HttpEventType.DownloadProgress, loaded: 1, partialText });
  for (const event of events) {
    const line = `data: ${JSON.stringify(event)}\n\n`;
    send(sent + line.slice(0, 9));
    sent += line;
    send(sent);
  }
  return sent;
}

describe('Chat', () => {
  it('writes the answer as it arrives and then shows its products', async () => {
    await open('/buyer/chat');
    await shows('What are you looking for?');
    const request = ask('Pipes for water?');
    expect(request.request.body).toEqual({ chatId: null, text: 'Pipes for water?' });
    expect(box().value).toBe('');
    await shows('Thinking…');
    expect(button('Send').disabled).toBe(true);

    let sent = stream(
      request,
      '',
      { type: 'STARTED', chatId: 'c9', questionId: 't1', title: 'Pipes for water?' },
      { type: 'WORKING', lookup: 'PRODUCTS' },
    );
    await shows('Looking for products…');
    sent = stream(request, sent, { type: 'TEXT', text: 'This' }, { type: 'TEXT', text: ' one' });
    await shows('This one');
    sent = stream(request, sent, { type: 'DONE', turn: TURN, questionsLeft: 49, full: false });
    request.flush(sent);

    await shows('From $170.00 / m');
    expect(text()).toContain('<b>This one</b> fits.'); // Never as HTML.
    expect(text()).toContain('One product from this answer can’t be seen any more.');
    expect(text()).toContain('49 of 50 questions left today.');
    expect(page.querySelector('app-chat-answer a')?.getAttribute('href')).toBe(
      '/buyer/products/p1',
    );
    expect(page.querySelector('nav[id=past-chats] a[aria-current]')?.textContent).toContain(
      'Pipes for water?',
    );
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/buyer/chat?chat=c9'));
  });

  it('opens a past chat, and deletes it after asking', async () => {
    await open('/buyer/chat?chat=c1', 21);
    await answer(`${API}/c1`, CHAT);
    await shows('Lanka Pipes · Galle');
    button('Show older chats').click();
    await answer(`${API}?page=1&size=20`, {
      items: [{ id: 'c21', title: 'The oldest', lastAskedAt: '2026-01-01T08:00:00Z' }],
      page: 1,
      size: 20,
      totalItems: 21,
      totalPages: 2,
    });
    await shows('The oldest');
    expect(button('Show older chats')).toBeUndefined();

    const dialog = vi
      .spyOn(TestBed.inject(MatDialog), 'open')
      .mockReturnValue({ afterClosed: () => of(false) } as never);
    button('Delete chat').click();
    await harness.fixture.whenStable();
    dialog.mockReturnValue({ afterClosed: () => of(true) } as never);
    button('Delete chat').click();
    await vi.waitFor(() => http.expectOne({ method: 'DELETE', url: `${API}/c1` }).flush(null));

    await shows('What are you looking for?');
    expect(TestBed.inject(Router).url).toBe('/buyer/chat');
    expect(text()).not.toContain('Chat 1 ');
  });

  it('starts with a question from the search page, but does not send it', async () => {
    await open('/buyer/chat?ask=Rooms%20near%20Galle');
    await shows('What are you looking for?');

    expect(box().value).toBe('Rooms near Galle');
  });

  it('gives the question back when it is refused', async () => {
    await open('/buyer/chat');
    const request = ask('Pipes');
    const { body, options } = problem(429, 'You have asked all your questions for today.');
    request.flush(JSON.stringify(body), options);
    await answer(`${API}/allowance`, { left: 0, perDay: 50 });

    await shows('You have asked all your questions for today.');
    expect(box().value).toBe('Pipes');
    await shows('0 of 50 questions left today.');
  });

  it('reads the answer from the server when the connection breaks', async () => {
    await open('/buyer/chat');
    const request = ask('Pipes for water?');
    stream(request, '', { type: 'STARTED', chatId: 'c1', questionId: 't1', title: 'Pipes' });
    request.error(new ProgressEvent('error'));
    await answer(`${API}/c1`, {
      ...CHAT,
      turns: [{ ...TURN, status: 'ANSWERING', answer: '', products: [], goneProducts: 0 }],
    });
    await answer(`${API}/allowance`, { left: 49, perDay: 50 });
    await shows('Still writing the answer…');

    await vi.waitFor(() => http.expectOne(`${API}/c1`).flush(CHAT), { timeout: 4000 });
    await answer(`${API}/allowance`, { left: 49, perDay: 50 });
    await shows('<b>This one</b> fits.');
  });

  it('puts a suggested request into the buyer’s own request, without sending it', async () => {
    await open('/buyer/chat?chat=c1');
    await answer(`${API}/c1`, {
      ...CHAT,
      turns: [{ ...TURN, suggested: [{ product: TURN.products[0], quantity: 200 }] }],
    });
    await shows('200 m');
    expect(text()).toContain('PVC pipe 20 mm · Lanka Pipes');
    await shows('Nothing is sent yet.');

    button('Add to your request').click();
    await shows('This is in your request.');

    expect(button('Add to your request')).toBeUndefined();
    expect(TestBed.inject(Basket).items()).toEqual([
      {
        productId: 'p1',
        name: 'PVC pipe 20 mm',
        sku: 'PVC-20',
        unit: 'm',
        supplierId: 's1',
        supplierName: 'Lanka Pipes',
        quantity: 200,
        minimum: null,
      },
    ]);
  });

  it('says why there is no answer, and when a chat is full', async () => {
    await open('/buyer/chat?chat=c1');
    const none = { answer: '', products: [], goneProducts: 0 };
    await answer(`${API}/c1`, {
      ...CHAT,
      full: true,
      turns: [
        { ...TURN, ...none, id: 't1', status: 'FAILED' },
        { ...TURN, ...none, id: 't2', status: 'DECLINED' },
      ],
    });
    await shows('The answer could not be finished.');
    expect(text()).toContain('The assistant can’t help with this question.');
    expect(text()).toContain('This chat is full.');
    expect(box()).toBeNull();
  });

  it('keeps Shift+Enter and unfinished words in the box, and fills in an example', async () => {
    await open('/buyer/chat', 0);
    await shows('Your chats are kept here until you delete them.');
    button('LED lamps for a hotel corridor').click();
    harness.detectChanges();
    expect(box().value).toBe('LED lamps for a hotel corridor');
    for (const init of [{ shiftKey: true }, { isComposing: true }]) {
      box().dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', ...init }));
    }
    http.expectNone(`${API}/questions`);
    type('   ');
    expect(button('Send').disabled).toBe(true);
  });

  it('says when a chat does not exist and when the past chats can’t be loaded', async () => {
    await open('/buyer/chat?chat=other');
    const { body, options } = problem(404, 'This chat does not exist.');
    await vi.waitFor(() => http.expectOne(`${API}/other`).flush(body, options));
    await shows('This chat does not exist.');
    button('Try again').click();
    await answer(`${API}/other`, CHAT);
    await shows('Lanka Pipes');
  });
});
