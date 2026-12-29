import { Component, computed, effect, inject, input, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { ShopApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { placeName } from '../../../shared/place';
import { ProductGrid } from '../../../shared/product-grid/product-grid';
import { SupplierLogo } from '../../../shared/supplier-logo/supplier-logo';
import { lateMeta } from '../../../core/site/page-meta';

/** One supplier and the first of its products. */
@Component({
  selector: 'app-shop-supplier',
  imports: [MatButtonModule, MatProgressBarModule, ProductGrid, RouterLink, SupplierLogo],
  template: `
    <div class="shop-page">
      <nav class="shop-crumbs" aria-label="Breadcrumb">
        <ol>
          <li><a routerLink="/">Home</a></li>
          <li><a routerLink="/shop/suppliers">Suppliers</a></li>
          @if (supplier.hasValue()) {
            <li aria-current="page">{{ supplier.value().name }}</li>
          }
        </ol>
      </nav>
      @if (supplier.isLoading()) {
        <mat-progress-bar mode="indeterminate" aria-label="Loading the supplier" />
      }
      @if (error(); as message) {
        <h1>Supplier</h1>
        <div class="app-alert" role="alert">
          <p>{{ message }}</p>
          <a mat-stroked-button routerLink="/shop/suppliers">See all suppliers</a>
        </div>
      } @else if (supplier.hasValue()) {
        @let s = supplier.value();
        <div class="who">
          <app-supplier-logo [url]="s.logoUrl" [name]="s.name" />
          <div>
            <h1>{{ s.name }}</h1>
            <p class="quiet">
              {{ placeName(s) }}{{ placeName(s) ? ' · ' : '' }}Checked by our staff
            </p>
          </div>
        </div>
        @if (s.summary) {
          <p class="summary">{{ s.summary }}</p>
        }
        @if (s.website; as website) {
          <p>
            <a [href]="website" target="_blank" rel="noopener noreferrer nofollow">{{ website }}</a>
          </p>
        }
        <section aria-labelledby="products">
          <div class="shop-head">
            <h2 id="products">Products</h2>
            <a routerLink="/shop" [queryParams]="{ supplier: s.id }">See all with filters</a>
          </div>
          @if (products.hasValue()) {
            @if (products.value().items.length > 0) {
              <app-product-grid [products]="products.value().items" />
            } @else {
              <p>This supplier has no products right now.</p>
            }
          } @else if (products.error()) {
            <div class="app-alert" role="alert">
              <p>The products didn’t load.</p>
              <button mat-stroked-button type="button" (click)="products.reload()">
                Try again
              </button>
            </div>
          } @else {
            <mat-progress-bar mode="indeterminate" aria-label="Loading products" />
          }
        </section>
      }
    </div>
  `,
  styles: `
    .who {
      display: flex;
      align-items: center;
      gap: var(--app-space-4);
    }
    .who > div {
      min-width: 0;
    }
    .quiet {
      margin: 0;
      color: var(--app-ink-muted);
    }
    .summary {
      max-width: 75ch;
      line-height: 1.6;
      overflow-wrap: anywhere;
      white-space: pre-line;
    }
  `,
})
export class ShopSupplier {
  /** Bound from the route. */
  readonly id = input.required<string>();

  private readonly api = inject(ShopApi);
  protected readonly supplier = resource({
    params: () => ({ id: this.id() }),
    loader: ({ params }) => this.api.getShopSupplier(params),
  });
  protected readonly products = resource({
    params: () => (this.supplier.hasValue() ? { supplierId: this.supplier.value().id } : undefined),
    loader: ({ params }) => this.api.searchShop(params),
  });
  protected readonly error = computed(() => {
    const error = this.supplier.error();
    return error ? toProblem(error).detail : null;
  });
  protected readonly placeName = placeName;

  constructor() {
    const meta = lateMeta();
    effect(() => {
      if (this.supplier.hasValue()) {
        const s = this.supplier.value();
        meta(s.name, s.summary || `Products of ${s.name}, a wholesale supplier on AgentShelf.`);
      } else if (this.error()) {
        meta('Supplier not found', 'This supplier is not on AgentShelf.', false);
      }
    });
  }
}
