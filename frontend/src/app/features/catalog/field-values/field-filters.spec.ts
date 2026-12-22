import { decodeFilters, encodeFilters, filterableFields, filterCount } from './field-filters';

describe('field filters in the URL', () => {
  it('round-trips through the URL', () => {
    const filters = { fuel: ['Diesel'], year: { min: '2015' }, auto: true, make: 'Toyota' };

    expect(decodeFilters(encodeFilters(filters))).toEqual(filters);
    expect(filterCount(filters)).toBe(4);
  });

  it('writes nothing for no filters', () => {
    expect(encodeFilters({})).toBeNull();
  });

  it.each([null, '', 'not json', '[1,2]', '"text"', '42', 'null'])(
    'ignores a broken parameter %j',
    (param) => {
      expect(decodeFilters(param)).toEqual({});
    },
  );

  it('drops empty or odd values from a hand-edited link', () => {
    expect(
      decodeFilters(
        JSON.stringify({
          a: '  ',
          b: [],
          c: [1, 'x'],
          d: { min: ' ', max: ' 9 ' },
          e: { from: 1 },
          f: 12,
          g: false,
        }),
      ),
    ).toEqual({ c: ['x'], d: { max: '9' }, g: false });
  });
});

describe('filterableFields', () => {
  it('leaves out long text', () => {
    expect(
      filterableFields([
        { key: 'a', label: 'A', type: 'TEXT' },
        { key: 'b', label: 'B', type: 'LONG_TEXT' },
      ]).map((f) => f.key),
    ).toEqual(['a']);
  });
});
