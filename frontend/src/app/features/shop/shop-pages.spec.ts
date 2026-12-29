import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Meta, Title } from '@angular/platform-browser';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import {
  ShopOptions,
  ShopProduct,
  ShopProductDetail,
  ShopProductPage,
  SiteResponse,
} from '../../api/generated/models';
import { SiteInfo } from '../../core/site/site-info';
import { appTestProviders, problem, SITE } from '../../testing/test-setup';

const API = '/api/v1/shop';
const usd = (amount: string) => ({ amount, currency: 'USD' });
const SUPPLIER = { id: 's1', name: 'Lanka Pipes', city: 'Galle', country: 'LK' };
const PRICED: ShopProduct = {
  id: 'p1',
  name: 'PVC pipe 20 mm',
  category: 'Pipes',
  unit: 'm',
  price: usd('185.5000'),
  fromPrice: usd('170.0000'),
  inStock: true,
  thumbnailUrl: null,
  supplier: SUPPLIER,
};
const SILENT: ShopProduct = {
  ...PRICED,
  id: 'p2',
  name: '<b>Copper</b> pipe',
  price: undefined,
  fromPrice: undefined,
  inStock: null,
};
const PAGE: ShopProductPage = {
  items: [PRICED, SILENT],
  page: 0,
  size: 24,
  totalItems: 2,
  totalPages: 1,
};
const OPTIONS: ShopOptions = {
  categories: [{ name: 'Pipes', products: 2, imageUrl: null }],
  cities: ['Colombo', 'Galle'],
  currencies: ['USD'],
};
const DETAIL: ShopProductDetail = {
  id: 'p1',
  sku: 'PVC-20',
  name: 'PVC pipe 20 mm',
  description: '<b>Strong</b>',
  category: 'Pipes',
  unit: 'm',
  price: usd('185.5000'),
  quantityPrices: [{ minQuantity: 50, unitPrice: usd('170.0000') }],
  inStock: true,
  fields: [{ label: 'Drinking water', type: 'YES_NO', unit: null, values: ['true'] }],
  photos: [
    { url: 'https://photos.test/1.jpg', thumbnailUrl: 'https://photos.test/1t.jpg', altText: null },
    {
      url: 'https://photos.test/2.jpg',
      thumbnailUrl: 'https://photos.test/2t.jpg',
      altText: 'End',
    },
  ],
  videos: [],
  location: null,
  supplier: { ...SUPPLIER, logoUrl: null, summary: null, website: 'https://lanka.example' },
  deliveryAreas: [],
};

describe('Shop', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });

  const main = () => harness.fixture.nativeElement.querySelector('main') as HTMLElement;
  const text = () => main().textContent.replace(/\s+/g, ' ');
  const settled = async () => {
    // Not whenStable(): another request may still be open.
    await new Promise((done) => setTimeout(done));
    harness.detectChanges();
  };
  const next = (path: string): Promise<TestRequest> =>
    vi.waitFor(() => {
      harness.detectChanges();
      return http.expectOne((r) => r.url === API + path);
    });
  const answer = async (path: string, body: object) => {
    const request = await next(path);
    request.flush(body);
    await settled();
    return request;
  };
  const refuse = async (path: string, status: number, detail: string) => {
    const { body, options } = problem(status, detail);
    (await next(path)).flush(body, options);
    await settled();
  };
  const press = (label: string) =>
    [...main().querySelectorAll('button')].find((b) => b.textContent.includes(label))!.click();

  async function open(url: string, site: Partial<SiteResponse> = {}): Promise<void> {
    harness = await RouterTestingHarness.create(url);
    const loaded = TestBed.inject(SiteInfo).load();
    http.expectOne('/api/v1/site').flush({ ...SITE, ...site });
    await loaded;
    harness.detectChanges();
  }

  it('shows categories, products and suppliers on the first page', async () => {
    await open('/');
    await answer('/home', {
      categories: OPTIONS.categories,
      products: [PRICED],
      suppliers: [{ ...SUPPLIER, logoUrl: null, summary: null, website: null }],
    });

    expect(main().querySelector('a[href="/shop?category=Pipes"]')).not.toBeNull();
    expect(main().querySelector('a[href="/shop/products/p1"]')).not.toBeNull();
    expect(main().querySelector('a[href="/shop/suppliers/s1"]')?.textContent).toContain('Galle');
  });

  it('says so on the first page when there is nothing yet, or it did not load', async () => {
    await open('/');
    await refuse('/home', 503, 'Not now.');
    expect(main().querySelector('[role=alert]')?.textContent).toContain('didn’t load');
    press('Try again');
    await answer('/home', { categories: [], products: [], suppliers: [] });

    expect(text()).toContain('The first products are on their way');
  });

  it('shows prices only where the supplier does, and names as text', async () => {
    await open('/shop?q=pipe');
    await answer('/options', OPTIONS);
    const request = await answer('/products', PAGE);

    expect(request.request.params.get('q')).toBe('pipe');
    const [priced, silent] = main().querySelectorAll('app-product-grid li');
    expect(priced.textContent).toContain('$185.50');
    expect(priced.textContent).toContain('From $170.00 for larger quantities');
    expect(priced.textContent).toContain('In stock');
    expect(silent.textContent).toContain('Price by quote');
    expect(silent.textContent).toContain('<b>Copper</b> pipe');
    expect(silent.textContent).not.toContain('stock');
  });

  it('keeps every filter in the address and starts at the first page again', async () => {
    await open('/shop?q=pipe&city=Galle&stock=1&page=3');
    await answer('/options', OPTIONS);
    const first = await answer('/products', { ...PAGE, page: 3, totalItems: 90, totalPages: 4 });
    expect(first.request.params.get('city')).toBe('Galle');
    expect(first.request.params.get('inStock')).toBe('true');
    expect(first.request.params.get('page')).toBe('3');

    const [min, max] = main().querySelectorAll<HTMLInputElement>('.prices input');
    min.value = '20';
    max.value = '10';
    press('Set price');
    harness.detectChanges();
    expect(text()).toContain('The lowest price is above the highest.');
    min.value = '5';
    press('Set price');
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toContain('min=5'));
    const second = await answer('/products', PAGE);
    expect(second.request.params.get('minPrice')).toBe('5');
    expect(second.request.params.get('currency')).toBe('USD');
    expect(second.request.params.has('page')).toBe(false);

    main().querySelector<HTMLButtonElement>('[aria-label="Remove filter Galle"]')!.click();
    const third = await answer('/products', PAGE);
    expect(third.request.params.has('city')).toBe(false);
    expect(third.request.params.get('minPrice')).toBe('5');
  });

  it('filters by details of the chosen category, and forgets them with it', async () => {
    await open('/shop?category=pipes&f=size:20&f=size:25&f=green:true');
    await answer('/options', {
      ...OPTIONS,
      categories: [
        { name: 'Paint', products: 9 },
        { name: 'Pipes', parent: 'Plumbing', products: 2 },
        { name: 'Plumbing', products: 3 },
      ],
    });
    const filters = await answer('/filters', {
      items: [
        {
          key: 'size',
          label: 'Size',
          type: 'NUMBER',
          unit: 'mm',
          options: [
            { value: '20', products: 1 },
            { value: '25', products: 1 },
          ],
        },
      ],
    });
    expect(filters.request.params.get('category')).toBe('pipes');
    const first = await answer('/products', PAGE);
    expect(first.request.params.getAll('f')).toEqual(['size:20', 'size:25', 'green:true']);

    // Only the branch of the chosen category, with the way up.
    const menu = [...main().querySelectorAll('.filters li a')].map((a) => a.textContent.trim());
    expect(menu).toEqual(['Plumbing 3', 'Pipes 2', 'All categories']);
    expect(main().querySelector('.shop-crumbs')?.textContent).toContain('Plumbing');

    main().querySelector<HTMLButtonElement>('[aria-label="Remove filter Size: 20 mm"]')!.click();
    const second = await answer('/products', PAGE);
    expect(second.request.params.getAll('f')).toEqual(['size:25', 'green:true']);

    main().querySelector<HTMLAnchorElement>('.filters li a')!.click();
    await answer('/filters', { items: [] });
    const third = await answer('/products', PAGE);
    expect(third.request.params.get('category')).toBe('Plumbing');
    expect(third.request.params.has('f')).toBe(false);
  });

  it('works without filters when they don’t load', async () => {
    await open('/shop?category=Pipes');
    await answer('/options', OPTIONS);
    await refuse('/filters', 422, 'That search takes too long.');
    await answer('/products', PAGE);
    expect(main().querySelector('app-detail-filters')).toBeNull();
    expect(main().querySelectorAll('app-product-grid li')).toHaveLength(2);
  });

  it('says how many variants a card stands for, and collects products to compare', async () => {
    sessionStorage.clear();
    await open('/shop');
    await answer('/options', OPTIONS);
    await answer('/products', { ...PAGE, items: [{ ...PRICED, variants: 3 }, SILENT] });
    expect(text()).toContain('3 variants');
    expect(main().querySelector('app-compare-bar section')).toBeNull();

    const boxes = main().querySelectorAll<HTMLInputElement>('app-product-grid input');
    boxes[0].click();
    harness.detectChanges();
    expect(text()).toContain('1 of 4 chosen to compare. Choose one more.');
    boxes[1].click();
    harness.detectChanges();
    const link = main().querySelector('app-compare-bar a');
    expect(link?.getAttribute('href')).toBe('/shop/compare?ids=p1,p2');
  });

  it('sorts by price in the first currency, and not at all when nobody shows prices', async () => {
    await open('/shop?sort=low');
    await answer('/options', OPTIONS);
    const request = await answer('/products', PAGE);
    expect(request.request.params.get('sort')).toBe('PRICE_LOW');
    expect(request.request.params.get('currency')).toBe('USD');
  });

  it('asks for no price order without prices', async () => {
    await open('/shop?sort=low&max=10');
    await answer('/options', { ...OPTIONS, currencies: [] });
    const request = await answer('/products', PAGE);
    expect(request.request.params.keys()).toEqual([]);
    expect(main().querySelector('.prices')).toBeNull();
  });

  it('offers the chat with the same words when nothing matches', async () => {
    await open('/shop?q=sea%20view');
    await answer('/options', OPTIONS);
    await answer('/products', { ...PAGE, items: [], totalItems: 0, totalPages: 0 });

    expect(text()).toContain('No products match');
    expect(main().querySelector('a[href="/chat?ask=sea%20view"]')).not.toBeNull();
    expect(TestBed.inject(Meta).getTag('name=robots')?.content).toBe('noindex');
  });

  it('says why a search is refused', async () => {
    await open('/shop?q=pipe');
    await answer('/options', OPTIONS);
    await refuse('/products', 429, 'Too many calls. Try again in 20 seconds.');

    expect(main().querySelector('[role=alert]')?.textContent).toContain('Too many calls');
    press('Try again');
    await answer('/products', PAGE);
    expect(main().querySelectorAll('app-product-grid li')).toHaveLength(2);
  });

  it('shows a product with its photos, prices and supplier', async () => {
    await open('/shop/products/p1');
    await answer('/products/p1', DETAIL);
    await answer('/products/p1/similar', { items: [SILENT] });

    expect(TestBed.inject(Title).getTitle()).toBe('PVC pipe 20 mm · AgentShelf');
    expect(text()).toContain('$185.50 per m');
    expect(text()).toContain('50 or more$170.00');
    expect(text()).toContain('<b>Strong</b>');
    expect(text()).toContain('Drinking waterYes');
    expect(text()).toContain('Similar products');
    expect(main().querySelector('a[href="/buyer/products/p1"]')?.textContent).toContain('Ask for');
    main().querySelector<HTMLButtonElement>('[aria-label="Show photo 2"]')!.click();
    await settled();
    expect(main().querySelector<HTMLImageElement>('img.large')?.alt).toBe('End');
  });

  it('shows no price or stock that is hidden', async () => {
    await open('/shop/products/p1');
    await answer('/products/p1', {
      ...DETAIL,
      price: undefined,
      quantityPrices: [],
      inStock: null,
      photos: [],
    });

    expect(text()).toContain('Price by quote');
    expect(text()).not.toMatch(/In stock|Out of stock|\$/);
  });

  it('asks search engines to forget a product that is gone', async () => {
    await open('/shop/products/p9');
    await refuse('/products/p9', 404, 'No such product.');

    expect(text()).toContain('No such product.');
    expect(TestBed.inject(Meta).getTag('name=robots')?.content).toBe('noindex');
    await harness.navigateByUrl('/shop/categories');
    await answer('/options', OPTIONS);
    expect(TestBed.inject(Meta).getTag('name=robots')).toBeNull();
    expect(text()).toContain('2 products');
  });

  it('lists suppliers and shows one with its products', async () => {
    const supplier = { ...DETAIL.supplier, summary: 'Pipes since 1990.' };
    await open('/shop/suppliers');
    await answer('/suppliers', {
      items: [supplier],
      page: 0,
      size: 24,
      totalItems: 1,
      totalPages: 1,
    });
    expect(main().querySelector('a[href="/shop/suppliers/s1"]')).not.toBeNull();

    await harness.navigateByUrl('/shop/suppliers/s1');
    await answer('/suppliers/s1', supplier);
    const request = await answer('/products', PAGE);
    expect(request.request.params.get('supplierId')).toBe('s1');
    expect(text()).toContain('Pipes since 1990.');
    expect(main().querySelector('a[href="https://lanka.example"]')?.getAttribute('rel')).toContain(
      'nofollow',
    );
  });

  it('shows the minimum order on cards and on the product page', async () => {
    await open('/shop/products/p1');
    await answer('/products/p1', { ...DETAIL, minOrderQty: 100 });
    await answer('/products/p1/similar', { items: [{ ...SILENT, minOrderQty: 25 }] });
    expect(text()).toContain('Minimum order: 100 m');
    expect(text()).toContain('Minimum order: 25 m');
  });

  describe('suggestions in the header', () => {
    const box = () =>
      (harness.fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>(
        'header input',
      )!;
    const type = (typed: string) => {
      box().focus();
      box().value = typed;
      box().dispatchEvent(new Event('input', { bubbles: true }));
    };
    const offered = () =>
      [...document.querySelectorAll<HTMLElement>('mat-option')].map((o) => o.textContent.trim());

    it('asks once for a quick typist, never for one letter, and shows names as text', async () => {
      await open('/for-buyers');
      type('c');
      type('co');
      type('cop');
      const request = await next('/suggestions');
      expect(request.request.params.get('q')).toBe('cop');
      request.flush({ categories: ['Pipes'], products: ['<b>Copper</b> pipe'] });
      await settled();
      expect(offered()).toEqual(['Pipes', '<b>Copper</b> pipe']);
      expect(box().getAttribute('role')).toBe('combobox');
      await vi.waitFor(() => {
        harness.detectChanges();
        expect(box().getAttribute('aria-expanded')).toBe('true');
      });

      document.querySelectorAll<HTMLElement>('mat-option')[1].click();
      await vi.waitFor(() =>
        expect(TestBed.inject(Router).url).toBe('/shop?q=%3Cb%3ECopper%3C%2Fb%3E%20pipe'),
      );
    });

    it('opens a chosen category without the letters that led there', async () => {
      await open('/for-buyers');
      type('pip');
      await answer('/suggestions', { categories: ['Pipes'], products: [] });
      document.querySelector<HTMLElement>('mat-option')!.click();
      await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/shop?category=Pipes'));
      expect(box().value).toBe('');
    });

    it('offers nothing when it can’t, and the search still works', async () => {
      await open('/for-buyers');
      type('cop');
      await refuse('/suggestions', 429, 'That was a lot at once.');
      expect(offered()).toEqual([]);
      type('copp');
      await answer('/suggestions', { categories: [], products: ['Copper pipe'] });
      expect(offered()).toEqual(['Copper pipe']);
      box().form!.dispatchEvent(new Event('submit'));
      await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/shop?q=copp'));
      await settled();
      expect(offered()).toEqual([]);
    });
  });

  it('searches from the header', async () => {
    await open('/for-buyers');
    const header = harness.fixture.nativeElement.querySelector('header') as HTMLElement;
    header.querySelector('input')!.value = ' copper pipe ';
    header.querySelector<HTMLButtonElement>('form button')!.click();
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/shop?q=copper%20pipe'));
  });
});
