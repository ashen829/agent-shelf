import { Injectable, inject, signal } from '@angular/core';
import { QuotesApi } from '../../api/generated/services';

/**
 * How many quotes wait for the supplier's answer, for the navigation and the dashboard. Read from
 * the server (two count queries) on each page change, never kept as the truth in the browser.
 */
@Injectable({ providedIn: 'root' })
export class PendingQuotes {
  private readonly api = inject(QuotesApi);
  private readonly countSignal = signal<number | null>(null);

  /** The count, or `null` before the first answer or when it could not be read. */
  readonly count = this.countSignal.asReadonly();

  private readonly unreadSignal = signal(0);
  /** How many quotes have messages the supplier hasn't read. */
  readonly unread = this.unreadSignal.asReadonly();

  async refresh(): Promise<void> {
    try {
      const [waiting, unread] = await Promise.all([
        this.api.listQuotes({ status: 'PENDING', page: 0, size: 1 }),
        this.api.listQuotes({ unread: true, page: 0, size: 1 }),
      ]);
      this.countSignal.set(waiting.totalItems);
      this.unreadSignal.set(unread.totalItems);
    } catch {
      // The badge is a hint: leave the last known count rather than show an error in the menu.
    }
  }
}
