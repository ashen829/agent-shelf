import { Component, computed, inject } from '@angular/core';
import { Router, RouterOutlet } from '@angular/router';
import { Basket } from '../../../core/buyer/basket';
import { BuyerStore } from '../../../core/buyer/buyer-store';
import { TermsNotice } from '../../../shared/terms-notice/terms-notice';
import { TopBar } from '../../../shared/top-bar/top-bar';

/** A buyer's own area. */
@Component({
  selector: 'app-buyer-shell',
  imports: [RouterOutlet, TermsNotice, TopBar],
  template: `
    <app-top-bar area="Buyer" [pages]="pages()" [email]="buyer()?.email" (logout)="logout()" />
    <main class="app-area-page">
      <app-terms-notice
        name="buyer terms"
        [terms]="buyer()?.termsToAccept"
        [accept]="acceptTerms"
      />
      <router-outlet />
    </main>
  `,
})
export class BuyerShell {
  private readonly store = inject(BuyerStore);
  private readonly router = inject(Router);

  protected readonly buyer = this.store.buyer;
  private readonly basket = inject(Basket);
  protected readonly pages = computed(() => [
    { path: '/buyer/search', label: 'Search' },
    {
      path: '/buyer/request',
      label: this.basket.count() ? `Request (${this.basket.count()})` : 'Request',
    },
    { path: '/buyer/quotes', label: 'Quotes' },
    { path: '/buyer/account', label: 'Account' },
  ]);

  protected readonly acceptTerms = (version: string) => this.store.acceptTerms(version);

  protected async logout(): Promise<void> {
    this.basket.clear();
    try {
      await this.store.logout();
    } finally {
      await this.router.navigateByUrl('/buyer/login');
    }
  }
}
