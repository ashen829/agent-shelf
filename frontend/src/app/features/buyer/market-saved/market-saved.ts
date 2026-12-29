import { Component, computed, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { BuyerProductHit, BuyerSavedProduct } from '../../../api/generated/models';
import { BuyerMarketplaceApi } from '../../../api/generated/services';
import { Basket } from '../../../core/buyer/basket';
import { toProblem } from '../../../core/errors/problem';
import { formatPrice } from '../../../shared/money';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { ProductPhoto } from '../../../shared/product-photo/product-photo';
import { StatusChip } from '../../../shared/status-chip/status-chip';
import { basketItem } from '../basket-item';

/** Products the buyer keeps for later, as they are offered now (ADR 0036). */
@Component({
  selector: 'app-market-saved',
  imports: [
    MatButtonModule,
    MatPaginatorModule,
    MatProgressBarModule,
    PageHeader,
    Panel,
    ProductPhoto,
    RouterLink,
    StatusChip,
  ],
  templateUrl: './market-saved.html',
  styleUrl: './market-saved.scss',
})
export class MarketSaved {
  private readonly api = inject(BuyerMarketplaceApi);
  private readonly snackBar = inject(MatSnackBar);
  protected readonly basket = inject(Basket);

  protected readonly pageIndex = signal(0);
  protected readonly saved = resource({
    params: () => ({ page: this.pageIndex(), size: 20 }),
    loader: ({ params }) => this.api.listSavedProducts(params),
  });
  protected readonly loadError = computed(() => {
    const error = this.saved.error();
    return error ? toProblem(error).detail : null;
  });
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected price(p: BuyerProductHit): string {
    return p.fromPrice
      ? `From ${formatPrice(p.fromPrice.amount, p.fromPrice.currency)}${p.unit ? ' / ' + p.unit : ''}`
      : 'Price by quote';
  }

  protected add(p: BuyerProductHit): void {
    const item = basketItem(p, 1);
    if (item) {
      this.basket.put(item);
      this.snackBar.open('Added to your request.', undefined, { duration: 4000 });
    }
  }

  protected async remove(item: BuyerSavedProduct): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.api.removeSavedProduct({ productId: item.productId });
      this.snackBar.open(`Removed “${item.name}”.`, undefined, { duration: 4000 });
      // The last one of a page: the page before it, not an empty one.
      if (this.pageIndex() > 0 && this.saved.value()?.items.length === 1) {
        this.pageIndex.update((page) => page - 1);
      } else {
        this.saved.reload();
      }
    } catch (e) {
      this.error.set(toProblem(e).detail);
    } finally {
      this.busy.set(false);
    }
  }

  protected changePage(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
  }
}
