import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { CategoryResponse, ImportPreviewResponse } from '../../../../api/generated/models';
import { appTestProviders } from '../../../../testing/test-setup';
import { ImportFieldColumns } from './import-field-columns';

const PREVIEW: ImportPreviewResponse = {
  headers: ['SKU', 'Name', 'Price', 'Make', 'Doors', 'FUEL'],
  rows: [{ rowNumber: 2, values: ['CAR-1', 'Estate', '10', 'Toyota', '5', 'Diesel'] }],
  rowCount: 4,
  suggestedMapping: { sku: 0, name: 1, price: 2 },
  columns: [
    { index: 0, header: 'SKU', suggestedType: 'TEXT', choices: [], filled: 4 },
    { index: 1, header: 'Name', suggestedType: 'TEXT', choices: [], filled: 4 },
    { index: 2, header: 'Price', suggestedType: 'NUMBER', choices: [], filled: 4 },
    { index: 3, header: 'Make', suggestedType: 'CHOICE', choices: ['Toyota', 'Honda'], filled: 4 },
    { index: 4, header: 'Doors', suggestedType: 'NUMBER', choices: ['3', '5'], filled: 4 },
    {
      index: 5,
      header: 'FUEL',
      suggestedType: 'CHOICE',
      choices: ['Diesel', 'Hydrogen'],
      filled: 4,
    },
  ],
};

const VEHICLES: CategoryResponse = {
  id: 'c1',
  name: 'Vehicles',
  version: 1,
  updatedAt: '2026-12-01T10:00:00Z',
  fields: [
    { key: 'make', label: 'Make', type: 'TEXT', required: true },
    { key: 'fuel', label: 'Fuel', type: 'CHOICE', choices: ['Petrol', 'Diesel'] },
    { key: 'year', label: 'Year', type: 'NUMBER', required: true },
  ],
};

const WINE: CategoryResponse = {
  id: 'c2',
  name: 'Wine',
  version: 1,
  updatedAt: '2026-12-01T10:00:00Z',
  fields: [{ key: 'vintage', label: 'Vintage', type: 'NUMBER' }],
};

describe('ImportFieldColumns', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function render(categoryColumn: number | null = null) {
    const fixture = TestBed.createComponent(ImportFieldColumns);
    fixture.componentRef.setInput('preview', PREVIEW);
    fixture.componentRef.setInput(
      'usedColumns',
      categoryColumn === null ? [0, 1, 2] : [0, 1, 2, categoryColumn],
    );
    fixture.componentRef.setInput('categoryColumn', categoryColumn);
    fixture.detectChanges();
    (await vi.waitFor(() => http.expectOne((r) => r.url === '/api/v1/categories'))).flush({
      items: [
        {
          id: 'c1',
          name: 'Vehicles',
          fieldCount: 3,
          productCount: 0,
          subcategoryProductCount: 0,
          version: 1,
        },
        {
          id: 'c2',
          name: 'Wine',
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
    // With a category column every template loads at once: the test answers those itself.
    if (categoryColumn === null) {
      await fixture.whenStable();
      fixture.detectChanges();
    }
    return {
      fixture,
      component: fixture.componentInstance,
      element: fixture.nativeElement as HTMLElement,
    };
  }

  /** Types without a harness: harnesses would wait for the template request answered next. */
  function typeCategory(fixture: ComponentFixture<ImportFieldColumns>, name: string) {
    const input = (fixture.nativeElement as HTMLElement).querySelector('input');
    if (!input) {
      throw new Error('No category input');
    }
    input.value = name;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  async function answer(
    fixture: ComponentFixture<ImportFieldColumns>,
    ...templates: CategoryResponse[]
  ) {
    for (const template of templates) {
      (await vi.waitFor(() => http.expectOne(`/api/v1/categories/${template.id}`))).flush(template);
    }
    await fixture.whenStable();
    fixture.detectChanges();
  }

  it('sends nothing when no category is named and no column is used', async () => {
    const { component, element } = await render();

    expect(element.querySelectorAll('li.column')).toHaveLength(0);
    expect(component.value()).toEqual({ category: null, fields: [], newFields: [] });
  });

  it('matches columns to the chosen category’s fields by their header', async () => {
    const { fixture, component, element } = await render();
    typeCategory(fixture, 'vehicles');
    await answer(fixture, VEHICLES);

    expect(component.value()).toEqual({
      category: 'vehicles',
      fields: [
        { column: 3, key: 'make' },
        { column: 5, key: 'fuel' },
      ],
      newFields: [],
    });
    const warnings = element.textContent ?? '';
    expect(warnings).toContain('Year is required in vehicles');
    expect(warnings).toContain('Hydrogen');
  });

  it('turns a column into a new field with a key from its label', async () => {
    const { fixture, component } = await render();
    typeCategory(fixture, 'Vehicles');
    await answer(fixture, VEHICLES);

    const doors = component['forms'][4];
    doors.controls.target.setValue('new');
    doors.controls.type.setValue('CHOICE');
    doors.controls.required.setValue(true);

    expect(component.value()?.newFields).toEqual([
      {
        column: 4,
        field: {
          key: 'doors',
          label: 'Doors',
          type: 'CHOICE',
          unit: null,
          required: true,
          choices: ['3', '5'],
        },
      },
    ]);

    doors.controls.label.setValue('');
    expect(component.value()).toBeNull();
  });

  it('creates a new category by name, with new fields only', async () => {
    const { fixture, component, element } = await render();
    typeCategory(fixture, 'Boats');
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.textContent).toContain('A new category');
    const make = component['forms'][3];
    make.controls.target.setValue('new');
    expect(component.value()).toMatchObject({
      category: 'Boats',
      fields: [],
      newFields: [
        { column: 3, field: { key: 'make', type: 'CHOICE', choices: ['Toyota', 'Honda'] } },
      ],
    });
  });

  it('with a category column offers every category’s fields and no new fields', async () => {
    const { fixture, component, element } = await render(4);
    await answer(fixture, VEHICLES, WINE);

    expect(element.querySelector('input')).toBeNull();
    expect(element.textContent).toContain('Each row goes into the category in its Category column');
    expect(component.value()).toEqual({
      category: null,
      fields: [
        { column: 3, key: 'make' },
        { column: 5, key: 'fuel' },
      ],
      newFields: [],
    });
    // Required fields are each category's business there: no warning for them.
    expect(element.textContent).not.toContain('is required');
  });
});
