import { Component, computed, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { ShopApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { categoryTree } from '../../../shared/category-tree';
import { ProductPhoto } from '../../../shared/product-photo/product-photo';
import { pageMeta } from '../../../core/site/page-meta';

/** The categories of the shop by name, each with its subcategories. */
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
          @for (branch of tree(); track branch.top.name) {
            @let c = branch.top;
            <li>
              <a class="tile" routerLink="/shop" [queryParams]="{ category: c.name }">
                <app-product-photo [url]="c.imageUrl" />
                <span>{{ c.name }}</span>
                <small>{{ c.products }} {{ c.products === 1 ? 'product' : 'products' }}</small>
              </a>
              @if (branch.below.length > 0) {
                <ul [attr.aria-label]="'In ' + c.name">
                  @for (b of branch.below; track b.name) {
                    <li>
                      <a routerLink="/shop" [queryParams]="{ category: b.name }">{{ b.name }}</a>
                      <small>{{ b.products }}</small>
                    </li>
                  }
                </ul>
              }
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
  protected readonly tree = computed(() =>
    categoryTree(this.options.hasValue() ? this.options.value().categories : []),
  );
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
