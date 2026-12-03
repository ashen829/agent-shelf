/**
 * What an AI job cost, as dollars: "$0.03", "$0.0011" for fractions of a cent, and "less than
 * $0.0001" below that. Amounts come from the server as decimal text with up to six places.
 */
export function formatCost(amount: string, currency: string): string {
  const value = Number(amount);
  if (!Number.isFinite(value)) {
    return '—';
  }
  const format = (n: number, places: number) =>
    new Intl.NumberFormat('en-US', {
      style: 'currency',
      currency,
      minimumFractionDigits: 2,
      maximumFractionDigits: places,
    }).format(n);
  if (value > 0 && value < 0.0001) {
    return `less than ${format(0.0001, 4)}`;
  }
  return format(value, value > 0 && value < 0.01 ? 4 : 2);
}
