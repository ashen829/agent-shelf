import { countryOptions } from './countries';

describe('countryOptions', () => {
  it('lists every country once, by name', () => {
    const options = countryOptions();

    expect(options).toHaveLength(243);
    expect(new Set(options.map((o) => o.code)).size).toBe(243);
    expect(options.find((o) => o.code === 'LK')?.name).toBe('Sri Lanka');
    expect(options[0].name).toBe('Afghanistan');
  });
});
