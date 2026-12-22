import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PreviewResponse, ProductResponse, TiersResponse } from '../../../api/generated/models';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { errorsOf, PriceTiers } from './price-tiers';

const PRODUCT: ProductResponse = {
  id: '0193a0b4-0000-7000-8000-0000000000a1',
  sku: 'PVC-20',
  name: 'PVC pipe 20 mm',
  category: 'Pipes',
  unit: 'm',
  price: { amount: '185.5000', currency: 'LKR' },
  stockQty: 120,
  status: 'ACTIVE',
  version: 0,
  updatedAt: '2026-12-03T10:00:00Z',
  attributes: {},
};
const TIERS_URL = `/api/v1/rules/products/${PRODUCT.id}/tiers`;
const BASE = { amount: '185.5000', currency: 'LKR' };

const NONE: TiersResponse = { productId: PRODUCT.id, basePrice: BASE, version: null, tiers: [] };
const TWO: TiersResponse = {
  productId: PRODUCT.id,
  basePrice: BASE,
  version: 4,
  tiers: [
    { minQuantity: 50, unitPrice: { amount: '170.0000', currency: 'LKR' } },
    { minQuantity: 200, unitPrice: { amount: '150.2500', currency: 'LKR' } },
  ],
};

function money(amount: string) {
  return { amount, currency: 'LKR' };
}

function preview(): PreviewResponse {
  return {
    basePrice: BASE,
    quotes: [
      {
        quantity: 1,
        unitPrice: BASE,
        total: BASE,
        tierMinQuantity: null,
        limitedByMaxDiscount: false,
      },
      {
        quantity: 60,
        unitPrice: money('170.0000'),
        total: money('10200.0000'),
        tierMinQuantity: 50,
        limitedByMaxDiscount: false,
      },
    ],
  };
}

describe('PriceTiers', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  /** The page being tested: change detection runs the effects that send the next request. */
  let page: ComponentFixture<PriceTiers>;

  function nextPreview(): Promise<TestRequest> {
    return vi.waitFor(() => {
      page.detectChanges();
      return http.expectOne((r) => r.url === '/api/v1/rules/price-preview');
    });
  }

  async function render(tiers: TiersResponse) {
    const fixture = TestBed.createComponent(PriceTiers);
    page = fixture;
    fixture.componentRef.setInput('id', PRODUCT.id);
    fixture.detectChanges();
    http.expectOne(`/api/v1/products/${PRODUCT.id}`).flush(PRODUCT);
    http.expectOne(TIERS_URL).flush(tiers);
    (await nextPreview()).flush(preview());
    const settle = async () => {
      await fixture.whenStable();
      fixture.detectChanges();
    };
    await settle();
    return { fixture, element: fixture.nativeElement as HTMLElement, settle };
  }

  function type(element: HTMLElement, label: string, value: string): void {
    const input = element.querySelector(`input[aria-label="${label}"]`) as HTMLInputElement;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  function click(element: HTMLElement, selector: string): void {
    (element.querySelector(selector) as HTMLButtonElement).click();
  }

  function buttonByText(element: HTMLElement, text: string): HTMLButtonElement {
    return [...element.querySelectorAll('button')].find((b) =>
      b.textContent?.includes(text),
    ) as HTMLButtonElement;
  }

  it('shows the product, its base price and the saved quantity prices', async () => {
    const { element, fixture } = await render(TWO);

    expect(element.textContent).toContain('PVC-20');
    expect(element.textContent).toContain('LKR');
    expect(element.querySelector('.intro')?.textContent).toContain('185.50');
    expect(element.querySelector('.intro')?.textContent).toContain('per m');
    const quantity = element.querySelector(
      'input[aria-label="Quantity price 2, from quantity"]',
    ) as HTMLInputElement;
    const price = element.querySelector(
      'input[aria-label="Quantity price 2, price each"]',
    ) as HTMLInputElement;
    expect(quantity.value).toBe('200');
    expect(price.value).toBe('150.25');
    expect(buttonByText(element, 'Save').disabled).toBe(true);
    fixture.destroy();
  });

  it('shows the example prices the server worked out', async () => {
    const { element } = await render(NONE);

    const rows = element.querySelectorAll('.examples tbody tr');
    expect(rows).toHaveLength(2);
    expect(rows[0].textContent).toContain('Base price');
    expect(rows[1].textContent).toContain('60');
    expect(rows[1].textContent).toContain('From 50');
    expect(rows[1].textContent).toContain('8% off');
    expect(rows[1].classList).toContain('discounted');
    expect(element.textContent).toContain('No quantity prices yet');
  });

  it('asks the server again after a pause in typing, with the complete rows only', async () => {
    const { element, settle } = await render(NONE);

    click(element, '.actions button');
    click(element, '.actions button');
    await settle();
    type(element, 'Quantity price 1, from quantity', '50');
    type(element, 'Quantity price 1, price each', '170');
    type(element, 'Quantity price 2, from quantity', '200');

    const request = await nextPreview();

    expect(request.request.body).toEqual({
      productId: PRODUCT.id,
      tiers: [{ minQuantity: 50, unitPrice: '170' }],
      quantities: [1, 10, 50, 100, 500],
    });
    request.flush(preview());
    await settle();
  });

  it("adds each quantity price's own quantity to the examples", async () => {
    const { element, settle } = await render(NONE);

    click(element, '.actions button');
    await settle();
    type(element, 'Quantity price 1, from quantity', '75');
    type(element, 'Quantity price 1, price each', '160');

    const request = await nextPreview();

    expect((request.request.body as { quantities: number[] }).quantities).toEqual([
      1, 10, 50, 75, 100, 500,
    ]);
    request.flush(preview());
    await settle();
  });

  it("shows the server's reason when the tried quantity prices can't be used", async () => {
    const { element, settle } = await render(NONE);

    click(element, '.actions button');
    await settle();
    type(element, 'Quantity price 1, from quantity', '50');
    type(element, 'Quantity price 1, price each', '999');
    const refused = problem(
      422,
      'The price for 50 or more (LKR 999) must be lower than the base price (LKR 185.5).',
    );
    (await nextPreview()).flush(refused.body, refused.options);
    await settle();

    expect(element.querySelector('.examples [role=alert]')?.textContent).toContain(
      'must be lower than the base price',
    );
  });

  it('saves the whole list with the loaded version', async () => {
    const { element, settle } = await render(TWO);

    click(element, 'button[aria-label="Remove quantity price 2"]');
    await settle();
    type(element, 'Quantity price 1, price each', '165.5');
    (await nextPreview()).flush(preview());
    await settle();
    buttonByText(element, 'Save').click();

    const request = http.expectOne(TIERS_URL);
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({
      tiers: [{ minQuantity: 50, unitPrice: '165.5' }],
      version: 4,
    });
    request.flush({
      ...TWO,
      version: 5,
      tiers: [{ minQuantity: 50, unitPrice: { amount: '165.5000', currency: 'LKR' } }],
    });
    (await nextPreview()).flush(preview());
    await settle();
    expect(document.body.textContent).toContain('Saved the quantity prices.');
    expect(buttonByText(element, 'Save').disabled).toBe(true);
  });

  it('sends no version for a product whose prices were never saved', async () => {
    const { element, settle } = await render(NONE);
    click(element, '.actions button');
    await settle();
    type(element, 'Quantity price 1, from quantity', '10');
    type(element, 'Quantity price 1, price each', '180');
    (await nextPreview()).flush(preview());
    await settle();

    buttonByText(element, 'Save').click();

    const request = http.expectOne(TIERS_URL);
    expect(request.request.body).toEqual({
      tiers: [{ minQuantity: 10, unitPrice: '180' }],
      version: null,
    });
    request.flush({
      ...NONE,
      version: 0,
      tiers: [{ minQuantity: 10, unitPrice: money('180.0000') }],
    });
    (await nextPreview()).flush(preview());
    await settle();
  });

  it('refuses to save rows that are not filled in properly and says what to fix', async () => {
    const { element, settle } = await render(NONE);
    click(element, '.actions button');
    await settle();
    type(element, 'Quantity price 1, from quantity', '1');
    type(element, 'Quantity price 1, price each', '12.34567');
    await settle();

    buttonByText(element, 'Save').click();
    await settle();

    http.expectNone(TIERS_URL);
    expect(element.textContent).toContain('Use a whole number, 2 or more.');
    expect(element.textContent).toContain('at most 4 decimal places');
  });

  it('explains a lost update and offers to load the latest version', async () => {
    const { element, settle } = await render(TWO);
    type(element, 'Quantity price 1, price each', '169');
    (await nextPreview()).flush(preview());
    await settle();

    buttonByText(element, 'Save').click();
    const conflict = problem(409, 'Someone else changed these quantity prices.');
    http.expectOne(TIERS_URL).flush(conflict.body, conflict.options);
    await settle();

    const alert = element.querySelector('[role=alert]') as HTMLElement;
    expect(alert.textContent).toContain('Someone else changed these quantity prices');
    buttonByText(element, 'Load the latest version').click();
    const reload = await vi.waitFor(() => {
      page.detectChanges();
      return http.expectOne(TIERS_URL);
    });
    reload.flush({ ...TWO, version: 6 });
    (await nextPreview()).flush(preview());
    await settle();
    expect(element.querySelector('[role=alert]')).toBeNull();
  });

  it("shows the server's message when saving breaks a rule", async () => {
    const { element, settle } = await render(TWO);
    type(element, 'Quantity price 1, price each', '169');
    (await nextPreview()).flush(preview());
    await settle();

    buttonByText(element, 'Save').click();
    const refused = problem(422, 'The price for 200 or more must be lower.');
    http.expectOne(TIERS_URL).flush(refused.body, refused.options);
    await settle();

    expect(element.textContent).toContain('The price for 200 or more must be lower.');
    expect(element.textContent).not.toContain('Someone else changed');
  });

  it('shows the maximum discount and marks prices held back by it', async () => {
    const limited: TiersResponse = {
      ...TWO,
      maxDiscountPercent: '20',
      lowestAllowedPrice: money('148.4000'),
    };
    const fixture = TestBed.createComponent(PriceTiers);
    page = fixture;
    fixture.componentRef.setInput('id', PRODUCT.id);
    fixture.detectChanges();
    http.expectOne(`/api/v1/products/${PRODUCT.id}`).flush(PRODUCT);
    http.expectOne(TIERS_URL).flush(limited);
    (await nextPreview()).flush({
      basePrice: BASE,
      quotes: [
        {
          quantity: 200,
          unitPrice: money('148.4000'),
          total: money('29680.0000'),
          tierMinQuantity: 200,
          limitedByMaxDiscount: true,
        },
      ],
    });
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelector('.limit')?.textContent).toContain('maximum discount is 20%');
    expect(element.querySelector('.limit')?.textContent).toContain('148.40');
    expect(element.querySelector('.limit a')?.getAttribute('href')).toBe('/rules');
    expect(element.querySelector('.examples tbody tr')?.textContent).toContain(
      'held at your maximum discount',
    );
    expect(element.querySelector('.examples tbody tr')?.textContent).toMatch(
      /Save needs LKR\s148\.40 or more\./,
    );
  });

  it('allows at most ten quantity prices', async () => {
    const { element, settle } = await render(NONE);

    for (let i = 0; i < 12; i++) {
      click(element, '.actions button');
      await settle();
    }

    expect(element.querySelectorAll('.row')).toHaveLength(10);
    expect((element.querySelector('.actions button') as HTMLButtonElement).disabled).toBe(true);
  });
});

describe('errorsOf', () => {
  const floor = { amount: '350.1810', percent: '10', text: '$350.181' };
  const row = (unitPrice: string) => ({ key: 1, minQuantity: '50', unitPrice });

  it('refuses a price deeper than the maximum discount, like the server does on save', () => {
    expect(errorsOf(row('342.40'), floor).price).toBe(
      'Deeper than your 10% maximum discount. Use $350.181 or more.',
    );
  });

  it('accepts the lowest allowed price and anything above it', () => {
    expect(errorsOf(row('350.181'), floor).price).toBeNull();
    expect(errorsOf(row('350.19'), floor).price).toBeNull();
  });

  it('has no floor without a maximum discount', () => {
    expect(errorsOf(row('1.00'), null).price).toBeNull();
  });
});
