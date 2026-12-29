import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
  TestRequest,
} from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatInputHarness } from '@angular/material/input/testing';
import { MatSelectHarness } from '@angular/material/select/testing';
import { of } from 'rxjs';
import { provideApiConfiguration } from '../../../api/generated/api-configuration';
import { CategoryFieldDto, ProductPage, ProductResponse } from '../../../api/generated/models';
import { PhotosApi, RulesApi } from '../../../api/generated/services';
import { ProductList, SEARCH_DELAY_MS } from './product-list';

const PIPE: ProductResponse = {
  id: '0193a0b4-0000-7000-8000-0000000000a1',
  sku: 'PVC-20',
  name: 'PVC pipe 20 mm',
  category: 'Pipes',
  unit: 'm',
  price: { amount: '0.0125', currency: 'USD' },
  stockQty: 120,
  status: 'ACTIVE',
  version: 0,
  updatedAt: '2026-11-09T10:00:00Z',
  attributes: {},
};

function page(items: ProductResponse[], totalItems = items.length): ProductPage {
  return { items, page: 0, size: 20, totalItems, totalPages: Math.ceil(totalItems / 20) };
}

describe('ProductList', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'catalog', component: ProductList }]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideApiConfiguration(''),
        // Which products have quantity prices is the rules feature's business: stubbed here.
        {
          provide: RulesApi,
          useValue: { listProductsWithTiers: async () => ({ productIds: tiered }) },
        },
        // Photos are their own feature (tested on their own): stubbed here, off unless a test says.
        {
          provide: PhotosApi,
          useValue: {
            getPhotoSettings: async () => ({
              enabled: photosOn,
              maxFileBytes: 10 * 1024 * 1024,
              maxPhotosPerProduct: 20,
              quotaBytes: 0,
              usedBytes: 0,
            }),
            listCovers: async ({ productIds }: { productIds: string[] }) => {
              coverRequests.push(productIds);
              return { items: covers };
            },
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    http.verify();
    tiered = [];
    photosOn = false;
    covers = [];
    coverRequests = [];
  });

  let photosOn = false;
  let covers: { productId: string; thumbnailUrl: string; altText: string | null }[] = [];
  let coverRequests: string[][] = [];

  function expectList(): TestRequest {
    return http.expectOne((r) => r.url === '/api/v1/products' && r.method === 'GET');
  }

  /** Product IDs the fake rules API says have quantity prices. */
  let tiered: string[] = [];

  async function render(url = '/catalog') {
    const harness = await RouterTestingHarness.create(url);
    // The AI suggestions card (tested on its own) stays hidden here.
    http.expectOne('/api/v1/enrichment').flush({ enabled: false, latestJob: null });
    http
      .expectOne((r) => r.url === '/api/v1/products/categories')
      .flush({
        items: [{ name: 'Pipes', count: 1 }],
        page: 0,
        size: 500,
        totalItems: 1,
        totalPages: 1,
      });
    const element = harness.fixture.nativeElement as HTMLElement;
    const settle = async () => {
      await harness.fixture.whenStable();
      harness.detectChanges();
    };
    return { harness, element, settle };
  }

  it('asks for the first page of active products and shows them', async () => {
    const { element, settle } = await render();

    const request = expectList();
    expect(request.request.params.get('status')).toBe('ACTIVE');
    expect(request.request.params.get('page')).toBe('0');
    expect(request.request.params.get('sort')).toBe('NAME');
    expect(request.request.params.has('q')).toBe(false);
    request.flush(page([PIPE]));
    await settle();

    const row = element.querySelector('tr.mat-mdc-row');
    expect(row?.textContent).toContain('PVC-20');
    expect(row?.textContent).toContain('$0.0125');
    expect(row?.textContent).toContain('/ m');
  });

  it('shows no photo column or bulk upload while photos are off', async () => {
    const { element, settle } = await render();
    expectList().flush(page([PIPE]));
    await settle();

    expect(element.querySelector('td.c-photo')).toBeNull();
    expect(element.textContent).not.toContain('Add photos by SKU');
    expect(coverRequests).toEqual([]);
  });

  it('shows each product’s first photo, asking once for the whole page', async () => {
    photosOn = true;
    const other = { ...PIPE, id: 'other', sku: 'PVC-25' };
    covers = [{ productId: PIPE.id, thumbnailUrl: 'https://media.test/t.jpg', altText: null }];
    const { element, settle } = await render();
    expectList().flush(page([PIPE, other]));

    await vi.waitFor(async () => {
      await settle();
      expect(element.querySelectorAll('td.c-photo')).toHaveLength(2);
      expect(element.querySelector('img.cover')?.getAttribute('src')).toBe(
        'https://media.test/t.jpg',
      );
    });
    expect(element.querySelector('img.cover')?.getAttribute('alt')).toBe('');
    expect(element.querySelectorAll('span.cover.none')).toHaveLength(1);
    expect(coverRequests).toEqual([[PIPE.id, 'other']]);
  });

  it('opens bulk upload by SKU and reloads the photos after something was added', async () => {
    photosOn = true;
    const { element, settle } = await render();
    expectList().flush(page([PIPE]));
    await vi.waitFor(async () => {
      await settle();
      expect(element.textContent).toContain('Add photos by SKU');
    });
    const open = vi
      .spyOn(TestBed.inject(MatDialog), 'open')
      .mockReturnValue({ afterClosed: () => of(true) } as never);

    [...element.querySelectorAll('button')]
      .find((b) => b.textContent?.trim() === 'Add photos by SKU')!
      .click();

    expect(open).toHaveBeenCalledWith(
      expect.anything(),
      expect.objectContaining({ data: { maxFileBytes: 10 * 1024 * 1024 } }),
    );
    await vi.waitFor(() => expect(coverRequests).toHaveLength(2));
  });

  /** Answers the requests for a category's template: the list of categories, then the category. */
  async function answerCategory(name: string, fields: CategoryFieldDto[]) {
    (await vi.waitFor(() => http.expectOne((r) => r.url === '/api/v1/categories'))).flush({
      items: [
        {
          id: 'c1',
          name,
          fieldCount: fields.length,
          productCount: 1,
          subcategoryProductCount: 0,
          version: 0,
        },
      ],
      page: 0,
      size: 100,
      totalItems: 1,
      totalPages: 1,
    });
    (await vi.waitFor(() => http.expectOne('/api/v1/categories/c1'))).flush({
      id: 'c1',
      name,
      fields,
      version: 0,
      updatedAt: '2026-12-01T10:00:00Z',
    });
  }

  const VEHICLE_FIELDS: CategoryFieldDto[] = [
    { key: 'fuel', label: 'Fuel', type: 'CHOICE', choices: ['Petrol', 'Diesel'] },
    { key: 'year', label: 'Year', type: 'NUMBER' },
    { key: 'automatic', label: 'Automatic', type: 'YES_NO' },
    { key: 'notes', label: 'Notes', type: 'LONG_TEXT' },
  ];

  it('offers the category’s fields as filters and searches with them', async () => {
    const { harness, element, settle } = await render('/catalog?category=Vehicles');
    expectList().flush(page([PIPE]));
    await answerCategory('Vehicles', VEHICLE_FIELDS);
    await settle();

    const toggle = [...element.querySelectorAll('button')].find((b) =>
      b.textContent?.includes('More filters for Vehicles'),
    );
    expect(toggle?.getAttribute('aria-expanded')).toBe('false');
    toggle?.click();
    await settle();

    const loader = TestbedHarnessEnvironment.loader(harness.fixture);
    const fuel = await loader.getHarness(
      MatSelectHarness.with({ ancestor: 'app-field-filters-panel' }),
    );
    await fuel.open();
    await fuel.clickOptions({ text: 'Diesel' });
    await fuel.close();
    const inputs = await loader.getAllHarnesses(
      MatInputHarness.with({ ancestor: 'app-field-filters-panel' }),
    );
    await inputs[0].setValue('2015');
    // Long text can't be filtered: only fuel, year (from, to) and automatic are shown.
    expect(inputs).toHaveLength(2);
    // A plain click: a harness click would wait for the search request answered below.
    [...element.querySelectorAll('button')]
      .find((b) => b.textContent?.includes('Apply filters'))
      ?.click();
    harness.detectChanges();

    const search = await vi.waitFor(() =>
      http.expectOne((r) => r.url === '/api/v1/products/search' && r.method === 'POST'),
    );
    expect(search.request.body).toMatchObject({
      category: 'Vehicles',
      filters: { fuel: ['Diesel'], year: { min: '2015' } },
    });
    search.flush(page([PIPE]));
    await settle();
    expect(TestBed.inject(Router).url).toContain('filters=');
    expect(element.textContent).toContain('(2 on)');
  });

  it('reads field filters from the URL, and ignores them without a category', async () => {
    const filters = encodeURIComponent(JSON.stringify({ automatic: true }));
    await render(`/catalog?category=Vehicles&filters=${filters}`);
    const search = await vi.waitFor(() => http.expectOne('/api/v1/products/search'));
    expect(search.request.body.filters).toEqual({ automatic: true });
    search.flush(page([]));
    await answerCategory('Vehicles', VEHICLE_FIELDS);
  });

  it('does not search by field filters without a category', async () => {
    const filters = encodeURIComponent(JSON.stringify({ automatic: true }));
    await render(`/catalog?filters=${filters}`);

    expectList().flush(page([]));
    http.expectNone('/api/v1/products/search');
  });

  it('takes search, filters and sort from the URL', async () => {
    const { element, settle } = await render(
      '/catalog?q=pvc%2020&category=Pipes&stock=IN_STOCK&sort=PRICE_DESC&page=2&size=50',
    );

    const request = expectList();
    const params = request.request.params;
    expect(params.get('q')).toBe('pvc 20');
    expect(params.get('category')).toBe('Pipes');
    expect(params.get('stock')).toBe('IN_STOCK');
    expect(params.get('sort')).toBe('PRICE_DESC');
    expect(params.get('page')).toBe('2');
    expect(params.get('size')).toBe('50');
    request.flush(page([PIPE]));
    await answerCategory('Pipes', []);
    await settle();
    expect((element.querySelector('input[type=search]') as HTMLInputElement).value).toBe('pvc 20');
    // Pipes has no fields, so there is nothing more to filter by.
    expect(element.textContent).not.toContain('More filters');
  });

  it('searches after a short pause in typing and keeps it in the URL', async () => {
    const { element, settle } = await render();
    expectList().flush(page([PIPE]));
    await settle();
    // Fake the clock only for the search delay, once the page is stable: whenStable() waits on
    // a real timer (jsdom 31.2+), which a fake clock would never fire.
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });

    const input = element.querySelector('input[type=search]') as HTMLInputElement;
    for (const text of ['p', 'pv', 'pvc']) {
      input.value = text;
      input.dispatchEvent(new Event('input'));
    }
    await vi.advanceTimersByTimeAsync(SEARCH_DELAY_MS - 1);
    http.expectNone((r) => r.params.get('q') !== null);

    await vi.advanceTimersByTimeAsync(1);
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/catalog?q=pvc'));
    expect(expectList().request.params.get('q')).toBe('pvc');
  });

  it('explains when nothing matches and clears the search', async () => {
    const { element, settle } = await render('/catalog?q=zzz&stock=OUT_OF_STOCK');
    expectList().flush(page([]));
    await settle();

    expect(element.querySelector('.empty h2')?.textContent).toContain('No products match');
    expect(element.querySelector('.empty')?.textContent).toContain('"zzz"');

    (element.querySelector('.empty button') as HTMLButtonElement).click();
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/catalog'));
    expectList().flush(page([PIPE]));
  });

  it('invites the supplier to add a first product when the catalog is empty', async () => {
    const { element, settle } = await render();

    expectList().flush(page([]));
    await settle();

    expect(element.querySelector('.empty h2')?.textContent).toContain('No products yet');
  });

  it('switches to archived products', async () => {
    const { element, settle } = await render();
    expectList().flush(page([PIPE]));
    await settle();

    // Clicked directly: harnesses wait for the app to be idle, and a pending request keeps it busy.
    const archived = [...element.querySelectorAll('mat-button-toggle button')].find((b) =>
      b.textContent?.includes('Archived'),
    ) as HTMLButtonElement;
    archived.click();

    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/catalog?status=ARCHIVED'));
    const request = expectList();
    expect(request.request.params.get('status')).toBe('ARCHIVED');
    request.flush(page([]));
  });

  it('marks the products that have quantity prices', async () => {
    tiered = [PIPE.id];
    const { element, settle } = await render();
    expectList().flush(page([PIPE]));
    await settle();

    const marker = element.querySelector('a.bulk') as HTMLAnchorElement;
    expect(marker.textContent).toContain('Bulk prices');
    expect(marker.getAttribute('href')).toBe(`/catalog/${PIPE.id}/prices`);
  });

  it('shows no marker for products without quantity prices', async () => {
    const { element, settle } = await render();
    expectList().flush(page([PIPE]));
    await settle();

    expect(element.querySelector('a.bulk')).toBeNull();
  });

  it('archives after confirmation and reloads the list', async () => {
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(true),
    } as ReturnType<MatDialog['open']>);
    const { element, settle } = await render();
    expectList().flush(page([PIPE]));
    await settle();

    (element.querySelector('button[aria-label="Archive PVC-20"]') as HTMLButtonElement).click();

    await vi.waitFor(() =>
      http
        .expectOne((r) => r.method === 'DELETE' && r.url === `/api/v1/products/${PIPE.id}`)
        .flush(null, { status: 204, statusText: 'No Content' }),
    );
    await vi.waitFor(() => expectList().flush(page([])));
  });

  it('does nothing when archiving is cancelled', async () => {
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(false),
    } as ReturnType<MatDialog['open']>);
    const { element, settle } = await render();
    expectList().flush(page([PIPE]));
    await settle();

    (element.querySelector('button[aria-label="Archive PVC-20"]') as HTMLButtonElement).click();
    await settle();

    http.expectNone((r) => r.method === 'DELETE');
  });
});
