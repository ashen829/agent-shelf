import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Meta } from '@angular/platform-browser';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ShopProductDetail } from '../../api/generated/models';
import { Comparison } from '../../core/compare/comparison';
import { appTestProviders, problem, SITE } from '../../testing/test-setup';

const id = (n: number) => `0000000${n}-0000-4000-8000-000000000000`;
const product = (n: number, more: Partial<ShopProductDetail> = {}): ShopProductDetail => ({
  id: id(n),
  sku: `S-${n}`,
  name: `<b>Pipe ${n}</b>`,
  unit: 'm',
  price: { amount: '10.0000', currency: 'USD' },
  quantityPrices: [],
  inStock: true,
  fields: [],
  photos: [],
  videos: [],
  supplier: { id: 's1', name: 'Lanka Pipes', city: 'Galle', country: 'LK' },
  deliveryAreas: [],
  ...more,
});

describe('ComparePage', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  const main = () => harness.fixture.nativeElement.querySelector('main') as HTMLElement;
  const settled = () =>
    vi.waitFor(() => {
      harness.detectChanges();
      expect(main().querySelector('mat-progress-bar')).toBeNull();
    });
  const cells = () =>
    [...main().querySelectorAll('tbody tr')].map((row) =>
      [...row.children].map((c) => c.textContent.trim()).join(' | '),
    );

  async function open(ids: string): Promise<void> {
    harness = await RouterTestingHarness.create(`/shop/compare?ids=${ids}`);
    http.match('/api/v1/site').forEach((r) => r.flush(SITE));
    harness.detectChanges();
  }
  const answer = (p: ShopProductDetail) => http.expectOne(`/api/v1/shop/products/${p.id}`).flush(p);

  it('puts products next to each other, with fields of the same name in one row', async () => {
    await open([id(1), 'nonsense', id(2), id(1)].join(','));
    answer(product(1, { fields: [{ label: 'Size', type: 'NUMBER', unit: 'mm', values: ['20'] }] }));
    answer(
      product(2, {
        price: undefined,
        inStock: null,
        minOrderQty: 5,
        fields: [
          { label: 'SIZE', type: 'NUMBER', unit: 'mm', values: ['25'] },
          { label: 'Green', type: 'YES_NO', values: ['false'] },
        ],
      }),
    );
    await settled();

    expect(cells()).toEqual([
      'Price | $10.00 / m | By quote',
      'Minimum order | None | 5 m',
      'Stock | In stock | –Not given',
      'Supplier | Lanka Pipes | Lanka Pipes',
      'From | Galle, Sri Lanka | Galle, Sri Lanka',
      'Delivers to | Not limited | Not limited',
      'Size | 20 mm | 25 mm',
      'Green | –Not given | No',
    ]);
    expect(main().textContent).toContain('<b>Pipe 1</b>');
    expect(TestBed.inject(Meta).getTag('name=robots')?.content).toBe('noindex');
  });

  it('takes a product off without loading the others again', async () => {
    const comparison = TestBed.inject(Comparison);
    [1, 2].forEach((n) => comparison.toggle(product(n)));
    await open(comparison.ids());
    [1, 2].forEach((n) => answer(product(n)));
    await settled();

    main().querySelector<HTMLButtonElement>('[aria-label="Remove <b>Pipe 1</b>"]')!.click();
    await vi.waitFor(() => {
      harness.detectChanges();
      expect(main().querySelectorAll('thead th')).toHaveLength(1);
    });
    expect(comparison.ids()).toBe(id(2));
    expect(TestBed.inject(Router).url).toBe(`/shop/compare?ids=${id(2)}`);
  });

  it('says what is no longer offered, and can try again after a failure', async () => {
    await open([id(1), id(2)].join(','));
    const gone = problem(404, 'No such product.');
    http.expectOne(`/api/v1/shop/products/${id(1)}`).flush(gone.body, gone.options);
    const busy = problem(429, 'Too many requests. Wait a minute.');
    http.expectOne(`/api/v1/shop/products/${id(2)}`).flush(busy.body, busy.options);
    await settled();
    expect(main().querySelector('[role=alert]')?.textContent).toContain('Wait a minute');

    main().querySelector<HTMLButtonElement>('[role=alert] button')!.click();
    await vi.waitFor(() => {
      harness.detectChanges();
      answer(product(2));
    });
    await settled();
    expect(main().textContent).toContain('One product is no longer offered here.');
    expect(main().querySelectorAll('thead th')).toHaveLength(1);
  });

  it('explains how to start when there is nothing', async () => {
    await open('');
    await settled();
    expect(main().textContent).toContain('Nothing to compare yet');
  });
});
