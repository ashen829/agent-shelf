import { BuyerProduct, BuyerProductHit } from '../../api/generated/models';
import { BasketItem } from '../../core/buyer/basket';

/**
 * A product as the request keeps it: without its price, which the server works out, and at least in
 * the smallest quantity sold.
 */
export function basketItem(p: BuyerProduct | BuyerProductHit, quantity: number): BasketItem | null {
  return p.supplier
    ? {
        productId: p.id,
        name: p.name,
        sku: p.sku,
        unit: p.unit ?? null,
        supplierId: p.supplier.id,
        supplierName: p.supplier.name,
        quantity: Math.max(quantity, p.minOrderQty ?? 1),
        minimum: p.minOrderQty ?? null,
      }
    : null;
}
