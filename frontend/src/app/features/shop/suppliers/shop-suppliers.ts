import { Component, computed, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { ShopApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { placeName } from '../../../shared/place';
import { SupplierLogo } from '../../../shared/supplier-logo/supplier-logo';
import { pageMeta } from '../../../core/site/page-meta';

/** Every supplier in the shop, by name. */
@Component({
  selector: 'app-shop-suppliers',
  imports: [MatButtonModule, MatPaginatorModule, MatProgressBarModule, RouterLink, SupplierLogo],
  template: `
    <div class="shop-page">
      <nav class="shop-crumbs" aria-label="Breadcrumb">
        <ol>
          <li><a routerLink="/">Home</a></li>
          <li aria-current="page">Suppliers</li>
        </ol>
      </nav>
      <h1>Suppliers</h1>
      <p>Our staff checked each company, its website and its contact address.</p>
      @if (suppliers.isLoading()) {
        <mat-progress-bar mode="indeterminate" aria-label="Loading suppliers" />
      }
      @if (error(); as message) {
        <div class="app-alert" role="alert">
          <p>{{ message }}</p>
          <button mat-stroked-button type="button" (click)="suppliers.reload()">Try again</button>
        </div>
      } @else if (suppliers.hasValue()) {
        @let page = suppliers.value();
        <ul class="shop-suppliers">
          @for (s of page.items; track s.id) {
            <li>
              <a [routerLink]="['/shop/suppliers', s.id]">
                <app-supplier-logo [url]="s.logoUrl" [name]="s.name" />
                <div>
                  <strong>{{ s.name }}</strong>
                  <small>{{ placeName(s) }}</small>
                </div>
              </a>
            </li>
          } @empty {
            <li>There are no suppliers yet.</li>
          }
        </ul>
        @if (page.totalPages > 1) {
          <mat-paginator
            [length]="page.totalItems"
            [pageIndex]="page.page"
            [pageSize]="page.size"
            [hidePageSize]="true"
            (page)="pageIndex.set($event.pageIndex)"
            aria-label="Supplier pages"
          />
        }
      }
    </div>
  `,
})
export class ShopSuppliers {
  private readonly api = inject(ShopApi);
  protected readonly pageIndex = signal(0);
  protected readonly suppliers = resource({
    params: () => ({ page: this.pageIndex() }),
    loader: ({ params }) => this.api.listShopSuppliers(params),
  });
  protected readonly error = computed(() => {
    const error = this.suppliers.error();
    return error ? toProblem(error).detail : null;
  });
  protected readonly placeName = placeName;

  constructor() {
    pageMeta(
      'Wholesale suppliers · AgentShelf',
      'Wholesale suppliers whose company, website and contact address our staff checked. Look at their products and ask for quotes.',
    );
  }
}
