import { Component, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleChange, MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { QuoteResponse } from '../../../api/generated/models';
import { QuotesApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { formatPrice } from '../../../shared/money';

type Status = QuoteResponse['status'];

export const STATUS_LABELS: Record<Status, string> = {
  PENDING: 'Waiting for you',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  EXPIRED: 'Expired',
};

/**
 * Quotes that AI buying agents asked for, newest first. Read-only for now: the supplier approves
 * or rejects them in a later step. Agent text (reference, notes, area) is shown as plain text.
 */
@Component({
  selector: 'app-quotes-inbox',
  imports: [MatButtonModule, MatButtonToggleModule, MatPaginatorModule, MatProgressBarModule],
  templateUrl: './quotes-inbox.html',
  styleUrl: './quotes-inbox.scss',
})
export class QuotesInbox {
  private readonly api = inject(QuotesApi);
  private readonly dateFormat = new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  });

  protected readonly filters: readonly { value: Status | ''; label: string }[] = [
    { value: '', label: 'All' },
    { value: 'PENDING', label: STATUS_LABELS.PENDING },
    { value: 'APPROVED', label: STATUS_LABELS.APPROVED },
    { value: 'REJECTED', label: STATUS_LABELS.REJECTED },
    { value: 'EXPIRED', label: STATUS_LABELS.EXPIRED },
  ];
  protected readonly status = signal<Status | ''>('');
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(20);
  protected readonly opened = signal<string | null>(null);

  protected readonly quotes = resource({
    params: () => ({
      status: this.status() || undefined,
      page: this.pageIndex(),
      size: this.pageSize(),
    }),
    loader: ({ params }) => this.api.listQuotes(params),
  });

  /** The opened quote with its lines: the list does not carry them. */
  protected readonly detail = resource({
    params: () => this.opened() ?? undefined,
    loader: ({ params }) => this.api.getQuote({ id: params }),
  });

  protected readonly formatPrice = formatPrice;
  protected readonly labels = STATUS_LABELS;

  protected filter(event: MatButtonToggleChange): void {
    this.status.set(event.value as Status | '');
    this.pageIndex.set(0);
    this.opened.set(null);
  }

  protected changePage(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
    this.opened.set(null);
  }

  protected toggle(id: string): void {
    this.opened.update((current) => (current === id ? null : id));
  }

  protected formatDate(iso: string): string {
    return this.dateFormat.format(new Date(iso));
  }

  protected errorMessage(): string {
    return toProblem(this.quotes.error()).detail;
  }

  protected detailError(): string {
    return toProblem(this.detail.error()).detail;
  }

  protected anyShort(quote: QuoteResponse): boolean {
    return quote.items.some((i) => i.shortOnStock);
  }
}
