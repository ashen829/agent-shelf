import { inject, Injectable, signal } from '@angular/core';
import { ListingApi } from '../../api/generated/services';

/**
 * Whether the marketplace is switched on, so the menu only offers what exists. The server decides
 * and checks again on every change.
 */
@Injectable({ providedIn: 'root' })
export class MarketplaceFeature {
  private readonly api = inject(ListingApi);
  private readonly enabledSignal = signal(false);

  readonly enabled = this.enabledSignal.asReadonly();

  async refresh(): Promise<void> {
    try {
      this.enabledSignal.set((await this.api.getListing()).enabled);
    } catch {
      // Only the menu entry depends on it: leave the last known answer.
    }
  }
}
