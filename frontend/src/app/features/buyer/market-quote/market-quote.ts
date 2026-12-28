import { Component, computed, inject, input, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { BuyerMarketplaceApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { formatPrice } from '../../../shared/money';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { quoteTone, StatusChip } from '../../../shared/status-chip/status-chip';
import { QUOTE_LABELS } from '../quote-status';

@Component({
  selector: 'app-market-quote',
  imports: [MatButtonModule, MatProgressBarModule, PageHeader, Panel, RouterLink, StatusChip],
  templateUrl: './market-quote.html',
  styleUrl: './market-quote.scss',
})
export class MarketQuote {
  /** Bound from the route. */
  readonly id = input.required<string>();

  private readonly api = inject(BuyerMarketplaceApi);
  protected readonly quote = resource({
    params: () => ({ id: this.id() }),
    loader: ({ params }) => this.api.getMarketplaceQuote(params),
  });
  protected readonly error = computed(() => {
    const error = this.quote.error();
    return error ? toProblem(error).detail : null;
  });

  protected readonly labels = QUOTE_LABELS;
  protected readonly tone = quoteTone;
  protected readonly formatPrice = formatPrice;
  private readonly dates = new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  });

  protected date(iso: string): string {
    return this.dates.format(new Date(iso));
  }
}
