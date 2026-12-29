import { Component, computed, effect, inject, input, linkedSignal, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { ShopApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { CompareBar } from '../../../shared/compare-bar/compare-bar';
import { VariantPicker } from '../../../shared/variant-picker/variant-picker';
import { Comparison } from '../../../core/compare/comparison';
import { fieldText } from '../../../shared/field-text';
import { formatPrice } from '../../../shared/money';
import { placeName } from '../../../shared/place';
import { ProductGrid } from '../../../shared/product-grid/product-grid';
import { ProductPhoto } from '../../../shared/product-photo/product-photo';
import { StatusChip } from '../../../shared/status-chip/status-chip';
import { SupplierLogo } from '../../../shared/supplier-logo/supplier-logo';
import { lateMeta } from '../../../core/site/page-meta';

/** One product for everyone. Asking for a quote leads to the same product for signed-in buyers. */
@Component({
  selector: 'app-shop-product',
  imports: [
    CompareBar,
    VariantPicker,
    MatButtonModule,
    MatProgressBarModule,
    ProductGrid,
    ProductPhoto,
    RouterLink,
    StatusChip,
    SupplierLogo,
  ],
  templateUrl: './shop-product.html',
  styleUrl: './shop-product.scss',
})
export class ShopProduct {
  /** Bound from the route. */
  readonly id = input.required<string>();

  private readonly api = inject(ShopApi);
  protected readonly product = resource({
    params: () => ({ id: this.id() }),
    loader: ({ params }) => this.api.getShopProduct(params),
  });
  protected readonly similar = resource({
    params: () => (this.product.hasValue() ? { id: this.product.value().id } : undefined),
    loader: ({ params }) => this.api.listSimilarShopProducts(params),
  });
  protected readonly error = computed(() => {
    const error = this.product.error();
    return error ? toProblem(error).detail : null;
  });
  /** Which photo is shown large; another product starts with its first. */
  protected readonly shown = linkedSignal({ source: this.id, computation: () => 0 });

  protected readonly comparison = inject(Comparison);
  protected readonly fieldText = fieldText;
  protected readonly formatPrice = formatPrice;
  protected readonly placeName = placeName;

  constructor() {
    const meta = lateMeta();
    effect(() => {
      if (this.product.hasValue()) {
        const p = this.product.value();
        meta(
          p.name,
          p.description ||
            `${p.name} from ${p.supplier.name}, a checked wholesale supplier. Ask for a quote on AgentShelf.`,
        );
      } else if (this.error()) {
        meta('Product not found', 'This product is not on AgentShelf.', false);
      }
    });
  }
}
