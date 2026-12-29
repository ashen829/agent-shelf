import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, linkedSignal, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { BuyerQuote } from '../../../api/generated/models';
import { BuyerMarketplaceApi } from '../../../api/generated/services';
import { Basket } from '../../../core/buyer/basket';
import { toProblem } from '../../../core/errors/problem';
import { Conversation, ConversationSource } from '../../../shared/conversation/conversation';
import { formatPrice } from '../../../shared/money';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { ReasonDialog, ReasonDialogData } from '../../../shared/reason-dialog/reason-dialog';
import { quoteTone, StatusChip } from '../../../shared/status-chip/status-chip';
import { basketItem } from '../basket-item';
import { QUOTE_LABELS } from '../quote-status';

@Component({
  selector: 'app-market-quote',
  imports: [
    Conversation,
    MatButtonModule,
    MatProgressBarModule,
    PageHeader,
    Panel,
    RouterLink,
    StatusChip,
  ],
  templateUrl: './market-quote.html',
  styleUrl: './market-quote.scss',
})
export class MarketQuote {
  /** Bound from the route. */
  readonly id = input.required<string>();

  private readonly api = inject(BuyerMarketplaceApi);
  private readonly basket = inject(Basket);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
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

  protected readonly conversation: ConversationSource = {
    me: 'BUYER',
    list: (id) => this.api.listMarketplaceQuoteMessages({ id }),
    write: (id, text) => this.api.writeMarketplaceQuoteMessage({ id, body: { text } }),
    markSeen: (id) => this.api.markMarketplaceQuoteSeen({ id }),
  };
  protected readonly answerError = linkedSignal<string, string | null>({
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

  protected async accept(quote: BuyerQuote): Promise<void> {
    await this.answer(
      () => this.api.acceptMarketplaceOffer({ id: quote.id, body: { version: quote.version } }),
      'You accepted the offer.',
    );
  }

  protected async decline(quote: BuyerQuote): Promise<void> {
    const reason = await firstValueFrom(
      this.dialog
        .open<ReasonDialog, ReasonDialogData, string>(ReasonDialog, {
          data: {
            title: 'Decline this offer?',
            message:
              'The quote is then closed. To ask for something else, write a message instead.',
            hint: 'The supplier reads this',
            confirm: 'Decline offer',
            optional: true,
          },
          width: '520px',
        })
        .afterClosed(),
    );
    if (reason === undefined) {
      return;
    }
    await this.answer(
      () =>
        this.api.declineMarketplaceOffer({
          id: quote.id,
          body: { version: quote.version, reason: reason || null },
        }),
      'You declined the offer.',
    );
  }

  private async answer(send: () => Promise<BuyerQuote>, done: string): Promise<void> {
    this.busy.set(true);
    this.answerError.set(null);
    try {
      this.quote.set(await send());
      this.snackBar.open(done, undefined, { duration: 4000 });
    } catch (e) {
      if (e instanceof HttpErrorResponse && e.status === 409) {
        this.answerError.set('The supplier just changed this quote. Look at it again below.');
        this.quote.reload();
      } else {
        this.answerError.set(toProblem(e).detail);
      }
    } finally {
      this.busy.set(false);
    }
  }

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
