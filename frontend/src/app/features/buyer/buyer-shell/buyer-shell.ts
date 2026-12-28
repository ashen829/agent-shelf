import { Component, inject } from '@angular/core';
import { Router, RouterOutlet } from '@angular/router';
import { BuyerStore } from '../../../core/buyer/buyer-store';
import { TopBar } from '../../../shared/top-bar/top-bar';

/** A buyer's own area. */
@Component({
  selector: 'app-buyer-shell',
  imports: [RouterOutlet, TopBar],
  template: `
    <app-top-bar area="Buyer" [pages]="pages" [email]="buyer()?.email" (logout)="logout()" />
    <main class="app-area-page"><router-outlet /></main>
  `,
})
export class BuyerShell {
  private readonly store = inject(BuyerStore);
  private readonly router = inject(Router);

  protected readonly buyer = this.store.buyer;
  protected readonly pages = [{ path: '/buyer/account', label: 'Account' }];

  protected async logout(): Promise<void> {
    try {
      await this.store.logout();
    } finally {
      await this.router.navigateByUrl('/buyer/login');
    }
  }
}
