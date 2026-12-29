import { Component, computed, inject } from '@angular/core';
import { Router, RouterOutlet } from '@angular/router';
import { Comparison } from '../../../core/compare/comparison';
import { Basket } from '../../../core/buyer/basket';
import { BuyerStore } from '../../../core/buyer/buyer-store';
import { SiteInfo } from '../../../core/site/site-info';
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
  protected readonly basket = inject(Basket);
  private readonly comparison = inject(Comparison);
  private readonly site = inject(SiteInfo).site;
  protected readonly pages = computed(() => [
    { path: '/buyer/search', label: 'Search' },
    ...(this.site()?.chatOpen ? [{ path: '/buyer/chat', label: 'Chat' }] : []),
    {
      path: '/buyer/request',
      label: this.basket.count() ? `Request (${this.basket.count()})` : 'Request',
    },
    { path: '/buyer/saved', label: 'Saved' },
    { path: '/buyer/quotes', label: 'Quotes' },
    { path: '/buyer/account', label: 'Account' },
  ]);

  constructor() {
    void inject(SiteInfo).load();
  }

  protected readonly acceptTerms = (version: string) => this.store.acceptTerms(version);

  protected async logout(): Promise<void> {
    this.basket.clear();
    this.comparison.clear();
    try {
      await this.store.logout();
    } finally {
      await this.router.navigateByUrl('/buyer/login');
    }
  }
}
