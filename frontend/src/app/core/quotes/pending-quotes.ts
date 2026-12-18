import { Injectable, inject, signal } from '@angular/core';
import { QuotesApi } from '../../api/generated/services';

/**
 * How many quotes wait for the supplier's answer, for the navigation and the dashboard. Read from
 * the server (one count query) on each page change, never kept as the truth in the browser.
 */
@Injectable({ providedIn: 'root' })
export class PendingQuotes {
  private readonly api = inject(QuotesApi);
  private readonly countSignal = signal<number | null>(null);

  /** The count, or `null` before the first answer or when it could not be read. */
  readonly count = this.countSignal.asReadonly();

  async refresh(): Promise<void> {
    try {
      const page = await this.api.listQuotes({ status: 'PENDING', page: 0, size: 1 });
      this.countSignal.set(page.totalItems);
    } catch {
      // The badge is a hint: leave the last known count rather than show an error in the menu.
    }
  }
}
