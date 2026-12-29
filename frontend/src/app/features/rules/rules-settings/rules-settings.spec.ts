import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatChipInputEvent } from '@angular/material/chips';
import {
  OrderPreviewResponse,
  ProductResponse,
  SettingsResponse,
} from '../../../api/generated/models';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { RulesSettings } from './rules-settings';

const URL = '/api/v1/rules/settings';

const DEFAULTS: SettingsResponse = {
  maxDiscountPercent: null,
  quoteExpiryDays: 7,
  deliveryAreas: [],
  currency: 'LKR',
  version: null,
  productsLimitedByMaxDiscount: 0,
};

const SAVED: SettingsResponse = {
  minimumOrder: { amount: '5000.0000', currency: 'LKR' },
  maxDiscountPercent: '20',
  quoteExpiryDays: 14,
  deliveryAreas: ['Colombo', 'Kandy'],
  currency: 'LKR',
  version: 3,
  productsLimitedByMaxDiscount: 2,
};

const PIPE: ProductResponse = {
  id: '0193a0b4-0000-7000-8000-0000000000a1',
  sku: 'PVC-20',
  name: 'PVC pipe 20 mm',
  category: 'Pipes',
  unit: 'm',
  price: { amount: '200.0000', currency: 'LKR' },
  stockQty: 120,
  status: 'ACTIVE',
  version: 0,
  updatedAt: '2026-12-05T10:00:00Z',
  attributes: {},
};

function money(amount: string) {
  return { amount, currency: 'LKR' };
}

const REFUSED: OrderPreviewResponse = {
  lines: [
    {
      productId: PIPE.id,
      sku: 'PVC-20',
      quantity: 20,
      unitPrice: money('200.0000'),
      total: money('4000.0000'),
      tierMinQuantity: null,
      limitedByMaxDiscount: false,
      minimumQuantity: 25,
      meetsMinimumQuantity: false,
    },
  ],
  subtotal: money('4000.0000'),
  minimumOrder: money('5000.0000'),
  meetsMinimum: false,
  deliveryArea: 'Galle',
  deliversThere: false,
  acceptable: false,
  expiresAt: '2026-12-19T10:00:00Z',
};

describe('RulesSettings', () => {
  let http: HttpTestingController;
  let page: ComponentFixture<RulesSettings>;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function render(settings: SettingsResponse) {
    page = TestBed.createComponent(RulesSettings);
    page.detectChanges();
    http.expectOne(URL).flush(settings);
    await page.whenStable();
    page.detectChanges();
    return { element: page.nativeElement as HTMLElement };
  }

  const settle = async () => {
    await page.whenStable();
    page.detectChanges();
  };

  /** The input of the field whose label is exactly this, or else starts with it. */
  function input(element: HTMLElement, label: string): HTMLInputElement {
    const fields = [...element.querySelectorAll('mat-form-field')];
    const text = (f: Element) => f.querySelector('mat-label')?.textContent?.trim() ?? '';
    const field =
      fields.find((f) => text(f) === label) ?? fields.find((f) => text(f).startsWith(label));
    return field?.querySelector('input') as HTMLInputElement;
  }

  function type(element: HTMLElement, label: string, value: string): void {
    const box = input(element, label);
    box.value = value;
    box.dispatchEvent(new Event('input'));
  }

  function button(element: HTMLElement, text: string): HTMLButtonElement {
    return [...element.querySelectorAll('button')].find((b) =>
      b.textContent?.includes(text),
    ) as HTMLButtonElement;
  }

  function component() {
    return page.componentInstance as unknown as {
      addArea(event: MatChipInputEvent): void;
      choose(product: ProductResponse): void;
    };
  }

  it('shows the defaults when no rules were saved', async () => {
    const { element } = await render(DEFAULTS);

    expect(input(element, 'Minimum order value').value).toBe('');
    expect(input(element, 'Quotes stay valid').value).toBe('7');
    expect(element.textContent).toContain('No areas: you deliver anywhere.');
    expect(element.textContent).toContain('Minimum order value (LKR)');
    expect(button(element, 'Save').disabled).toBe(true);
  });

  it('shows the saved rules and how many products the discount limit holds back', async () => {
    const { element } = await render(SAVED);

    expect(input(element, 'Minimum order value').value).toBe('5000.00');
    expect(input(element, 'Maximum discount').value).toBe('20');
    expect(input(element, 'Quotes stay valid').value).toBe('14');
    expect([...element.querySelectorAll('mat-chip-row')].map((c) => c.textContent?.trim())).toEqual(
      [expect.stringContaining('Colombo'), expect.stringContaining('Kandy')],
    );
    expect(element.querySelector('.note')?.textContent).toContain('2 products have');
  });

  it('says what is wrong before anything is sent', async () => {
    const { element } = await render(DEFAULTS);

    type(element, 'Minimum order value', 'abc');
    type(element, 'Maximum discount', '95');
    type(element, 'Quotes stay valid', '0');
    await settle();

    expect(element.textContent).toContain('Use an amount above 0');
    expect(element.textContent).toContain('at most 90');
    expect(element.textContent).toContain('from 1 to 90');
    expect(button(element, 'Save').disabled).toBe(true);
  });

  it('saves every rule with the loaded version, sending empty values as none', async () => {
    const { element } = await render(SAVED);

    type(element, 'Maximum discount', '');
    type(element, 'Quotes stay valid', '30');
    component().addArea({
      value: '  Galle  Fort ',
      chipInput: { clear: () => undefined },
    } as MatChipInputEvent);
    component().addArea({
      value: 'colombo',
      chipInput: { clear: () => undefined },
    } as MatChipInputEvent);
    await settle();
    button(element, 'Save').click();

    const request = http.expectOne(URL);
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({
      minimumOrder: '5000.00',
      maxDiscountPercent: null,
      quoteExpiryDays: 30,
      deliveryAreas: ['Colombo', 'Kandy', 'Galle Fort'],
      version: 3,
    });
    expect(element.textContent).toContain('2 products have a quantity price deeper');
    request.flush({
      ...SAVED,
      maxDiscountPercent: null,
      quoteExpiryDays: 30,
      version: 4,
      productsLimitedByMaxDiscount: 0,
    });
    await settle();
    expect(document.body.textContent).toContain('Saved the rules.');
    // The page shows what the server saved, including the new count.
    expect(element.textContent).not.toContain('a quantity price deeper');
    expect(button(element, 'Save').disabled).toBe(true);
  });

  it('removes a delivery area', async () => {
    const { element } = await render(SAVED);

    (element.querySelector('button[aria-label="Remove Colombo"]') as HTMLButtonElement).click();
    await settle();

    expect(element.querySelectorAll('mat-chip-row')).toHaveLength(1);
    expect(button(element, 'Save').disabled).toBe(false);
  });

  it('explains a lost update and offers to load the latest version', async () => {
    const { element } = await render(SAVED);
    type(element, 'Quotes stay valid', '10');
    await settle();

    button(element, 'Save').click();
    const conflict = problem(409, 'Someone else changed these rules.');
    http.expectOne(URL).flush(conflict.body, conflict.options);
    await settle();

    expect(element.querySelector('.alert')?.textContent).toContain(
      'Someone else changed these rules',
    );
    button(element, 'Load the latest version').click();
    const reload = await vi.waitFor(() => {
      page.detectChanges();
      return http.expectOne(URL);
    });
    reload.flush({ ...SAVED, version: 5 });
    await settle();
    expect(element.querySelector('.alert')).toBeNull();
  });

  it("shows the server's message when a rule is refused", async () => {
    const { element } = await render(SAVED);
    type(element, 'Quotes stay valid', '10');
    await settle();

    button(element, 'Save').click();
    const refused = problem(422, '"Colombo" is in the delivery areas twice.');
    http.expectOne(URL).flush(refused.body, refused.options);
    await settle();

    expect(element.querySelector('.alert')?.textContent).toContain('twice');
  });

  it('tries an order against the saved rules and explains the result', async () => {
    const { element } = await render(SAVED);

    type(element, 'Product', 'pvc');
    const search: TestRequest = await vi.waitFor(() => {
      page.detectChanges();
      return http.expectOne((r) => r.url === '/api/v1/products');
    });
    expect(search.request.params.get('q')).toBe('pvc');
    search.flush({ items: [PIPE], page: 0, size: 8, totalItems: 1, totalPages: 1 });
    await settle();
    component().choose(PIPE);
    type(element, 'Quantity', '20');
    type(element, 'Delivery area', 'Galle');
    await settle();
    button(element, 'Check the order').click();

    const check = http.expectOne('/api/v1/rules/order-preview');
    expect(check.request.body).toEqual({
      lines: [{ productId: PIPE.id, quantity: 20 }],
      deliveryArea: 'Galle',
    });
    check.flush(REFUSED);
    await settle();

    const result = element.querySelector('.result') as HTMLElement;
    expect(result.textContent).toContain('You would not accept this order yet.');
    expect(result.textContent).toContain('Below the minimum of');
    expect(result.textContent).toContain("You don't deliver to Galle");
    expect(result.textContent).toContain('2026');
  });

  it("shows the server's message when an order can't be checked", async () => {
    const { element } = await render(DEFAULTS);
    component().choose(PIPE);
    await settle();

    button(element, 'Check the order').click();
    const missing = problem(404, 'Product not found.');
    http.expectOne('/api/v1/rules/order-preview').flush(missing.body, missing.options);
    await settle();

    expect(element.textContent).toContain('Product not found.');
    expect(element.querySelector('.result')).toBeNull();
  });
});
