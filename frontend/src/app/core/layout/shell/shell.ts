import { BreakpointObserver } from '@angular/cdk/layout';
import { Component, computed, DestroyRef, inject } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatMenuModule } from '@angular/material/menu';
import { MatSidenavModule } from '@angular/material/sidenav';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { Brand } from '../../../shared/brand/brand';
import { TermsNotice } from '../../../shared/terms-notice/terms-notice';
import { AuthStore } from '../../auth/auth-store';
import { MarketplaceFeature } from '../../marketplace/marketplace-feature';
import { PendingQuotes } from '../../quotes/pending-quotes';

interface NavItem {
  label: string;
  path: string;

  /** Shows how many quotes wait for an answer. */
  pendingBadge?: boolean;
  /** Only while the marketplace is switched on. */
  marketplace?: boolean;
}

interface NavGroup {
  /** No heading for the first group (the dashboard on its own). */
  heading?: string;
  items: NavItem[];
}

/** Below this width the navigation slides over the content instead of sitting beside it. */
export const COMPACT_QUERY = '(max-width: 959.98px)';

/** Signed-in layout: top bar with the account menu, grouped side navigation, and the page. */
@Component({
  selector: 'app-shell',
  imports: [
    Brand,
    MatButtonModule,
    MatMenuModule,
    MatSidenavModule,
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    TermsNotice,
  ],
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
})
export class Shell {
  private readonly store = inject(AuthStore);
  private readonly router = inject(Router);
  protected readonly pending = inject(PendingQuotes);
  private readonly marketplace = inject(MarketplaceFeature);

  protected readonly account = this.store.account;
  /** Keep in step with --app-topbar-height: the phone menu opens below the top bar. */
  protected readonly topbarHeight = 56;
  protected readonly compact = toSignal(
    inject(BreakpointObserver)
      .observe(COMPACT_QUERY)
      .pipe(map((state) => state.matches)),
    { initialValue: false },
  );

  private readonly allGroups: readonly NavGroup[] = [
    { items: [{ label: 'Dashboard', path: '/dashboard' }] },
    {
      heading: 'Products',
      items: [
        { label: 'Catalog', path: '/catalog' },
        { label: 'Categories', path: '/categories' },
        { label: 'AI suggestions', path: '/suggestions' },
        { label: 'Rules', path: '/rules' },
      ],
    },
    {
      heading: 'Buyers',
      items: [
        { label: 'Quotes', path: '/quotes', pendingBadge: true },
        { label: 'Insights', path: '/insights' },
        { label: 'Agent access', path: '/agent-access' },
        { label: 'Marketplace', path: '/marketplace', marketplace: true },
      ],
    },
  ];
  /** What the badge and the dot at "Quotes" mean, in words. */
  protected readonly waiting = computed(() => {
    const count = this.pending.count() ?? 0;
    const unread = this.pending.unread();
    return [
      count && `${count === 1 ? '1 quote waits' : `${count} quotes wait`} for your answer`,
      unread && `${unread === 1 ? '1 quote has' : `${unread} quotes have`} new messages`,
    ]
      .filter(Boolean)
      .join(', ');
  });
  protected readonly groups = computed(() =>
    this.allGroups.map((group) => ({
      ...group,
      items: group.items.filter((item) => !item.marketplace || this.marketplace.enabled()),
    })),
  );

  constructor() {
    void this.pending.refresh();
    void this.marketplace.refresh();
    this.router.events
      .pipe(
        filter((e) => e instanceof NavigationEnd),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe(() => void this.pending.refresh());
  }

  protected readonly acceptTerms = (version: string) => this.store.acceptTerms(version);

  protected async logout(): Promise<void> {
    await this.store.logout();
    await this.router.navigateByUrl('/login');
  }
}
