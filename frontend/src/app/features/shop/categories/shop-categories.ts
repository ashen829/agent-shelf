import { Component, computed, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { ShopApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { ProductPhoto } from '../../../shared/product-photo/product-photo';
import { pageMeta } from '../../../core/site/page-meta';

/** Every category of the shop, by name. */
@Component({
  selector: 'app-shop-categories',
  imports: [MatButtonModule, MatProgressBarModule, ProductPhoto, RouterLink],
  template: `
    <div class="shop-page">
      <nav class="shop-crumbs" aria-label="Breadcrumb">
        <ol>
          <li><a routerLink="/">Home</a></li>
          <li aria-current="page">Categories</li>
        </ol>
      </nav>
      <div class="shop-head"><h1>Categories</h1></div>
      @if (options.isLoading()) {
        <mat-progress-bar mode="indeterminate" aria-label="Loading categories" />
      }
      @if (error(); as message) {
        <div class="app-alert" role="alert">
          <p>{{ message }}</p>
          <button mat-stroked-button type="button" (click)="options.reload()">Try again</button>
        </div>
      } @else if (options.hasValue()) {
        <ul class="shop-tiles">
          @for (c of options.value().categories; track c.name) {
            <li>
              <a routerLink="/shop" [queryParams]="{ category: c.name }">
                <app-product-photo [url]="c.imageUrl" />
                <span>{{ c.name }}</span>
                <small>{{ c.products }} {{ c.products === 1 ? 'product' : 'products' }}</small>
              </a>
            </li>
          } @empty {
            <li>There are no categories yet.</li>
          }
        </ul>
      }
    </div>
  `,
})
export class ShopCategories {
  private readonly api = inject(ShopApi);
  protected readonly options = resource({ loader: () => this.api.getShopOptions() });
  protected readonly error = computed(() => {
    const error = this.options.error();
    return error ? toProblem(error).detail : null;
  });

  constructor() {
    pageMeta(
      'Product categories · AgentShelf',
      'All product categories of the checked wholesale suppliers on AgentShelf, from groceries to building materials.',
    );
  }
}
