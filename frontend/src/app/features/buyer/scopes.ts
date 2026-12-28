/** What an assistant may do, in the buyer's words. */
const SCOPES: Record<string, string> = {
  'catalog.read': 'Search products and see prices and stock',
  'quotes.write': 'Ask suppliers for quotes in your name, and see their status',
};

export function scopeLabel(scope: string): string {
  return SCOPES[scope] ?? scope;
}
