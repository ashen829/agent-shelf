import { FormGroup } from '@angular/forms';
import { CategoryFieldDto } from '../../../api/generated/models';
import {
  buildControls,
  collect,
  displayValue,
  droppedKeys,
  fromApi,
  parseIsoDate,
  toApi,
  toIsoDate,
} from './field-values';

const FIELDS: CategoryFieldDto[] = [
  { key: 'make', label: 'Make', type: 'TEXT', required: true },
  { key: 'year', label: 'Year', type: 'NUMBER' },
  { key: 'auto', label: 'Automatic', type: 'YES_NO' },
  { key: 'sold', label: 'Sold on', type: 'DATE' },
  { key: 'fuel', label: 'Fuel', type: 'CHOICE', choices: ['Petrol', 'Diesel'] },
  {
    key: 'extras',
    label: 'Extras',
    type: 'MULTI_CHOICE',
    choices: ['Tow bar', 'Sunroof'],
    required: true,
  },
  { key: 'notes', label: 'Notes', type: 'LONG_TEXT' },
];

describe('ISO dates', () => {
  it('reads a real date as that local day and writes it back the same', () => {
    const date = parseIsoDate('2024-02-29');
    expect(date?.getFullYear()).toBe(2024);
    expect(date?.getMonth()).toBe(1);
    expect(date?.getDate()).toBe(29);
    expect(toIsoDate(date as Date)).toBe('2024-02-29');
  });

  it.each(['2025-02-29', '2025-13-01', '31/03/2025', '', 'soon', 20250331])(
    'refuses %j',
    (value) => {
      expect(parseIsoDate(value)).toBeNull();
    },
  );
});

describe('fromApi and toApi', () => {
  const field = (key: string) => FIELDS.find((f) => f.key === key) as CategoryFieldDto;

  it('turns API values into form values and back', () => {
    expect(fromApi(field('make'), 'Toyota')).toBe('Toyota');
    expect(fromApi(field('year'), '2018')).toBe('2018');
    expect(fromApi(field('auto'), false)).toBe(false);
    expect(fromApi(field('sold'), '2025-03-31')).toEqual(new Date(2025, 2, 31));
    expect(fromApi(field('extras'), ['Sunroof', 3])).toEqual(['Sunroof']);
    expect(fromApi(field('extras'), undefined)).toEqual([]);
    expect(fromApi(field('auto'), 'yes')).toBeNull();

    expect(toApi(field('make'), '  Toyota ')).toBe('Toyota');
    expect(toApi(field('make'), '   ')).toBeUndefined();
    expect(toApi(field('year'), ' 12.5 ')).toBe('12.5');
    expect(toApi(field('auto'), false)).toBe(false);
    expect(toApi(field('auto'), null)).toBeUndefined();
    expect(toApi(field('sold'), new Date(2025, 2, 31))).toBe('2025-03-31');
    expect(toApi(field('extras'), [])).toBeUndefined();
  });
});

describe('buildControls', () => {
  it('starts from the saved values and checks the field rules', () => {
    const group = new FormGroup(buildControls(FIELDS, { make: 'Toyota', year: '2018' }));

    expect(group.controls['make'].value).toBe('Toyota');
    expect(group.controls['year'].value).toBe('2018');
    expect(group.controls['extras'].hasError('required')).toBe(true);
    group.controls['year'].setValue('12.1234567');
    expect(group.controls['year'].hasError('pattern')).toBe(true);
    group.controls['make'].setValue('x'.repeat(501));
    expect(group.controls['make'].hasError('maxlength')).toBe(true);
  });

  it('keeps what was typed for a field with the same key and type', () => {
    const first = new FormGroup(buildControls(FIELDS, { make: 'Toyota' }));
    first.controls['make'].setValue('Honda');
    first.controls['year'].setValue('2020');
    const next: CategoryFieldDto[] = [
      { key: 'make', label: 'Builder', type: 'TEXT' },
      { key: 'year', label: 'Year', type: 'TEXT' },
    ];

    const rebuilt = buildControls(
      next,
      { make: 'Toyota', year: 1999 },
      { fields: FIELDS, group: first },
    );

    expect(rebuilt['make'].value).toBe('Honda');
    // The type changed, so the saved value is read again for the new type (a number isn't text).
    expect(rebuilt['year'].value).toBeNull();
  });
});

describe('collect', () => {
  it('sends only the fields that are set', () => {
    const group = new FormGroup(buildControls(FIELDS, {}));
    group.controls['make'].setValue(' Toyota ');
    group.controls['fuel'].setValue('Diesel');
    group.controls['extras'].setValue(['Sunroof']);
    group.controls['notes'].setValue('  ');

    expect(collect(FIELDS, group)).toEqual({ make: 'Toyota', fuel: 'Diesel', extras: ['Sunroof'] });
  });
});

describe('droppedKeys and displayValue', () => {
  it('lists saved values the template has no field for', () => {
    expect(droppedKeys({ make: 'A', colour: 'Red', size: 2 }, FIELDS)).toEqual(['colour', 'size']);
    expect(droppedKeys({}, [])).toEqual([]);
  });

  it('shows any value as short text', () => {
    expect(displayValue(['Tow bar', 'Sunroof'])).toBe('Tow bar, Sunroof');
    expect(displayValue(true)).toBe('Yes');
    expect(displayValue(false)).toBe('No');
    expect(displayValue('12.5')).toBe('12.5');
    expect(displayValue(null)).toBe('');
  });
});
