import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HarnessLoader } from '@angular/cdk/testing';
import { MatAutocompleteHarness } from '@angular/material/autocomplete/testing';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldHarness } from '@angular/material/form-field/testing';
import { MatSelectHarness } from '@angular/material/select/testing';
import { of } from 'rxjs';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { Router } from '@angular/router';
import { CategoryResponse, ProductRequest, ProductResponse } from '../../../api/generated/models';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { ProductForm } from './product-form';

const SAVED: ProductResponse = {
  id: '0193a0b4-0000-7000-8000-0000000000b2',
  sku: 'PVC-20',
  name: 'PVC pipe 20 mm',
  description: null,
  category: 'Pipes',
  unit: 'm',
  price: { amount: '4.5000', currency: 'USD' },
  stockQty: 100,
  status: 'ACTIVE',
  version: 3,
  updatedAt: '2026-11-09T10:00:00Z',
  attributes: {},
};

const PIPES: CategoryResponse = {
  id: 'c1',
  name: 'Pipes',
  fields: [{ key: 'size', label: 'Size', type: 'TEXT' }],
  version: 0,
  updatedAt: '2026-12-01T10:00:00Z',
};

const FITTINGS: CategoryResponse = {
  id: 'c2',
  name: 'Fittings',
  fields: [
    { key: 'size', label: 'Size', type: 'TEXT', required: true },
    { key: 'length', label: 'Length', type: 'NUMBER', unit: 'm' },
    { key: 'threaded', label: 'Threaded', type: 'YES_NO' },
    { key: 'made', label: 'Made on', type: 'DATE' },
    { key: 'material', label: 'Material', type: 'CHOICE', choices: ['PVC', 'Brass'] },
    { key: 'uses', label: 'Uses', type: 'MULTI_CHOICE', choices: ['Water', 'Gas'] },
  ],
  version: 2,
  updatedAt: '2026-12-01T10:00:00Z',
};

describe('ProductForm', () => {
  let http: HttpTestingController;
  let navigateByUrl: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
    navigateByUrl = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
  });

  afterEach(() => http.verify());

  async function render(id?: string) {
    const fixture = TestBed.createComponent(ProductForm);
    if (id) {
      fixture.componentRef.setInput('id', id);
    }
    // The category suggestions load as soon as the form is created.
    http
      .expectOne((r) => r.url === '/api/v1/categories')
      .flush({
        items: [
          {
            id: 'c1',
            name: 'Pipes',
            fieldCount: 0,
            productCount: 2,
            subcategoryProductCount: 0,
            version: 0,
          },
          {
            id: 'c2',
            name: 'Fittings',
            fieldCount: 1,
            productCount: 0,
            subcategoryProductCount: 0,
            version: 1,
          },
        ],
        page: 0,
        size: 100,
        totalItems: 2,
        totalPages: 1,
      });
    fixture.detectChanges();
    if (id) {
      // The edit page's photo panel asks whether photos are on; here they are off.
      http.expectOne('/api/v1/photo-settings').flush({
        enabled: false,
        maxFileBytes: 0,
        maxPhotosPerProduct: 0,
        quotaBytes: 0,
        usedBytes: 0,
      });
    }
    const loader = TestbedHarnessEnvironment.loader(fixture);
    const input = (name: string) =>
      loader.getHarness(MatInputHarness.with({ selector: `[formControlName=${name}]` }));
    return { fixture, loader, input, element: fixture.nativeElement as HTMLElement };
  }

  /** Answers the form's request for a category's template. */
  async function answerTemplate(
    fixture: { whenStable(): Promise<unknown> },
    template: CategoryResponse = PIPES,
  ) {
    const request = await vi.waitFor(() => http.expectOne(`/api/v1/categories/${template.id}`));
    request.flush(template);
    await fixture.whenStable();
  }

  it('adds a product with trimmed text and empty optional fields as null', async () => {
    const { loader, input } = await render();

    await (await input('sku')).setValue(' PVC-20 ');
    await (await input('name')).setValue(' PVC pipe 20 mm ');
    await (await input('price')).setValue('0.0125');
    await (await input('stockQty')).setValue('120');
    await (await input('minOrderQty')).setValue('40');
    await (await input('variantGroup')).setValue(' PVC pipe ');
    await (await loader.getHarness(MatButtonHarness.with({ text: 'Add product' }))).click();

    const request = http.expectOne('/api/v1/products');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({
      sku: 'PVC-20',
      name: 'PVC pipe 20 mm',
      description: null,
      category: null,
      unit: null,
      price: '0.0125',
      stockQty: 120,
      minOrderQty: 40,
      variantGroup: 'PVC pipe',
      attributes: {},
    });
    request.flush(SAVED, { status: 201, statusText: 'Created' });
    await vi.waitFor(() => expect(navigateByUrl).toHaveBeenCalledWith('/catalog'));
  });

  it('keeps a product’s minimum order, and lets it be cleared but not be 0', async () => {
    const { loader, input, element, fixture } = await render(SAVED.id);
    http
      .expectOne(`/api/v1/products/${SAVED.id}`)
      .flush({ ...SAVED, minOrderQty: 40, variantGroup: 'Pipe' });
    await answerTemplate(fixture);
    const minimum = await input('minOrderQty');
    expect(await minimum.getValue()).toBe('40');

    await minimum.setValue('0');
    const save = await loader.getHarness(MatButtonHarness.with({ text: 'Save changes' }));
    await save.click();
    http.expectNone(`/api/v1/products/${SAVED.id}`);
    expect(element.textContent).toContain('from 1 to 10,000,000, or nothing');

    await minimum.setValue('');
    await save.click();
    const request = http.expectOne(`/api/v1/products/${SAVED.id}`);
    expect((request.request.body as ProductRequest).minOrderQty).toBeNull();
    expect((request.request.body as ProductRequest).variantGroup).toBe('Pipe');
    request.flush(SAVED);
    await vi.waitFor(() => expect(navigateByUrl).toHaveBeenCalledWith('/catalog'));
  });

  it('rejects a price with too many decimals before sending anything', async () => {
    const { loader, input, element, fixture } = await render();

    await (await input('sku')).setValue('PVC-20');
    await (await input('name')).setValue('Pipe');
    await (await input('price')).setValue('1.23456');
    await (await loader.getHarness(MatButtonHarness.with({ text: 'Add product' }))).click();
    await fixture.whenStable();

    http.expectNone('/api/v1/products');
    expect(element.textContent).toContain('at most 4 decimals');
  });

  it('shows a duplicate SKU under the SKU field', async () => {
    const { loader, input, element, fixture } = await render();
    await (await input('sku')).setValue('PVC-20');
    await (await input('name')).setValue('Pipe');
    await (await input('price')).setValue('1');
    await (await loader.getHarness(MatButtonHarness.with({ text: 'Add product' }))).click();

    const { body, options } = problem(409, 'Another product already uses SKU PVC-20.', [
      { field: 'sku', message: 'Another product already uses SKU PVC-20.' },
    ]);
    http.expectOne('/api/v1/products').flush(body, options);

    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(element.querySelector('mat-error')?.textContent).toContain('already uses SKU');
    });
    expect(navigateByUrl).not.toHaveBeenCalled();
  });

  it('takes no input until the product has loaded, so nothing typed is overwritten', async () => {
    const { element, fixture } = await render(SAVED.id);
    expect(element.querySelector('form')).toBeNull();

    http.expectOne(`/api/v1/products/${SAVED.id}`).flush(SAVED);
    await answerTemplate(fixture);
    fixture.detectChanges();
    expect(element.querySelector('form')).not.toBeNull();
  });

  it('loads a product for editing and saves it with the loaded version', async () => {
    const { loader, input, fixture } = await render(SAVED.id);

    http.expectOne(`/api/v1/products/${SAVED.id}`).flush(SAVED);
    await answerTemplate(fixture);
    expect(await (await input('price')).getValue()).toBe('4.50');

    await (await input('price')).setValue('4.75');
    await (await loader.getHarness(MatButtonHarness.with({ text: 'Save changes' }))).click();

    const request = http.expectOne(`/api/v1/products/${SAVED.id}`);
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toMatchObject({ price: '4.75', version: 3, unit: 'm' });
    request.flush({ ...SAVED, version: 4 });
    await vi.waitFor(() => expect(navigateByUrl).toHaveBeenCalledWith('/catalog'));
  });

  describe('location', () => {
    const KANDY = { name: 'Peradeniya Road, Kandy', latitude: 7.290572, longitude: 80.633728 };

    function locationInput(loader: HarnessLoader, name: 'name' | 'coordinates') {
      return loader.getHarness(
        MatInputHarness.with({ selector: `[formGroupName=location] [formControlName=${name}]` }),
      );
    }

    async function fillRequired(input: (name: string) => Promise<MatInputHarness>) {
      await (await input('sku')).setValue('BIKE-1');
      await (await input('name')).setValue('Mountain bike');
      await (await input('price')).setValue('10');
    }

    it('sends a place name with pasted coordinates', async () => {
      const { loader, input } = await render();
      await fillRequired(input);

      await (await locationInput(loader, 'name')).setValue(' Peradeniya Road, Kandy ');
      await (await locationInput(loader, 'coordinates')).setValue('7.290572, 80.633728');
      await (await loader.getHarness(MatButtonHarness.with({ text: 'Add product' }))).click();

      const request = http.expectOne('/api/v1/products');
      expect(request.request.body.location).toEqual(KANDY);
      request.flush(SAVED, { status: 201, statusText: 'Created' });
    });

    it('shows a loaded location and removes it when both inputs are cleared', async () => {
      const { loader, fixture } = await render(SAVED.id);
      http.expectOne(`/api/v1/products/${SAVED.id}`).flush({ ...SAVED, location: KANDY });
      await answerTemplate(fixture);

      const coordinates = await locationInput(loader, 'coordinates');
      expect(await coordinates.getValue()).toBe('7.290572, 80.633728');
      await coordinates.setValue('');
      await (await locationInput(loader, 'name')).setValue('');
      await (await loader.getHarness(MatButtonHarness.with({ text: 'Save changes' }))).click();

      const request = http.expectOne(`/api/v1/products/${SAVED.id}`);
      expect(request.request.body.location).toBeUndefined();
      request.flush({ ...SAVED, version: 4 });
    });

    it('asks for both parts and readable coordinates before sending anything', async () => {
      const { loader, input, element, fixture } = await render();
      await fillRequired(input);
      const save = await loader.getHarness(MatButtonHarness.with({ text: 'Add product' }));

      await (await locationInput(loader, 'name')).setValue('Kandy');
      await save.click();
      await fixture.whenStable();
      expect(element.querySelector('.location-missing')?.textContent).toContain(
        'Add the coordinates',
      );

      await (await locationInput(loader, 'coordinates')).setValue('151.2093, -33.8688');
      await save.click();
      await fixture.whenStable();
      expect(element.textContent).toContain('These look swapped');
      http.expectNone('/api/v1/products');
    });

    it('puts a server error about latitude under the coordinates', async () => {
      const { loader, input, element, fixture } = await render();
      await fillRequired(input);
      await (await locationInput(loader, 'name')).setValue('Kandy');
      await (await locationInput(loader, 'coordinates')).setValue('7.29, 80.63');
      await (await loader.getHarness(MatButtonHarness.with({ text: 'Add product' }))).click();

      const { body, options } = problem(422, 'Latitude must be between -90 and 90.', [
        { field: 'location.latitude', message: 'Latitude must be between -90 and 90.' },
      ]);
      http.expectOne('/api/v1/products').flush(body, options);

      await vi.waitFor(async () => {
        await fixture.whenStable();
        const coordinates = element.querySelector('[formControlName=coordinates]');
        const errorText = coordinates?.closest('mat-form-field')?.querySelector('mat-error');
        expect(errorText?.textContent).toContain('Latitude must be between');
      });
    });
  });

  it('links to the quantity prices only when editing', async () => {
    const adding = await render();
    expect(adding.element.querySelector('a[href$="/prices"]')).toBeNull();
    adding.fixture.destroy();

    const editing = await render(SAVED.id);
    http.expectOne(`/api/v1/products/${SAVED.id}`).flush(SAVED);
    await answerTemplate(editing.fixture);
    editing.fixture.detectChanges();

    const link = editing.element.querySelector('a[href$="/prices"]') as HTMLAnchorElement;
    expect(link.getAttribute('href')).toBe(`/catalog/${SAVED.id}/prices`);
    expect(link.textContent).toContain('Quantity prices');
  });

  it('explains a lost update and offers to load the latest version', async () => {
    const { loader, element, fixture } = await render(SAVED.id);
    http.expectOne(`/api/v1/products/${SAVED.id}`).flush(SAVED);
    await answerTemplate(fixture);

    await (await loader.getHarness(MatButtonHarness.with({ text: 'Save changes' }))).click();
    const { body, options } = problem(
      409,
      'This record was changed by someone else. Reload it and try again.',
    );
    http.expectOne(`/api/v1/products/${SAVED.id}`).flush(body, options);

    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(element.querySelector('[role=alert]')?.textContent).toContain(
        'Someone else changed this product',
      );
    });
    await (
      await loader.getHarness(MatButtonHarness.with({ text: 'Load the latest version' }))
    ).click();
    http.expectOne(`/api/v1/products/${SAVED.id}`).flush({ ...SAVED, version: 5 });
  });
  it('offers the supplier’s categories while typing and still accepts a new name', async () => {
    const { loader, input, fixture } = await render();

    const category = await loader.getHarness(
      MatAutocompleteHarness.with({ selector: '[formControlName=category]' }),
    );
    await category.focus();
    expect(await category.getOptions().then((o) => Promise.all(o.map((x) => x.getText())))).toEqual(
      ['Pipes', 'Fittings'],
    );

    await category.enterText('fit');
    expect(await category.getOptions().then((o) => Promise.all(o.map((x) => x.getText())))).toEqual(
      ['Fittings'],
    );

    await category.clear();
    await category.enterText('Valves');
    await (await input('sku')).setValue('V-1');
    await (await input('name')).setValue('Ball valve');
    await (await input('price')).setValue('9');
    await (await loader.getHarness(MatButtonHarness.with({ text: 'Add product' }))).click();
    await fixture.whenStable();

    const request = http.expectOne('/api/v1/products');
    expect(request.request.body).toMatchObject({ category: 'Valves' });
    request.flush(SAVED, { status: 201, statusText: 'Created' });
    await vi.waitFor(() => expect(navigateByUrl).toHaveBeenCalledWith('/catalog'));
  });
  async function field(loader: HarnessLoader, label: string) {
    return loader.getHarness(MatFormFieldHarness.with({ floatingLabelText: label }));
  }

  /**
   * Types a category name without a harness: harnesses wait for the page to settle, and the page
   * waits for the template request this test answers next.
   */
  function chooseCategory(fixture: ComponentFixture<ProductForm>, name: string) {
    const input = (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>(
      'input[formControlName=category]',
    );
    if (!input) {
      throw new Error('No category input');
    }
    input.value = name;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  it('shows the category’s fields and sends their values', async () => {
    const { loader, input, fixture } = await render();
    chooseCategory(fixture, 'Fittings');
    await answerTemplate(fixture, FITTINGS);

    // Units and the date picker button sit in the form field's suffix slots, not in the input.
    const element = fixture.nativeElement as HTMLElement;
    const suffixes = [...element.querySelectorAll('.mat-mdc-form-field-text-suffix')].map((e) =>
      e.textContent?.trim(),
    );
    expect(suffixes).toContain('m');
    expect(
      element.querySelector('.mat-mdc-form-field-icon-suffix mat-datepicker-toggle'),
    ).not.toBeNull();
    const hints = [...element.querySelectorAll('.mat-mdc-form-field-hint-wrapper')].map(
      (e) => e.textContent ?? '',
    );
    expect(hints.some((hint) => hint.includes('Pick any'))).toBe(true);

    await (await input('sku')).setValue('ELB-20');
    await (await input('name')).setValue('Elbow');
    await (await input('price')).setValue('2');
    await (
      (await (await field(loader, 'Size')).getControl(MatInputHarness)) as MatInputHarness
    ).setValue(' 20 mm ');
    await (
      (await (await field(loader, 'Length')).getControl(MatInputHarness)) as MatInputHarness
    ).setValue('2.5');
    await (
      (await (await field(loader, 'Made on')).getControl(MatInputHarness)) as MatInputHarness
    ).setValue('2025-03-31');
    const threaded = (await (
      await field(loader, 'Threaded')
    ).getControl(MatSelectHarness)) as MatSelectHarness;
    await threaded.open();
    await threaded.clickOptions({ text: 'Yes' });
    const material = (await (
      await field(loader, 'Material')
    ).getControl(MatSelectHarness)) as MatSelectHarness;
    await material.open();
    await material.clickOptions({ text: 'Brass' });
    const uses = (await (
      await field(loader, 'Uses')
    ).getControl(MatSelectHarness)) as MatSelectHarness;
    await uses.open();
    await uses.clickOptions({ text: 'Gas' });
    await uses.clickOptions({ text: 'Water' });
    await uses.close();
    await (await loader.getHarness(MatButtonHarness.with({ text: 'Add product' }))).click();

    const request = http.expectOne('/api/v1/products');
    expect(request.request.body.category).toBe('Fittings');
    expect(request.request.body.attributes).toEqual({
      size: '20 mm',
      length: '2.5',
      threaded: true,
      made: '2025-03-31',
      material: 'Brass',
      uses: ['Water', 'Gas'],
    });
    request.flush(SAVED, { status: 201, statusText: 'Created' });
    await vi.waitFor(() => expect(navigateByUrl).toHaveBeenCalledWith('/catalog'));
  });

  it('asks for required fields and checks numbers before sending', async () => {
    const { loader, input, element, fixture } = await render();
    chooseCategory(fixture, 'Fittings');
    await answerTemplate(fixture, FITTINGS);
    await (await input('sku')).setValue('ELB-20');
    await (await input('name')).setValue('Elbow');
    await (await input('price')).setValue('2');
    await (
      (await (await field(loader, 'Length')).getControl(MatInputHarness)) as MatInputHarness
    ).setValue('2.1234567');

    await (await loader.getHarness(MatButtonHarness.with({ text: 'Add product' }))).click();
    await fixture.whenStable();

    http.expectNone('/api/v1/products');
    expect(element.textContent).toContain('Size is required.');
    expect(element.textContent).toContain('at most 6 decimals');
  });

  it('shows a value the server refused under its field', async () => {
    const { loader, input, element, fixture } = await render();
    chooseCategory(fixture, 'Fittings');
    await answerTemplate(fixture, FITTINGS);
    await (await input('sku')).setValue('ELB-20');
    await (await input('name')).setValue('Elbow');
    await (await input('price')).setValue('2');
    await (
      (await (await field(loader, 'Size')).getControl(MatInputHarness)) as MatInputHarness
    ).setValue('20');
    await (await loader.getHarness(MatButtonHarness.with({ text: 'Add product' }))).click();

    const { body, options } = problem(422, 'Size must be at most 500 characters.', [
      { field: 'attributes.size', message: 'Size must be at most 500 characters.' },
    ]);
    http.expectOne('/api/v1/products').flush(body, options);
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(element.querySelector('mat-error')?.textContent).toContain('at most 500 characters');
    });
    expect(element.querySelector('.app-alert')).toBeNull();
  });

  it('lists the values another category would drop and asks before saving', async () => {
    const { loader, element, fixture } = await render(SAVED.id);
    http
      .expectOne(`/api/v1/products/${SAVED.id}`)
      .flush({ ...SAVED, attributes: { colour: 'Grey', size: '20 mm' } });
    await answerTemplate(fixture);
    const open = vi.spyOn(TestBed.inject(MatDialog), 'open');

    chooseCategory(fixture, 'Fittings');
    await answerTemplate(fixture, { ...FITTINGS, fields: [FITTINGS.fields[1]] });
    fixture.detectChanges();
    const warning = element.querySelector('.app-warning')?.textContent ?? '';
    // In the form's order (size was a field), then by key for values no template named.
    expect(warning.indexOf('Size: 20 mm')).toBeLessThan(warning.indexOf('colour: Grey'));

    open.mockReturnValue({ afterClosed: () => of(false) } as never);
    await (await loader.getHarness(MatButtonHarness.with({ text: 'Save changes' }))).click();
    await fixture.whenStable();
    http.expectNone(`/api/v1/products/${SAVED.id}`);

    open.mockReturnValue({ afterClosed: () => of(true) } as never);
    await (await loader.getHarness(MatButtonHarness.with({ text: 'Save changes' }))).click();
    const request = await vi.waitFor(() => http.expectOne(`/api/v1/products/${SAVED.id}`));
    expect(request.request.body.category).toBe('Fittings');
    expect(request.request.body.attributes).toEqual({});
    request.flush({ ...SAVED, category: 'Fittings' });
  });

  it('keeps the saved values when the category’s fields cannot be loaded', async () => {
    const { loader, element, fixture } = await render(SAVED.id);
    http
      .expectOne(`/api/v1/products/${SAVED.id}`)
      .flush({ ...SAVED, attributes: { size: '20 mm' } });
    const { body, options } = problem(500, 'Failed.');
    (await vi.waitFor(() => http.expectOne('/api/v1/categories/c1'))).flush(body, options);
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(element.querySelector('[role=alert]')?.textContent).toContain('could not be loaded');
    });

    await (await loader.getHarness(MatButtonHarness.with({ text: 'Save changes' }))).click();

    const request = http.expectOne(`/api/v1/products/${SAVED.id}`);
    expect(request.request.body.attributes).toBeUndefined();
    request.flush(SAVED);
  });
});
