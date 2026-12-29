import { BuyerProduct, BuyerProductHit } from '../../api/generated/models';
import { BasketItem } from '../../core/buyer/basket';

/** A product as the request keeps it: without its price, which the server works out. */
export function basketItem(p: BuyerProduct | BuyerProductHit, quantity: number): BasketItem | null {
  return p.supplier
    ? {
        productId: p.id,
        name: p.name,
        sku: p.sku,
        unit: p.unit ?? null,
        supplierId: p.supplier.id,
        supplierName: p.supplier.name,
        quantity,
      }
    : null;
}
