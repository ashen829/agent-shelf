import { Component, computed, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { BuyerMarketplaceApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { formatPrice } from '../../../shared/money';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { quoteTone, StatusChip } from '../../../shared/status-chip/status-chip';
import { relativeTime } from '../../../shared/time';
import { QUOTE_LABELS } from '../quote-status';

/** Every quote of the buyer, whether asked for here or by an assistant. */
@Component({
  selector: 'app-market-quotes',
  imports: [
    MatButtonModule,
    MatPaginatorModule,
    MatProgressBarModule,
    PageHeader,
    Panel,
    RouterLink,
    StatusChip,
  ],
  templateUrl: './market-quotes.html',
  styleUrl: './market-quotes.scss',
})
export class MarketQuotes {
  private readonly api = inject(BuyerMarketplaceApi);

  protected readonly pageIndex = signal(0);
  protected readonly quotes = resource({
    params: () => ({ page: this.pageIndex(), size: 20 }),
    loader: ({ params }) => this.api.listMarketplaceQuotes(params),
  });
  protected readonly error = computed(() => {
    const error = this.quotes.error();
    return error ? toProblem(error).detail : null;
  });

  protected readonly labels = QUOTE_LABELS;
  protected readonly tone = quoteTone;
  protected readonly formatPrice = formatPrice;
  protected readonly time = relativeTime;

  protected changePage(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
  }
}
