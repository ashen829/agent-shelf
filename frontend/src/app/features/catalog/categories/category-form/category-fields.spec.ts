import { fieldGroup, parseChoices, slug, toDto, uniqueKeys } from './category-fields';
import { FormArray } from '@angular/forms';

describe('slug', () => {
  it.each([
    ['Fuel type', 'fuel_type'],
    ['  Year  ', 'year'],
    ['Engine size (cc)', 'engine_size_cc'],
    ['Année', 'annee'],
    ['3D model', 'f_3d_model'],
    ['', ''],
    ['!!!', ''],
  ])('turns %j into %j', (label, key) => {
    expect(slug(label)).toBe(key);
  });

  it('keeps a key within 40 characters without a trailing underscore', () => {
    const key = slug('a'.repeat(39) + ' b');
    expect(key.length).toBeLessThanOrEqual(40);
    expect(key.endsWith('_')).toBe(false);
  });
});

describe('parseChoices', () => {
  it('splits lines, trims them and drops empty ones', () => {
    expect(parseChoices(' Petrol \n\nDiesel\n  \n')).toEqual(['Petrol', 'Diesel']);
  });
});

describe('fieldGroup', () => {
  it('derives the key from the label until the key is typed by hand', () => {
    const row = fieldGroup();

    row.controls.label.setValue('Fuel type');
    expect(row.controls.key.value).toBe('fuel_type');

    row.controls.key.markAsDirty();
    row.controls.label.setValue('Fuel');
    expect(row.controls.key.value).toBe('fuel_type');
  });

  it('locks the key of a saved field but not of a copied one', () => {
    const saved = fieldGroup({ key: 'make', label: 'Make', type: 'TEXT' });
    const copied = fieldGroup({ key: 'make', label: 'Make', type: 'TEXT' }, false);

    expect(saved.controls.key.disabled).toBe(true);
    expect(copied.controls.key.enabled).toBe(true);
  });

  it('refuses keys that are not lower-case letters, digits and underscores', () => {
    const row = fieldGroup();
    for (const bad of ['Make', '1year', 'fuel-type', 'a'.repeat(41)]) {
      row.controls.key.setValue(bad);
      expect(row.controls.key.hasError('pattern')).toBe(true);
    }
    row.controls.key.setValue('fuel_type');
    expect(row.controls.key.valid).toBe(true);
  });

  it('needs 1 to 100 different choices for a choice field', () => {
    const row = fieldGroup();
    row.controls.type.setValue('CHOICE');

    expect(row.getError('choices')).toContain('at least one');

    row.controls.choices.setValue('Red\nred');
    expect(row.getError('choices')).toContain('twice');

    row.controls.choices.setValue('x'.repeat(101));
    expect(row.getError('choices')).toContain('100 characters');

    row.controls.choices.setValue(Array.from({ length: 101 }, (_, i) => `c${i}`).join('\n'));
    expect(row.getError('choices')).toContain('at most 100');

    row.controls.choices.setValue('Red\nBlue');
    expect(row.hasError('choices')).toBe(false);
  });

  it('ignores the choices of other types', () => {
    const row = fieldGroup();
    row.controls.type.setValue('TEXT');
    expect(row.hasError('choices')).toBe(false);
  });
});

describe('uniqueKeys', () => {
  it('reports the first key used twice', () => {
    const a = fieldGroup({ key: 'make', label: 'Make', type: 'TEXT' });
    const b = fieldGroup({ key: 'make', label: 'Brand', type: 'TEXT' });
    const rows = new FormArray([a, b], { validators: [uniqueKeys] });

    expect(rows.getError('duplicateKey')).toBe('make');
    rows.removeAt(1);
    expect(rows.valid).toBe(true);
  });
});

describe('toDto', () => {
  it('sends the unit only for numbers and the choices only for choice fields', () => {
    const number = fieldGroup();
    number.controls.label.setValue(' Mileage ');
    number.controls.type.setValue('NUMBER');
    number.controls.unit.setValue(' km ');
    number.controls.choices.setValue('ignored');
    expect(toDto(number)).toEqual({
      key: 'mileage',
      label: 'Mileage',
      type: 'NUMBER',
      unit: 'km',
      required: false,
      marketplaceVisible: false,
      choices: null,
    });

    const choice = fieldGroup();
    choice.controls.label.setValue('Fuel');
    choice.controls.type.setValue('CHOICE');
    choice.controls.unit.setValue('km');
    choice.controls.choices.setValue('Petrol\n Diesel \n');
    choice.controls.required.setValue(true);
    expect(toDto(choice)).toEqual({
      key: 'fuel',
      label: 'Fuel',
      type: 'CHOICE',
      unit: null,
      required: true,
      marketplaceVisible: false,
      choices: ['Petrol', 'Diesel'],
    });
  });

  it('includes the key of a locked field', () => {
    const row = fieldGroup({ key: 'make', label: 'Make', type: 'TEXT', required: true });
    expect(toDto(row).key).toBe('make');
  });
});

describe('marketplace visibility', () => {
  it('starts hidden and is sent with the field', () => {
    const row = fieldGroup();
    row.controls.label.setValue('Cost');
    expect(toDto(row).marketplaceVisible).toBe(false);

    row.controls.marketplaceVisible.setValue(true);
    expect(toDto(row).marketplaceVisible).toBe(true);
    const copied = fieldGroup(
      { key: 'year', label: 'Year', type: 'NUMBER', marketplaceVisible: true },
      false,
    );
    expect(toDto(copied).marketplaceVisible).toBe(true);
  });
});
