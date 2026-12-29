import { Component, computed, inject, input, linkedSignal, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router, RouterLink } from '@angular/router';
import { BuyerMarketplaceApi } from '../../../api/generated/services';
import { Basket } from '../../../core/buyer/basket';
import { toProblem } from '../../../core/errors/problem';
import { formatPrice } from '../../../shared/money';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { quoteTone, StatusChip } from '../../../shared/status-chip/status-chip';
import { basketItem } from '../basket-item';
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
  private readonly basket = inject(Basket);
  private readonly router = inject(Router);
  private readonly snackBar = inject(MatSnackBar);
  protected readonly quote = resource({
    params: () => ({ id: this.id() }),
    loader: ({ params }) => this.api.getMarketplaceQuote(params),
  });
  protected readonly error = computed(() => {
    const error = this.quote.error();
    return error ? toProblem(error).detail : null;
  });

  protected readonly busy = signal(false);
  protected readonly repeatError = linkedSignal<string, string | null>({
    source: this.id,
    computation: () => null,
  });
  /** Names of products that couldn't be asked for again, and whether others could. */
  protected readonly gone = linkedSignal<string, { names: string[]; added: number } | null>({
    source: this.id,
    computation: () => null,
  });

  protected readonly labels = QUOTE_LABELS;
  protected readonly tone = quoteTone;
  protected readonly formatPrice = formatPrice;
  private readonly dates = new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  });

  /** Fills the request with the same products. The buyer still checks it and sends it. */
  protected async repeat(): Promise<void> {
    this.busy.set(true);
    this.repeatError.set(null);
    this.gone.set(null);
    try {
      const { items } = await this.api.repeatMarketplaceQuote({ id: this.id() });
      const offered = items.flatMap((i) => {
        const item = i.product && basketItem(i.product, i.quantity);
        return item ? [item] : [];
      });
      if (!this.basket.putAll(offered)) {
        this.repeatError.set('Your request has no room for these products. Send it first.');
      } else if (offered.length < items.length) {
        this.gone.set({
          names: items.filter((i) => !i.product).map((i) => i.name),
          added: offered.length,
        });
      } else {
        this.snackBar.open('Added to your request.', undefined, { duration: 4000 });
        await this.router.navigateByUrl('/buyer/request');
      }
    } catch (e) {
      this.repeatError.set(toProblem(e).detail);
    } finally {
      this.busy.set(false);
    }
  }

  protected date(iso: string): string {
    return this.dates.format(new Date(iso));
  }
}
