/** "282.51", "1,234.50": a point before the last 1 or 2 digits. */
const POINT_DECIMAL = /^\d{1,3}(,\d{3})+\.\d{1,2}$|^\d+\.\d{1,2}$/;
/** "282,51", "1.234,50": a comma before the last 1 or 2 digits. */
const COMMA_DECIMAL = /^\d{1,3}(\.\d{3})+,\d{1,2}$|^\d+,\d{1,2}$/;

/** How the server reads a price with this separator (see CellParser in the backend). */
function readAs(value: string, separator: '.' | ','): number {
  const thousands = separator === ',' ? '.' : ',';
  const plain = value.split(thousands).join('');
  return Number(separator === ',' ? plain.replace(',', '.') : plain);
}

/**
 * A warning when the prices in the file's first rows are written with the other decimal
 * separator than the one chosen, for example "282.51" with "decimal comma" (it would import as
 * 28,251). `null` when the choice fits, or the values say nothing either way (like "1,234").
 */
export function decimalWarning(prices: readonly string[], chosen: '.' | ','): string | null {
  const values = prices.map((p) => p.replace(/\s/g, '')).filter((p) => p !== '');
  const other = chosen === ',' ? POINT_DECIMAL : COMMA_DECIMAL;
  const same = chosen === ',' ? COMMA_DECIMAL : POINT_DECIMAL;
  const mismatched = values.filter((v) => other.test(v));
  if (mismatched.length === 0 || mismatched.length <= values.filter((v) => same.test(v)).length) {
    return null;
  }
  const example = mismatched[0];
  const imported = readAs(example, chosen).toLocaleString('en', { maximumFractionDigits: 4 });
  const separatorName = chosen === ',' ? 'a decimal comma' : 'a decimal point';
  return (
    `Prices in this file look like ${example}, but you chose ${separatorName}. ` +
    `${example} would import as ${imported}. Check the choice below before you import.`
  );
}

/** A warning when no column holds the stock: every product would import with 0 in stock. */
export function stockWarning(stockColumn: number | null): string | null {
  return stockColumn === null
    ? 'No column is matched to Stock. Every product will import with 0 in stock, and buyers’ ' +
        'agents will see it as out of stock.'
    : null;
}
