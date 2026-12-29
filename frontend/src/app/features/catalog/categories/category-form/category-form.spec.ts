import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MatDialog } from '@angular/material/dialog';
import { MatInputHarness } from '@angular/material/input/testing';
import { MatSelectHarness } from '@angular/material/select/testing';
import { Router } from '@angular/router';
import { of } from 'rxjs';
import {
  CategoryResponse,
  CategorySummaryPage,
  CategoryTemplatePage,
} from '../../../../api/generated/models';
import { appTestProviders, problem } from '../../../../testing/test-setup';
import { CategoryForm } from './category-form';

const VEHICLES: CategoryResponse = {
  id: 'c1',
  name: 'Vehicles',
  version: 4,
  updatedAt: '2026-12-21T10:00:00Z',
  fields: [
    { key: 'make', label: 'Make', type: 'TEXT', required: true },
    { key: 'year', label: 'Year', type: 'NUMBER', unit: null, required: false },
    { key: 'fuel_type', label: 'Fuel', type: 'CHOICE', choices: ['Petrol', 'Diesel'] },
  ],
};

const summary = (id: string, name: string) => ({
  id,
  name,
  fieldCount: 0,
  productCount: 0,
  subcategoryProductCount: 0,
  version: 0,
});
const PARENTS: CategorySummaryPage = {
  items: [summary('c1', 'Vehicles'), summary('c9', 'Plumbing')],
  page: 0,
  size: 100,
  totalItems: 2,
  totalPages: 1,
};
const TEMPLATES: CategoryTemplatePage = {
  items: [
    {
      id: 'rooms',
      name: 'Rooms and stays',
      description: 'Hotel rooms.',
      fields: [
        { key: 'max_guests', label: 'Maximum guests', type: 'NUMBER', required: true },
        { key: 'view', label: 'View', type: 'CHOICE', choices: ['Sea', 'City'], required: false },
      ],
    },
  ],
  page: 0,
  size: 100,
  totalItems: 1,
  totalPages: 1,
};

describe('CategoryForm', () => {
  let http: HttpTestingController;
  let navigateByUrl: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
    navigateByUrl = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
  });

  afterEach(() => http.verify());

  /** Adding: the templates load first. Editing: the category loads. */
  /** What this one can be under is loaded in both cases. */
  function answerParents() {
    const request = http.expectOne((r) => r.url === '/api/v1/categories');
    expect(request.request.params.get('topOnly')).toBe('true');
    request.flush(PARENTS);
  }

  async function render(id?: string, category = VEHICLES) {
    const fixture = TestBed.createComponent(CategoryForm);
    if (id) {
      fixture.componentRef.setInput('id', id);
    }
    fixture.detectChanges();
    answerParents();
    if (id) {
      http.expectOne(`/api/v1/categories/${id}`).flush(category);
    } else {
      http.expectOne((r) => r.url === '/api/v1/category-templates').flush(TEMPLATES);
    }
    await fixture.whenStable();
    fixture.detectChanges();
    const loader = TestbedHarnessEnvironment.loader(fixture);
    const element = fixture.nativeElement as HTMLElement;
    const inputs = (name: string) =>
      loader.getAllHarnesses(MatInputHarness.with({ selector: `[formControlName=${name}]` }));
    const button = (text: string | RegExp) => loader.getHarness(MatButtonHarness.with({ text }));
    /** A button named by its aria-label, like "Move field 2 up". */
    const labelled = (label: string) =>
      loader.getHarness(MatButtonHarness.with({ selector: `[aria-label="${label}"]` }));
    const settle = async () => {
      await fixture.whenStable();
      fixture.detectChanges();
    };
    return { fixture, loader, element, inputs, button, labelled, settle };
  }

  it('takes no input until the category has loaded, so nothing typed is overwritten', async () => {
    const fixture = TestBed.createComponent(CategoryForm);
    fixture.componentRef.setInput('id', 'c1');
    fixture.detectChanges();
    answerParents();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('form')).toBeNull();

    http.expectOne('/api/v1/categories/c1').flush(VEHICLES);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.querySelector('form')).not.toBeNull();
    });
  });

  it('creates a category with one new field whose key follows its label', async () => {
    const { inputs, button, settle } = await render();

    await (await inputs('name'))[0].setValue(' Pipes ');
    await (await button('Add field')).click();
    await settle();
    await (await inputs('label'))[0].setValue('Pipe size');
    await settle();
    expect(await (await inputs('key'))[0].getValue()).toBe('pipe_size');

    await (await button('Create category')).click();

    const request = http.expectOne('/api/v1/categories');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({
      name: 'Pipes',
      parentId: null,
      fields: [
        {
          key: 'pipe_size',
          label: 'Pipe size',
          type: 'TEXT',
          unit: null,
          required: false,
          marketplaceVisible: false,
          choices: null,
        },
      ],
    });
    request.flush({ ...VEHICLES, name: 'Pipes' }, { status: 201, statusText: 'Created' });
    await vi.waitFor(() => expect(navigateByUrl).toHaveBeenCalledWith('/categories'));
  });

  it('copies a starter template into the form and lets the supplier change it', async () => {
    const { loader, inputs, button, element, settle } = await render();

    const [select] = await loader.getAllHarnesses(MatSelectHarness);
    await select.open();
    await select.clickOptions({ text: 'Rooms and stays' });
    await settle();

    expect(await (await inputs('name'))[0].getValue()).toBe('Rooms and stays');
    expect(element.querySelectorAll('fieldset.field')).toHaveLength(2);
    // A copied field is new, so its key can still be changed before the first save.
    expect(await (await inputs('key'))[0].isDisabled()).toBe(false);

    await (await button('Create category')).click();
    const request = http.expectOne('/api/v1/categories');
    expect(request.request.body.fields.map((f: { key: string }) => f.key)).toEqual([
      'max_guests',
      'view',
    ]);
    expect(request.request.body.fields[1].choices).toEqual(['Sea', 'City']);
    request.flush(VEHICLES, { status: 201, statusText: 'Created' });
  });

  it('does not send a category without a name or with an incomplete field', async () => {
    const { inputs, button, element, settle } = await render();

    await (await button('Add field')).click();
    await settle();
    await (await button('Create category')).click();
    await settle();

    http.expectNone('/api/v1/categories');
    expect(element.textContent).toContain('Enter a name.');
    expect(element.textContent).toContain('Enter a label.');

    await (await inputs('name'))[0].setValue('Pipes');
    await (await inputs('label'))[0].setValue('Size');
    await (await button('Create category')).click();
    http.expectOne('/api/v1/categories').flush(VEHICLES, { status: 201, statusText: 'Created' });
  });

  it('asks for choices on a choice field and refuses repeated ones', async () => {
    const { loader, inputs, button, element, settle } = await render();
    await (await inputs('name'))[0].setValue('Pipes');
    await (await button('Add field')).click();
    await settle();
    await (await inputs('label'))[0].setValue('Material');

    const type = (
      await loader.getAllHarnesses(MatSelectHarness.with({ selector: '[formControlName=type]' }))
    )[0];
    await type.open();
    await type.clickOptions({ text: 'One choice' });
    await settle();
    await (await button('Create category')).click();
    await settle();
    expect(element.textContent).toContain('Add at least one choice');

    const choices = await loader.getHarness(
      MatInputHarness.with({ selector: '[formControlName=choices]' }),
    );
    await choices.setValue('PVC\npvc');
    await (await button('Create category')).click();
    await settle();
    expect(element.textContent).toContain('listed twice');
    http.expectNone('/api/v1/categories');
  });

  it('warns about two fields with the same key', async () => {
    const { inputs, button, element, settle } = await render();
    await (await inputs('name'))[0].setValue('Pipes');
    for (const label of ['Size', 'Size']) {
      await (await button('Add field')).click();
      await settle();
      const labels = await inputs('label');
      await labels[labels.length - 1].setValue(label);
    }
    await settle();

    expect(element.querySelector('[role=alert]')?.textContent).toContain('“size”');
    await (await button('Create category')).click();
    http.expectNone('/api/v1/categories');
  });

  it('loads a category for editing, locks its keys and saves with the loaded version', async () => {
    const { inputs, button, fixture } = await render('c1');

    const keys = await inputs('key');
    expect(keys).toHaveLength(3);
    for (const key of keys) {
      expect(await key.isDisabled()).toBe(true);
    }
    expect(await (await inputs('name'))[0].getValue()).toBe('Vehicles');
    expect(fixture.componentInstance.hasUnsavedChanges()).toBe(false);

    await (await inputs('name'))[0].setValue('Cars');
    expect(fixture.componentInstance.hasUnsavedChanges()).toBe(true);
    await (await button('Save changes')).click();

    const request = http.expectOne('/api/v1/categories/c1');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body.name).toBe('Cars');
    expect(request.request.body.version).toBe(4);
    expect(request.request.body.fields.map((f: { key: string }) => f.key)).toEqual([
      'make',
      'year',
      'fuel_type',
    ]);
    request.flush({ ...VEHICLES, name: 'Cars', version: 5 });
    await vi.waitFor(() => expect(navigateByUrl).toHaveBeenCalledWith('/categories'));
    expect(fixture.componentInstance.hasUnsavedChanges()).toBe(false);
  });

  it('moves fields up and down and removes one', async () => {
    const { button, labelled, element, settle } = await render('c1');

    await (await labelled('Move field 3 up')).click();
    await settle();
    await (await labelled('Remove field 1')).click();
    await settle();
    await (await button('Save changes')).click();

    const request = http.expectOne('/api/v1/categories/c1');
    expect(request.request.body.fields.map((f: { key: string }) => f.key)).toEqual([
      'fuel_type',
      'year',
    ]);
    expect(element.querySelectorAll('fieldset.field')).toHaveLength(2);
    request.flush(VEHICLES);
  });

  it('disables moving the first field up and the last one down', async () => {
    const { labelled } = await render('c1');

    expect(await (await labelled('Move field 1 up')).isDisabled()).toBe(true);
    expect(await (await labelled('Move field 3 down')).isDisabled()).toBe(true);
    expect(await (await labelled('Move field 2 up')).isDisabled()).toBe(false);
  });

  it('puts a category under another one, never under itself', async () => {
    const { loader, button, element, settle } = await render('c1');
    const parent = await loader.getHarness(
      MatSelectHarness.with({ selector: '[formControlName=parentId]' }),
    );
    await parent.open();
    const names = await Promise.all((await parent.getOptions()).map((o) => o.getText()));
    expect(names).toEqual(['No other category', 'Plumbing']);
    await parent.clickOptions({ text: 'Plumbing' });
    await (await button('Save changes')).click();

    const request = http.expectOne('/api/v1/categories/c1');
    expect(request.request.body.parentId).toBe('c9');
    const why = 'This category has subcategories, so it can’t be under another one.';
    const { body, options } = problem(422, why, [{ field: 'parentId', message: why }]);
    request.flush(body, options);
    await vi.waitFor(async () => {
      await settle();
      expect(element.querySelector('mat-error')?.textContent).toContain('has subcategories');
    });
  });

  it('keeps the category a saved one is under', async () => {
    const { button } = await render('c1', { ...VEHICLES, parentId: 'c9', parentName: 'Plumbing' });
    await (await button('Save changes')).click();
    const request = http.expectOne('/api/v1/categories/c1');
    expect(request.request.body.parentId).toBe('c9');
    request.flush(VEHICLES);
  });

  it('shows a taken name under the name field', async () => {
    const { inputs, button, element, settle } = await render();
    await (await inputs('name'))[0].setValue('Pipes');
    await (await button('Create category')).click();

    const { body, options } = problem(409, 'Another category already uses this name.', [
      { field: 'name', message: 'Another category already uses this name.' },
    ]);
    http.expectOne('/api/v1/categories').flush(body, options);
    await vi.waitFor(async () => {
      await settle();
      expect(element.querySelector('mat-error')?.textContent).toContain('already uses this name');
    });
    expect(navigateByUrl).not.toHaveBeenCalled();
  });

  it('explains a template rule the server refused', async () => {
    const { inputs, button, element, settle } = await render();
    await (await inputs('name'))[0].setValue('Pipes');
    await (await button('Create category')).click();

    const { body, options } = problem(422, 'A category can have at most 50 fields.');
    http.expectOne('/api/v1/categories').flush(body, options);
    await vi.waitFor(async () => {
      await settle();
      expect(element.querySelector('.app-alert')?.textContent).toContain('at most 50 fields');
    });
  });

  it('explains a lost update and offers to load the latest version', async () => {
    const { inputs, button, element, settle } = await render('c1');
    await (await inputs('name'))[0].setValue('Cars');
    await (await button('Save changes')).click();

    const { body, options } = problem(409, 'This record was changed by someone else.');
    http.expectOne('/api/v1/categories/c1').flush(body, options);
    await vi.waitFor(async () => {
      await settle();
      expect(element.textContent).toContain('Someone else changed this category');
    });

    await (await button('Load the latest version')).click();
    http.expectOne('/api/v1/categories/c1').flush({ ...VEHICLES, name: 'Trucks', version: 5 });
    await vi.waitFor(async () => {
      await settle();
      expect(element.textContent).not.toContain('Someone else changed this category');
    });
    expect(await (await inputs('name'))[0].getValue()).toBe('Trucks');
  });

  it('deletes a category after confirming', async () => {
    const { button } = await render('c1');
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(true),
    } as never);

    await (await button('Delete category')).click();

    const request = http.expectOne('/api/v1/categories/c1');
    expect(request.request.method).toBe('DELETE');
    request.flush(null, { status: 204, statusText: 'No Content' });
    await vi.waitFor(() => expect(navigateByUrl).toHaveBeenCalledWith('/categories'));
  });

  it('keeps the category and says why when products still use it', async () => {
    const { button, element, settle } = await render('c1');
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(true),
    } as never);

    await (await button('Delete category')).click();
    const { body, options } = problem(409, '3 products use this category.');
    http.expectOne('/api/v1/categories/c1').flush(body, options);
    await vi.waitFor(async () => {
      await settle();
      expect(element.querySelector('.app-alert')?.textContent).toContain('3 products use');
    });
    expect(navigateByUrl).not.toHaveBeenCalled();
  });

  it('does nothing when the supplier cancels the delete', async () => {
    const { button } = await render('c1');
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(false),
    } as never);

    await (await button('Delete category')).click();

    http.expectNone('/api/v1/categories/c1');
  });

  it('still works when the templates cannot be loaded', async () => {
    const fixture = TestBed.createComponent(CategoryForm);
    fixture.detectChanges();
    const { body, options } = problem(500, 'Failed.');
    // Neither are the categories it could be under: it can still be saved on its own.
    http.expectOne((r) => r.url === '/api/v1/categories').flush(body, options);
    http.expectOne((r) => r.url === '/api/v1/category-templates').flush(body, options);
    await fixture.whenStable();
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain(
      'Start from a template',
    );
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Category name');
  });
});
