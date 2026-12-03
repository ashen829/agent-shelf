import { formatCost } from './format-cost';

describe('formatCost', () => {
  it('shows cents normally and four places for fractions of a cent', () => {
    expect(formatCost('0.029412', 'USD')).toBe('$0.03');
    expect(formatCost('0.001103', 'USD')).toBe('$0.0011');
    expect(formatCost('0.000210', 'USD')).toBe('$0.0002');
    expect(formatCost('0.000010', 'USD')).toBe('less than $0.0001');
    expect(formatCost('12.5', 'USD')).toBe('$12.50');
    expect(formatCost('0.000000', 'USD')).toBe('$0.00');
  });

  it('shows a dash for something that is not a number', () => {
    expect(formatCost('abc', 'USD')).toBe('—');
  });
});
