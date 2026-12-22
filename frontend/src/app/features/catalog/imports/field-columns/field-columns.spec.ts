import { CategoryFieldDto, ColumnProfileDto } from '../../../../api/generated/models';
import {
  allowedTypes,
  fieldTarget,
  fitWarning,
  matchField,
  missingRequired,
  targetKey,
  uniqueKey,
} from './field-columns';

const FIELDS: CategoryFieldDto[] = [
  { key: 'make', label: 'Make', type: 'TEXT', required: true },
  { key: 'fuel_type', label: 'Fuel type', type: 'CHOICE', choices: ['Petrol', 'Diesel'] },
  { key: 'year', label: 'Year', type: 'NUMBER' },
];

function column(overrides: Partial<ColumnProfileDto>): ColumnProfileDto {
  return { index: 3, header: 'Col', suggestedType: 'TEXT', choices: [], filled: 4, ...overrides };
}

describe('field columns', () => {
  it('matches a header to a field by label or key, ignoring case and spacing', () => {
    expect(matchField(' FUEL TYPE ', FIELDS)?.key).toBe('fuel_type');
    expect(matchField('fuel_type', FIELDS)?.key).toBe('fuel_type');
    expect(matchField('make', FIELDS)?.key).toBe('make');
    expect(matchField('Colour', FIELDS)).toBeUndefined();
  });

  it('round-trips a field target', () => {
    expect(targetKey(fieldTarget('make'))).toBe('make');
    expect(targetKey('new')).toBeNull();
    expect(targetKey('skip')).toBeNull();
  });

  it('makes a key from the label that no other field uses', () => {
    expect(uniqueKey('Engine size (cc)', new Set())).toBe('engine_size_cc');
    expect(uniqueKey('Make', new Set(['make']))).toBe('make_2');
    expect(uniqueKey('Make', new Set(['make', 'make_2']))).toBe('make_3');
    expect(uniqueKey('!!!', new Set())).toBe('field');
    expect(uniqueKey('x'.repeat(50), new Set(['x'.repeat(40)])).length).toBeLessThanOrEqual(40);
  });

  it('warns when a column’s values won’t fit the field', () => {
    expect(fitWarning(FIELDS[2], column({ header: 'Year', suggestedType: 'NUMBER' }))).toBeNull();
    expect(fitWarning(FIELDS[2], column({ header: 'Year', suggestedType: 'TEXT' }))).toContain(
      'numbers',
    );
    expect(
      fitWarning(
        FIELDS[1],
        column({ header: 'Fuel', suggestedType: 'CHOICE', choices: ['petrol', 'Hydrogen'] }),
      ),
    ).toContain('Hydrogen');
    expect(
      fitWarning(FIELDS[1], column({ suggestedType: 'CHOICE', choices: ['Petrol', 'diesel'] })),
    ).toBeNull();
    expect(fitWarning(FIELDS[2], column({ suggestedType: 'TEXT', filled: 0 }))).toBeNull();
  });

  it('lists required fields no column fills', () => {
    expect(missingRequired(FIELDS, new Set()).map((f) => f.key)).toEqual(['make']);
    expect(missingRequired(FIELDS, new Set(['make']))).toEqual([]);
  });

  it('offers a choice type only when the column has few enough values', () => {
    expect(allowedTypes(column({ choices: ['a', 'b'] }))).toContain('CHOICE');
    expect(allowedTypes(column({ choices: [] }))).not.toContain('CHOICE');
  });
});
