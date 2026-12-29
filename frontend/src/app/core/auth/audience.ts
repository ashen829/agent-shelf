/** Who a sign-in page is for. Suppliers and buyers have separate accounts (ADR 0028). */
export type Audience = 'supplier' | 'buyer';

export const TAGLINES: Record<Audience, string> = {
  supplier: 'Sell to AI buying agents. You approve every quote.',
  buyer: 'For buyers. Find suppliers and ask for quotes.',
};

/** The start of the addresses of this audience's sign-in pages. */
export const PATHS: Record<Audience, string> = { supplier: '', buyer: '/buyer' };
