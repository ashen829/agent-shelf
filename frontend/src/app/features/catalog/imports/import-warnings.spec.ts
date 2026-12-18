import { decimalWarning, stockWarning } from './import-warnings';

describe('decimalWarning', () => {
  it('warns when point-decimal prices meet a decimal comma, with what would go wrong', () => {
    const warning = decimalWarning(['282.51', '13.86', '3.79'], ',');

    expect(warning).toContain('look like 282.51, but you chose a decimal comma');
    expect(warning).toContain('282.51 would import as 28,251');
  });

  it('warns the other way round too', () => {
    const warning = decimalWarning(['12,50', '3,99'], '.');

    expect(warning).toContain('look like 12,50, but you chose a decimal point');
    expect(warning).toContain('12,50 would import as 1,250');
  });

  it('reads thousands separators like the server does', () => {
    expect(decimalWarning(['1,234.50'], ',')).toContain('1,234.50 would import as 1.2345');
    expect(decimalWarning(['1.234,50'], '.')).toContain('1.234,50 would import as 1.2345');
  });

  it('says nothing when the choice fits', () => {
    expect(decimalWarning(['282.51', '1,234.50'], '.')).toBeNull();
    expect(decimalWarning(['282,51', '1.234,50'], ',')).toBeNull();
  });

  it('says nothing when the values could be read either way, or are missing', () => {
    expect(decimalWarning(['1,234', '12', '5.000'], ',')).toBeNull();
    expect(decimalWarning(['', '  '], ',')).toBeNull();
    expect(decimalWarning([], '.')).toBeNull();
  });

  it('follows most rows when a file mixes both', () => {
    expect(decimalWarning(['12,50', '3,99', '7.25'], ',')).toBeNull();
    expect(decimalWarning(['12.50', '3.99', '7,25'], ',')).not.toBeNull();
  });
});

describe('stockWarning', () => {
  it('warns only when no column holds the stock', () => {
    expect(stockWarning(null)).toContain('Every product will import with 0 in stock');
    expect(stockWarning(0)).toBeNull();
    expect(stockWarning(4)).toBeNull();
  });
});
