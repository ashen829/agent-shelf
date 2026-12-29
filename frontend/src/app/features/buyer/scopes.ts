/** What an assistant may do, in the buyer's words. */
const SCOPES: Record<string, string> = {
  'catalog.read': 'Search products, see prices and stock, and report a listing to our staff',
  'quotes.write': 'Ask suppliers for quotes in your name, and see their status',
};

export function scopeLabel(scope: string): string {
  return SCOPES[scope] ?? scope;
}
