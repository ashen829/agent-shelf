import { Component, computed, effect, inject, input, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router, RouterLink } from '@angular/router';
import { BuyerFieldValue, BuyerMoney, BuyerQuantityPrice } from '../../api/generated/models';
import { BuyerMarketplaceApi, ShopApi } from '../../api/generated/services';
import { Comparison, MAX_COMPARED } from '../../core/compare/comparison';
import { toProblem } from '../../core/errors/problem';
import { lateMeta } from '../../core/site/page-meta';
import { fieldText } from '../../shared/field-text';
import { formatPrice } from '../../shared/money';
import { placeName } from '../../shared/place';
import { ProductPhoto } from '../../shared/product-photo/product-photo';

/** What visitors and buyers both get of a product. Suppliers write the texts: shown as text only. */
interface Column {
  id: string;
  name: string;
  unit?: string | null;
  photo?: string | null;
  price?: BuyerMoney | null;
  quantityPrices: BuyerQuantityPrice[];
  minOrderQty?: number | null;
  inStock?: boolean | null;
  supplier?: { name: string; city?: string | null; country?: string | null } | null;
  deliveryAreas: string[];
  fields: BuyerFieldValue[];
}

interface Row {
  label: string;
  /** A text for each product; empty when there is nothing to tell. */
  cells: string[];
}

const ID = /^[0-9a-f-]{36}$/i;

/** Up to 4 products next to each other, for visitors and for buyers (ADR 0040). */
@Component({
  selector: 'app-compare-page',
  imports: [MatButtonModule, MatProgressBarModule, ProductPhoto, RouterLink],
  templateUrl: './compare-page.html',
  styleUrl: './compare-page.scss',
})
export class ComparePage {
  /** Bound from the address, so a comparison can be shared: product IDs with commas between. */
  readonly ids = input<string>();
  /** Bound from the route. */
  readonly audience = input<'visitor' | 'buyer'>('visitor');

  private readonly shop = inject(ShopApi);
  private readonly market = inject(BuyerMarketplaceApi);
  private readonly comparison = inject(Comparison);
  private readonly router = inject(Router);
  /** Taking one product off must not open the others again. */
  private readonly loaded = new Map<string, Column | null>();

  protected readonly chosen = computed(() =>
    [...new Set((this.ids() ?? '').split(',').filter((id) => ID.test(id)))].slice(0, MAX_COMPARED),
  );
  protected readonly search = computed(() =>
    this.audience() === 'buyer' ? '/buyer/search' : '/shop',
  );
  protected readonly path = computed(() =>
    this.audience() === 'buyer' ? '/buyer/products' : '/shop/products',
  );

  protected readonly products = resource({
    params: () => this.chosen(),
    loader: async ({ params }) => {
      await Promise.all(
        params
          .filter((id) => !this.loaded.has(id))
          .map(async (id) => this.loaded.set(id, await this.load(id))),
      );
      return params.map((id) => this.loaded.get(id) ?? null);
    },
  });
  protected readonly columns = computed(() =>
    this.products.hasValue() ? this.products.value().filter((p) => p !== null) : [],
  );
  protected readonly gone = computed(() =>
    this.products.hasValue() ? this.products.value().length - this.columns().length : 0,
  );
  protected readonly error = computed(() => {
    const error = this.products.error();
    return error ? toProblem(error).detail : null;
  });
  protected readonly rows = computed(() => rows(this.columns()));

  constructor() {
    const meta = lateMeta();
    effect(() => {
      if (this.audience() === 'visitor') {
        meta('Compare products', 'Wholesale products next to each other.', false);
      }
    });
  }

  protected remove(p: Column): void {
    if (this.comparison.has(p.id)) {
      this.comparison.toggle(p);
    }
    const ids = this.chosen().filter((id) => id !== p.id);
    void this.router.navigate([], {
      queryParams: { ids: ids.join(',') || null },
      replaceUrl: true,
    });
  }

  /** Null: it is no longer offered, or not to this person. */
  private async load(id: string): Promise<Column | null> {
    try {
      if (this.audience() === 'buyer') {
        const p = await this.market.getMarketplaceProduct({ id });
        return { ...p, price: p.basePrice, photo: p.photos[0]?.url };
      }
      const p = await this.shop.getShopProduct({ id });
      return { ...p, photo: p.photos[0]?.thumbnailUrl };
    } catch (e) {
      if (toProblem(e).status === 404) {
        return null;
      }
      throw e;
    }
  }
}

function rows(columns: Column[]): Row[] {
  const per = (p: Column) => (p.unit ? ` / ${p.unit}` : '');
  const all: Row[] = [
    {
      label: 'Price',
      cells: columns.map((p) =>
        p.price ? formatPrice(p.price.amount, p.price.currency) + per(p) : 'By quote',
      ),
    },
    {
      label: 'Larger quantities',
      cells: columns.map((p) =>
        p.quantityPrices
          .map(
            (t) =>
              `From ${t.minQuantity}: ${formatPrice(t.unitPrice.amount, t.unitPrice.currency)}`,
          )
          .join('\n'),
      ),
    },
    {
      label: 'Minimum order',
      cells: columns.map((p) =>
        p.minOrderQty ? `${p.minOrderQty}${p.unit ? ` ${p.unit}` : ''}` : 'None',
      ),
    },
    {
      label: 'Stock',
      cells: columns.map((p) =>
        p.inStock === true ? 'In stock' : p.inStock === false ? 'Out of stock' : '',
      ),
    },
    { label: 'Supplier', cells: columns.map((p) => p.supplier?.name ?? '') },
    { label: 'From', cells: columns.map((p) => (p.supplier ? placeName(p.supplier) : '')) },
    {
      label: 'Delivers to',
      cells: columns.map((p) => p.deliveryAreas.join(', ') || 'Not limited'),
    },
  ];
  // Suppliers name the same thing in different cases.
  const fields = new Map<string, Row>();
  columns.forEach((p, at) => {
    for (const f of p.fields) {
      const key = f.label.toLowerCase();
      const row = fields.get(key) ?? { label: f.label, cells: columns.map(() => '') };
      row.cells[at] = fieldText(f);
      fields.set(key, row);
    }
  });
  return [...all, ...fields.values()].filter((row) => row.cells.some(Boolean));
}
