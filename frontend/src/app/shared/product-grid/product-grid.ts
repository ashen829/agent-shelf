import { Component, inject, input } from '@angular/core';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { QueryParamsHandling, RouterLink } from '@angular/router';
import { Comparison } from '../../core/compare/comparison';
import { formatPrice } from '../money';
import { placeName } from '../place';
import { ProductPhoto } from '../product-photo/product-photo';
import { StatusChip } from '../status-chip/status-chip';

interface Price {
  amount: string;
  currency: string;
}

/** What a card shows. Suppliers write the texts: shown as text only. */
export interface GridProduct {
  id: string;
  name: string;
  unit?: string | null;
  /** For one unit, where the list has it. */
  price?: Price | null;
  /** The lowest unit price, for larger quantities. */
  fromPrice?: Price | null;
  /** Null: the supplier doesn't tell. */
  inStock?: boolean | null;
  /** The smallest quantity sold; null: no minimum. */
  minOrderQty?: number | null;
  /** How many variants the card stands for; null: only this product. */
  variants?: number | null;
  thumbnailUrl?: string | null;
  supplier?: { name: string; city?: string | null; country?: string | null } | null;
}

/** Products as cards with a photo, for the shop and for signed-in buyers. */
@Component({
  selector: 'app-product-grid',
  imports: [MatCheckboxModule, ProductPhoto, RouterLink, StatusChip],
  templateUrl: './product-grid.html',
  styleUrl: './product-grid.scss',
})
export class ProductGrid {
  readonly products = input.required<readonly GridProduct[]>();
  /** The product's page is at this path, followed by its ID. */
  readonly path = input('/shop/products');
  /** "preserve" lets the product page lead back to the same results. */
  readonly keepQuery = input<QueryParamsHandling>('');

  /** Whether products can be chosen for comparing; the page then shows the compare bar too. */
  readonly comparable = input(false);

  protected readonly comparison = inject(Comparison);
  protected readonly placeName = placeName;

  protected price(p: GridProduct): string | null {
    const one = p.price ?? p.fromPrice;
    if (!one) {
      return null;
    }
    return `${p.price ? '' : 'From '}${formatPrice(one.amount, one.currency)}`;
  }

  /** The lower price for larger quantities, when there is one. */
  protected lower(p: GridProduct): string | null {
    return p.price && p.fromPrice && p.price.amount !== p.fromPrice.amount
      ? formatPrice(p.fromPrice.amount, p.fromPrice.currency)
      : null;
  }
}
