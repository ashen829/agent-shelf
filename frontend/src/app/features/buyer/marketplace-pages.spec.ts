import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { of } from 'rxjs';
import {
  BuyerProduct,
  BuyerProductHit,
  BuyerQuote,
  BuyerResponse,
} from '../../api/generated/models';
import { Basket, BasketItem } from '../../core/buyer/basket';
import { BuyerStore } from '../../core/buyer/buyer-store';
import { appTestProviders, problem, SITE } from '../../testing/test-setup';
import { basketItem } from './basket-item';

const API = '/api/v1/buyer/marketplace';
const BUYER: BuyerResponse = {
  id: 'b1',
  companyName: 'Hotel Blue',
  contactName: 'Nadia Perera',
  country: 'LK',
  email: 'nadia@hotel.example',
  version: 0,
};
const SUPPLIER = { id: 's1', name: 'Lanka Pipes', city: 'Galle', country: 'LK' };
const HIT: BuyerProductHit = {
  id: 'p1',
  sku: 'PVC-20',
  name: 'PVC pipe 20 mm',
  category: 'Pipes',
  unit: 'm',
  fromPrice: { amount: '170.0000', currency: 'USD' },
  inStock: true,
  thumbnailUrl: null,
  supplier: SUPPLIER,
};
const PRODUCT: BuyerProduct = {
  id: 'p1',
  sku: 'PVC-20',
  name: 'PVC pipe 20 mm',
  description: '<b>Strong</b>',
  category: 'Pipes',
  unit: 'm',
  basePrice: { amount: '185.5000', currency: 'USD' },
  quantityPrices: [{ minQuantity: 50, unitPrice: { amount: '170.0000', currency: 'USD' } }],
  inStock: true,
  fields: [
    { label: 'Pressure', type: 'NUMBER', unit: 'bar', values: ['10'] },
    { label: 'Drinking water', type: 'YES_NO', unit: null, values: ['true'] },
  ],
  photos: [],
  videos: [],
  location: null,
  supplier: SUPPLIER,
  supplierSummary: 'Pipes since 1990.',
  supplierWebsite: 'https://lanka.example',
  deliveryAreas: ['Kandy'],
  saved: false,
};
const QUOTE: BuyerQuote = {
  id: 'q1',
  version: 3,
  reference: 'PO-1',
  leftOut: [],
  messagesOpen: false,
  status: 'PENDING',
  deliveryArea: null,
  createdAt: '2026-12-01T08:00:00Z',
  expiresAt: '2026-12-15T08:00:00Z',
  decidedAt: null,
  supplierMessage: null,
  supplier: SUPPLIER,
  supplierEmail: null,
  lines: [{ productId: 'p1', sku: 'PVC-20', name: 'PVC pipe 20 mm', quantity: 200 }],
};
const item = (id: string, supplier = 's1'): BasketItem => ({
  productId: id,
  name: `Product ${id}`,
  sku: id,
  unit: null,
  supplierId: supplier,
  supplierName: `Supplier ${supplier}`,
  quantity: 5,
});

let http: HttpTestingController;
let harness: RouterTestingHarness;
let page: HTMLElement;

beforeEach(() => {
  sessionStorage.clear();
  TestBed.configureTestingModule({ providers: appTestProviders() });
  http = TestBed.inject(HttpTestingController);
});
afterEach(() => {
  answerConversation();
  http.verify();
});

/** The conversation on a quote page has its own tests: here it is empty. */
function answerConversation(): void {
  http.match((r) => r.url.endsWith('/messages')).forEach((r) => r.flush({ items: [] }));
  http.match((r) => r.url.endsWith('/seen')).forEach((r) => r.flush(null));
}

async function signIn(): Promise<void> {
  const done = TestBed.inject(BuyerStore).refresh();
  http.expectOne('/api/v1/buyer/me').flush(BUYER);
  await done;
}

/** Opens a page the way a signed-in buyer does: both guards ask who is there. */
async function open(url: string): Promise<void> {
  const opened = RouterTestingHarness.create(url);
  await vi.waitFor(() => {
    const { body, options } = problem(401, 'Authentication required.');
    http.expectOne('/api/v1/auth/me').flush(body, options);
  });
  await vi.waitFor(() => http.expectOne('/api/v1/buyer/me').flush(BUYER));
  harness = await opened;
  // The menu asks whether the chat is open.
  await vi.waitFor(() => http.expectOne('/api/v1/site').flush(SITE));
  page = harness.fixture.nativeElement as HTMLElement;
  harness.detectChanges();
}

async function answer(url: string, body: object): Promise<void> {
  await vi.waitFor(() => {
    harness.detectChanges();
    http.expectOne(url).flush(body);
  });
}

const shows = (text: string) =>
  vi.waitFor(async () => {
    answerConversation();
    harness.detectChanges();
    expect(page.textContent.replace(/\s+/g, ' ')).toContain(text);
  });
const button = (label: string) =>
  [...page.querySelectorAll('button')].find((b) => b.textContent.trim() === label)!;

describe('Basket', () => {
  it('belongs to one buyer, survives a reload and keeps its reference until it is empty', async () => {
    const basket = TestBed.inject(Basket);
    basket.put(item('p1'));
    expect(basket.count()).toBe(0); // Nobody is signed in.

    await signIn();
    basket.put(item('p1'));
    basket.put({ ...item('p1'), quantity: 7 });
    basket.put(item('p2'));
    const reference = basket.reference();
    expect(basket.items().map((i) => i.quantity)).toEqual([7, 5]);
    expect(reference).toMatch(/^WEB-[2-9A-Z]{8}$/);
    expect(JSON.parse(sessionStorage.getItem('agentshelf.basket')!).items).toHaveLength(2);

    basket.remove(['p1']);
    expect(basket.reference()).toBe(reference);
    basket.clear();
    expect(sessionStorage.getItem('agentshelf.basket')).toBeNull();
    basket.put(item('p1'));
    expect(basket.reference()).not.toBe(reference);
  });

  it('ignores stored text that is not a basket or is another buyer’s', async () => {
    sessionStorage.setItem(
      'agentshelf.basket',
      JSON.stringify({ buyerId: 'other', reference: 'X', items: [item('p1')] }),
    );
    await signIn();
    expect(TestBed.inject(Basket).count()).toBe(0);
  });

  it('starts empty when the stored text is broken', async () => {
    sessionStorage.setItem('agentshelf.basket', '{"items":[{"name":1}]}');
    await signIn();
    expect(TestBed.inject(Basket).count()).toBe(0);
  });

  it('takes 50 products', async () => {
    await signIn();
    const basket = TestBed.inject(Basket);
    for (let i = 0; i < 51; i++) {
      basket.put(item(`p${i}`));
    }
    expect(basket.count()).toBe(50);
    expect(basket.full()).toBe(true);
  });
});

describe('Basket.putAll', () => {
  it('replaces quantities, and adds everything or nothing', async () => {
    await signIn();
    const basket = TestBed.inject(Basket);
    basket.put(item('p0'));
    expect(basket.putAll([{ ...item('p0'), quantity: 9 }, item('p1')])).toBe(true);
    expect(basket.items().map((i) => [i.productId, i.quantity])).toEqual([
      ['p0', 9],
      ['p1', 5],
    ]);
    const many = Array.from({ length: 49 }, (_, i) => item(`x${i}`));
    expect(basket.putAll(many)).toBe(false);
    expect(basket.count()).toBe(2);
  });
});

describe('MarketSaved', () => {
  const savedPage = (items: object[], page = 0, totalItems = items.length) => ({
    items,
    page,
    size: 20,
    totalItems,
    totalPages: Math.ceil(totalItems / 20),
  });
  const SAVED = { productId: 'p1', name: 'Old name', savedAt: QUOTE.createdAt, product: HIT };
  const GONE = { ...SAVED, productId: 'p2', name: '<b>Gone</b> pipe', product: null };

  it('shows today’s offer, adds to the request, and removes what is gone', async () => {
    await open('/buyer/saved');
    await answer(`${API}/saved?page=0&size=20`, savedPage([SAVED, GONE]));
    await shows('From $170.00 / m');
    await shows('<b>Gone</b> pipeNo longer offered');
    expect(page.textContent).not.toContain('Old name');

    button('Add to request').click();
    await shows('In your request');
    expect(TestBed.inject(Basket).items()[0]).toMatchObject({ productId: 'p1', quantity: 1 });

    page.querySelector<HTMLElement>('[aria-label="Remove <b>Gone</b> pipe"]')!.click();
    await vi.waitFor(() => {
      const sent = http.expectOne(`${API}/saved/p2`);
      expect(sent.request.method).toBe('DELETE');
      sent.flush(null, { status: 204, statusText: 'No Content' });
    });
    await answer(`${API}/saved?page=0&size=20`, savedPage([SAVED]));
    await vi.waitFor(() => {
      harness.detectChanges();
      expect(page.textContent).not.toContain('No longer offered');
    });
  });

  it('goes back a page when the last product of one is removed', async () => {
    await open('/buyer/saved');
    await answer(`${API}/saved?page=0&size=20`, savedPage([SAVED], 0, 21));
    await shows('Lanka Pipes');
    page.querySelector<HTMLElement>('.mat-mdc-paginator-navigation-next')!.click();
    await answer(`${API}/saved?page=1&size=20`, savedPage([GONE], 1, 21));
    await shows('No longer offered');
    button('Remove').click();
    await answer(`${API}/saved/p2`, {});
    await answer(`${API}/saved?page=0&size=20`, savedPage([SAVED], 0, 20));
    await shows('Lanka Pipes');
  });

  it('explains an empty list', async () => {
    await open('/buyer/saved');
    await answer(`${API}/saved?page=0&size=20`, savedPage([]));
    await shows('Nothing saved yet');
  });

  it('offers to try again when the list can’t be read', async () => {
    await open('/buyer/saved');
    await vi.waitFor(() => {
      harness.detectChanges();
      const { body, options } = problem(429, 'That was a lot at once.');
      http.expectOne(`${API}/saved?page=0&size=20`).flush(body, options);
    });
    await shows('That was a lot at once.');
    expect(button('Try again')).toBeTruthy();
  });
});

describe('MarketSearch', () => {
  it('searches only when asked, and shows who sells it and what it costs', async () => {
    await open('/buyer/search');
    await answer(`${API}/categories`, { items: [{ name: 'Pipes', products: 3 }] });
    await shows('What are you looking for?');

    page.querySelector<HTMLInputElement>('[type=search]')!.value = ' pvc ';
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    await answer(`${API}/products?q=pvc&page=0`, {
      items: [HIT, { ...HIT, id: 'p2', fromPrice: null, inStock: false }],
      page: 0,
      size: 20,
      totalItems: 900,
      totalPages: 45,
    });
    await shows('Lanka Pipes · Galle, Sri Lanka');

    expect(TestBed.inject(Router).url).toBe('/buyer/search?q=pvc');
    // The product keeps the search, so its back link leads to these results.
    expect(page.querySelector('a.name')?.getAttribute('href')).toBe('/buyer/products/p1?q=pvc');
    expect(page.textContent).toContain('From $170.00 / m');
    expect(page.textContent).toContain('Price by quote');
    // Only the pages the server answers can be reached.
    expect(page.querySelector('mat-paginator')?.textContent).toContain('of 200');
  });

  it('offers filters by details of the category, and drops them with it', async () => {
    await open('/buyer/search?category=Pipes');
    await answer(`${API}/categories`, {
      items: [
        { name: 'Pipes', parent: 'Plumbing', products: 3 },
        { name: 'Plumbing', products: 4 },
      ],
    });
    await answer(`${API}/filters?category=Pipes`, {
      items: [
        { key: 'made', label: 'Origin', type: 'TEXT', options: [{ value: 'LK', products: 2 }] },
      ],
    });
    const results = { items: [HIT], page: 0, size: 20, totalItems: 1, totalPages: 1 };
    await answer(`${API}/products?category=Pipes&page=0`, results);
    await shows('Origin');

    page.querySelector<HTMLInputElement>('app-detail-filters input')!.click();
    await answer(`${API}/products?category=Pipes&f=made%3ALK&page=0`, results);
    await shows('Origin: LK');
    expect(TestBed.inject(Router).url).toContain('f=made:LK');

    page.querySelector<HTMLButtonElement>('[aria-label="Remove filter Origin: LK"]')!.click();
    await answer(`${API}/products?category=Pipes&page=0`, results);
    expect(TestBed.inject(Router).url).toBe('/buyer/search?category=Pipes');
  });

  it('says when nothing matches', async () => {
    await open('/buyer/search?q=zzz');
    await answer(`${API}/categories`, { items: [] });
    await answer(`${API}/products?q=zzz&page=0`, {
      items: [],
      page: 0,
      size: 20,
      totalItems: 0,
      totalPages: 0,
    });
    await shows('No products match');
    const link = [...page.querySelectorAll('a')].find((a) =>
      a.textContent.includes('Ask the chat'),
    );
    expect(link?.getAttribute('href')).toBe('/buyer/chat?ask=zzz');
  });

  it('shows the reason when a search is refused', async () => {
    await open('/buyer/search?q=a');
    await answer(`${API}/categories`, { items: [] });
    await vi.waitFor(() => {
      harness.detectChanges();
      const { body, options } = problem(429, 'That was a lot at once.');
      http.expectOne(`${API}/products?q=a&page=0`).flush(body, options);
    });
    await shows('That was a lot at once.');
    expect(button('Try again')).toBeTruthy();
  });
});

describe('MarketSearch suggestions', () => {
  it('offers names while typing, and searches for the chosen one', async () => {
    await open('/buyer/search');
    await answer(`${API}/categories`, { items: [] });
    const box = page.querySelector<HTMLInputElement>('[type=search]')!;
    box.focus();
    box.value = ' pip';
    box.dispatchEvent(new Event('input', { bubbles: true }));
    await answer(`${API}/suggestions?q=pip`, { categories: ['Pipes'], products: ['PVC pipe'] });
    const options = await vi.waitFor(() => {
      harness.detectChanges();
      const found = [...document.querySelectorAll<HTMLElement>('mat-option')];
      expect(found.map((o) => o.textContent.trim())).toEqual(['Pipes', 'PVC pipe']);
      return found;
    });

    options[0].click();
    await answer(`${API}/filters?category=Pipes`, { items: [] });
    await answer(`${API}/products?category=Pipes&page=0`, {
      items: [HIT],
      page: 0,
      size: 20,
      totalItems: 1,
      totalPages: 1,
    });
    await shows('1 product.');
    expect(TestBed.inject(Router).url).toBe('/buyer/search?category=Pipes');
    expect(box.value).toBe('');
  });
});

describe('MarketSearch suggestions of one supplier', () => {
  it('asks only for its names, and a chosen name leaves the category', async () => {
    await open('/buyer/search?supplier=s1&category=Pipes');
    await answer(`${API}/categories`, { items: [{ name: 'Pipes', products: 1 }] });
    const none = { items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 };
    await answer(`${API}/filters?category=Pipes&supplierId=s1`, { items: [] });
    await answer(`${API}/products?category=Pipes&supplierId=s1&page=0`, none);
    const box = page.querySelector<HTMLInputElement>('[type=search]')!;
    box.focus();
    box.value = 'tap';
    box.dispatchEvent(new Event('input', { bubbles: true }));
    await answer(`${API}/suggestions?q=tap&supplierId=s1`, { categories: [], products: ['Tape'] });
    await vi.waitFor(() => {
      harness.detectChanges();
      document.querySelector<HTMLElement>('mat-option')!.click();
    });
    await answer(`${API}/products?q=Tape&supplierId=s1&page=0`, none);
    expect(TestBed.inject(Router).url).toBe('/buyer/search?supplier=s1&q=Tape');
  });
});

describe('Minimum order', () => {
  const minimum = (n: number) =>
    page.querySelector<HTMLInputElement>('[type=number]')?.value === String(n);

  it('is where the quantity starts, and less is refused', async () => {
    await open('/buyer/products/p1');
    await answer(`${API}/products/p1`, { ...PRODUCT, minOrderQty: 100 });
    await shows('Minimum order: 100 m');
    await vi.waitFor(() => expect(minimum(100)).toBe(true));

    const quantity = page.querySelector<HTMLInputElement>('[type=number]')!;
    quantity.value = '99';
    quantity.dispatchEvent(new Event('input'));
    button('Add to request').click();
    await shows('Enter a whole number from 100 to 10,000,000');
    expect(TestBed.inject(Basket).count()).toBe(0);

    quantity.value = '150';
    quantity.dispatchEvent(new Event('input'));
    button('Add to request').click();
    expect(TestBed.inject(Basket).items()[0]).toMatchObject({ quantity: 150, minimum: 100 });
  });

  it('holds a request back until every quantity reaches it', async () => {
    await signIn();
    const basket = TestBed.inject(Basket);
    basket.put({ ...item('p1'), quantity: 5, minimum: 20 });
    await open('/buyer/request');
    await shows('Below the minimum order of 20');
    expect(button('Ask for quotes').disabled).toBe(true);
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectNone(`${API}/quotes`);

    const quantity = page.querySelector<HTMLInputElement>('[type=number]')!;
    expect(quantity.getAttribute('aria-invalid')).toBe('true');
    quantity.value = '20';
    quantity.dispatchEvent(new Event('change'));
    await shows('Minimum order: 20');
    expect(button('Ask for quotes').disabled).toBe(false);
  });

  it('is added from the saved list and to a repeated request', () => {
    const hit = { ...HIT, minOrderQty: 30 };
    expect(basketItem(hit, 1)).toMatchObject({ quantity: 30, minimum: 30 });
    expect(basketItem(hit, 80)).toMatchObject({ quantity: 80, minimum: 30 });
    expect(basketItem(HIT, 1)).toMatchObject({ quantity: 1, minimum: null });
  });
});

describe('MarketProduct', () => {
  it('shows a product as text, checks a price and adds it to the request', async () => {
    await open('/buyer/products/p1');
    await answer(`${API}/products/p1`, PRODUCT);
    await shows('<b>Strong</b>');
    await shows('10 bar');
    await shows('Yes');
    await shows('From 50: $170.00');

    const quantity = page.querySelector<HTMLInputElement>('[type=number]')!;
    quantity.value = '0';
    quantity.dispatchEvent(new Event('input'));
    button('Add to request').click();
    await shows('Enter a whole number');
    expect(TestBed.inject(Basket).count()).toBe(0);

    quantity.value = '200';
    quantity.dispatchEvent(new Event('input'));
    button('Check price').click();
    await answer(`${API}/products/p1/price?quantity=200`, {
      quantity: 200,
      unitPrice: { amount: '170.0000', currency: 'USD' },
      total: { amount: '34000.0000', currency: 'USD' },
    });
    await shows('200 cost $34,000.00');
    button('Add to request').click();
    await shows('Request (1)');

    expect(TestBed.inject(Basket).items()[0]).toMatchObject({ productId: 'p1', quantity: 200 });
  });

  it('saves a product for later and takes it off again', async () => {
    await open('/buyer/products/p1');
    await answer(`${API}/products/p1`, PRODUCT);
    await shows('Save for later');
    button('Save for later').click();
    await vi.waitFor(() => {
      const sent = http.expectOne(`${API}/saved/p1`);
      expect(sent.request.method).toBe('PUT');
      sent.flush(null, { status: 204, statusText: 'No Content' });
    });
    await shows('Remove from saved');
    button('Remove from saved').click();
    await vi.waitFor(() => {
      const { body, options } = problem(500, 'Something went wrong.');
      http.expectOne(`${API}/saved/p1`).flush(body, options);
    });
    await shows('Something went wrong.');
    expect(button('Remove from saved')).toBeTruthy();
  });

  it('offers no price check when the supplier gives prices by quote only', async () => {
    await open('/buyer/products/p1');
    await answer(`${API}/products/p1`, { ...PRODUCT, basePrice: null, quantityPrices: [] });
    await shows('Price by quote');
    expect(button('Check price')).toBeUndefined();
  });

  it('sends a report to staff', async () => {
    await open('/buyer/products/p1');
    await answer(`${API}/products/p1`, PRODUCT);
    await shows('Report this product');
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of('Not a pipe'),
    } as never);
    button('Report this product').click();
    await vi.waitFor(() => {
      const sent = http.expectOne(`${API}/reports`);
      expect(sent.request.body).toEqual({
        productId: 'p1',
        reason: 'OTHER',
        details: 'Not a pipe',
      });
      sent.flush(null, { status: 204, statusText: 'No Content' });
    });
  });

  it('says when the product is gone', async () => {
    await open('/buyer/products/p9');
    await vi.waitFor(() => {
      harness.detectChanges();
      const { body, options } = problem(404, 'Product not found.');
      http.expectOne(`${API}/products/p9`).flush(body, options);
    });
    await shows('Product not found.');
  });
});

describe('MarketRequest', () => {
  it('sends the basket and keeps only what was refused', async () => {
    await signIn();
    const basket = TestBed.inject(Basket);
    basket.put(item('p1', 's1'));
    basket.put(item('p2', 's2'));
    const reference = basket.reference();
    await open('/buyer/request');
    await shows('They see who you are: Hotel Blue, Sri Lanka');

    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    await vi.waitFor(() => {
      const sent = http.expectOne(`${API}/quotes`);
      expect(sent.request.body).toEqual({
        reference,
        items: [
          { productId: 'p1', quantity: 5 },
          { productId: 'p2', quantity: 5 },
        ],
        deliveryArea: null,
        notes: null,
      });
      sent.flush({
        quotes: [QUOTE],
        refused: [
          {
            supplier: { id: 's2', name: 'Supplier s2' },
            productIds: ['p2'],
            reason: 'The minimum order is 100.',
          },
        ],
      });
    });
    await shows('Sent to 1 supplier');
    await shows('Supplier s2: The minimum order is 100.');
    expect(basket.items().map((i) => i.productId)).toEqual(['p2']);
    expect(basket.reference()).toBe(reference);
  });

  it('keeps everything when sending fails', async () => {
    await signIn();
    TestBed.inject(Basket).put(item('p1'));
    await open('/buyer/request');
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    await vi.waitFor(() => {
      const { body, options } = problem(422, 'At most 50 quotes a day.');
      http.expectOne(`${API}/quotes`).flush(body, options);
    });
    await shows('At most 50 quotes a day.');
    expect(TestBed.inject(Basket).count()).toBe(1);
  });

  it('leads to the search when it is empty', async () => {
    await open('/buyer/request');
    await shows('Your request is empty');
  });
});

describe('Quotes of a buyer', () => {
  it('lists them with status, and a missing price explained', async () => {
    await open('/buyer/quotes');
    await answer(`${API}/quotes?page=0&size=20`, {
      items: [
        {
          id: 'q1',
          reference: 'PO-1',
          status: 'PENDING',
          subtotal: null,
          itemCount: 1,
          supplierName: 'Lanka Pipes',
          unreadMessages: 1,
          createdAt: QUOTE.createdAt,
          expiresAt: QUOTE.expiresAt,
        },
      ],
      page: 0,
      size: 20,
      totalItems: 1,
      totalPages: 1,
    });
    await shows('Lanka Pipes: PO-1');
    await shows('Price by quote');
    await shows('Waiting for the supplier');
    await shows('1 new message');
  });

  it('shows an approved quote with the offer and the address to order at', async () => {
    await open('/buyer/quotes/q1');
    await answer(`${API}/quotes/q1`, {
      ...QUOTE,
      status: 'APPROVED',
      subtotal: { amount: '34000.0000', currency: 'USD' },
      supplierEmail: 'sales@lanka.example',
      supplierMessage: '<i>Thanks</i>',
    });
    await shows('Nothing is ordered yet');
    await shows('$34,000.00');
    await shows('<i>Thanks</i>');
    expect(page.querySelector('a[href="mailto:sales@lanka.example"]')).not.toBeNull();
  });

  const LINE = { productId: 'p1', name: 'PVC pipe 20 mm', quantity: 200, product: HIT };

  async function askAgain(items: object[]): Promise<void> {
    await open('/buyer/quotes/q1');
    await answer(`${API}/quotes/q1`, { ...QUOTE, status: 'EXPIRED' });
    await shows('Request again');
    button('Request again').click();
    await answer(`${API}/quotes/q1/repeat`, { items });
  }

  it('fills the request with the same products, under a new reference', async () => {
    await askAgain([LINE]);
    await shows('They see who you are');
    expect(TestBed.inject(Router).url).toBe('/buyer/request');
    const basket = TestBed.inject(Basket);
    expect(basket.items()[0]).toMatchObject({ productId: 'p1', quantity: 200 });
    expect(basket.reference()).not.toBe('PO-1');
  });

  it('names what is no longer offered and adds the rest', async () => {
    await askAgain([LINE, { ...LINE, productId: 'p2', name: 'Old hose', product: null }]);
    await shows('No longer offered: Old hose');
    await shows('The others are in your request');
    expect(TestBed.inject(Basket).count()).toBe(1);
  });

  it('adds nothing when the request has no room', async () => {
    await signIn();
    TestBed.inject(Basket).putAll(Array.from({ length: 50 }, (_, i) => item(`x${i}`)));
    await askAgain([LINE]);
    await shows('no room for these products');
    expect(TestBed.inject(Basket).has('p1')).toBe(false);
  });

  it('can’t be repeated while the supplier hasn’t answered', async () => {
    await open('/buyer/quotes/q1');
    await answer(`${API}/quotes/q1`, QUOTE);
    await shows('hasn’t answered yet');
    expect(button('Request again')).toBeUndefined();
  });

  it.each([
    ['PENDING', 'gives the prices with the answer'],
    ['REJECTED', 'can’t offer this'],
    ['DECLINED', 'You declined this offer'],
    ['EXPIRED', 'You can ask again'],
  ])('explains %s', async (status, text) => {
    await open('/buyer/quotes/q1');
    await answer(`${API}/quotes/q1`, { ...QUOTE, status });
    await shows(text);
  });

  const OFFER: BuyerQuote = {
    ...QUOTE,
    status: 'OFFERED',
    messagesOpen: true,
    decidedAt: '2026-12-02T08:00:00Z',
    subtotal: { amount: '18000.0000', currency: 'USD' },
    supplierMessage: 'Only 100 left',
    lines: [
      {
        ...QUOTE.lines[0],
        quantity: 100,
        askedQuantity: 200,
        unitPrice: { amount: '180.0000', currency: 'USD' },
        askedUnitPrice: { amount: '170.0000', currency: 'USD' },
        lineTotal: { amount: '18000.0000', currency: 'USD' },
      },
    ],
    leftOut: [{ sku: 'ELB-20', name: 'Elbow 20 mm', quantity: 4 }],
  };

  async function openOffer(): Promise<void> {
    await open('/buyer/quotes/q1');
    await answer(`${API}/quotes/q1`, OFFER);
    await shows('The supplier offers this instead');
  }

  it('shows what an offer changes, and accepts exactly the version shown', async () => {
    await openOffer();
    await shows('you asked for 200');
    await shows('was $170.00');
    await shows('Not in the offer: Elbow 20 mm');
    expect(button('Request again')).toBeUndefined();

    button('Accept offer').click();
    const sent = await vi.waitFor(() => http.expectOne(`${API}/quotes/q1/accept`));
    expect(sent.request.body).toEqual({ version: 3 });
    sent.flush({
      ...OFFER,
      status: 'APPROVED',
      answeredAt: '2026-12-02T09:00:00Z',
      supplierEmail: 'sales@lanka.example',
    });
    await shows('You accepted the supplier’s offer');
    await shows('sales@lanka.example');
    expect(button('Accept offer')).toBeUndefined();
  });

  it('loads the new offer when the supplier changed it in the meantime', async () => {
    await openOffer();
    button('Accept offer').click();
    const { body, options } = problem(409, 'Changed.');
    (await vi.waitFor(() => http.expectOne(`${API}/quotes/q1/accept`))).flush(body, options);
    await answer(`${API}/quotes/q1`, {
      ...OFFER,
      version: 4,
      subtotal: { amount: '19000.0000', currency: 'USD' },
    });
    await shows('The supplier just changed this quote');
    await shows('$19,000.00');
  });

  it('declines an offer with a reason, or not at all when cancelled', async () => {
    await openOffer();
    const dialog = () => document.querySelector('mat-dialog-container');
    const inDialog = (label: string) =>
      [...(dialog()?.querySelectorAll('button') ?? [])].find(
        (b) => b.textContent?.trim() === label,
      )!;
    button('Decline…').click();
    await vi.waitFor(() => expect(inDialog('Cancel')).toBeTruthy());
    inDialog('Cancel').click();
    await vi.waitFor(() => expect(dialog()).toBeNull());
    http.expectNone(`${API}/quotes/q1/decline`);

    button('Decline…').click();
    await vi.waitFor(() => expect(inDialog('Decline offer')).toBeTruthy());
    const text = dialog()!.querySelector('textarea')!;
    text.value = 'Too dear';
    text.dispatchEvent(new Event('input'));
    inDialog('Decline offer').click();
    const sent = await vi.waitFor(() => http.expectOne(`${API}/quotes/q1/decline`));
    expect(sent.request.body).toEqual({ version: 3, reason: 'Too dear' });
    sent.flush({ ...OFFER, status: 'DECLINED', messagesOpen: false });
    await shows('You declined this offer');
  });

  it('says that an offer ran out', async () => {
    await open('/buyer/quotes/q1');
    await answer(`${API}/quotes/q1`, { ...OFFER, status: 'EXPIRED' });
    await shows('The supplier’s offer ran out');
  });
});
