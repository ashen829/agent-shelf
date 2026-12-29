import { DOCUMENT } from '@angular/common';
import { afterNextRender, Component, computed, inject, viewChild } from '@angular/core';
import { toSignal, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatAutocompleteTrigger } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import {
  IsActiveMatchOptions,
  NavigationEnd,
  Params,
  Router,
  RouterLink,
  RouterLinkActive,
  RouterOutlet,
} from '@angular/router';
import { filter, map } from 'rxjs';
import { ShopApi } from '../../../api/generated/services';
import { SiteInfo } from '../../../core/site/site-info';
import { Brand } from '../../../shared/brand/brand';
import { SearchSuggestions } from '../../../shared/search-suggestions/search-suggestions';

/** The public website's header and footer (ADR 0031), with the shop's search (ADR 0035). */
@Component({
  selector: 'app-website-shell',
  imports: [
    Brand,
    MatAutocompleteTrigger,
    MatButtonModule,
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    SearchSuggestions,
  ],
  templateUrl: './website-shell.html',
  styleUrl: './website-shell.scss',
})
export class WebsiteShell {
  private readonly info = inject(SiteInfo);
  private readonly router = inject(Router);
  private readonly api = inject(ShopApi);
  private readonly suggestions = viewChild(SearchSuggestions);
  private readonly trigger = viewChild(MatAutocompleteTrigger);
  protected readonly suggest = (q: string) => this.api.suggestInShop({ q });
  private readonly window = inject(DOCUMENT).defaultView;
  protected readonly site = this.info.site;
  /** Open until the server says otherwise, because the pages are built without asking it. */
  protected readonly shop = computed(() => this.site()?.shopOpen !== false);
  protected readonly pages = computed(() => [
    ...(this.shop()
      ? [
          { path: '/shop', label: 'All products' },
          { path: '/shop/categories', label: 'Categories' },
          { path: '/shop/suppliers', label: 'Suppliers' },
        ]
      : []),
    ...(this.site()?.chatForVisitors ? [{ path: '/chat', label: 'Chat' }] : []),
    { path: '/for-buyers', label: 'For buyers' },
    { path: '/for-suppliers', label: 'For suppliers' },
  ]);
  protected readonly exact: IsActiveMatchOptions = {
    paths: 'exact',
    queryParams: 'ignored',
    fragment: 'ignored',
    matrixParams: 'ignored',
  };

  private readonly url = toSignal(
    this.router.events.pipe(
      filter((e) => e instanceof NavigationEnd),
      map((e) => e.urlAfterRedirects),
    ),
    { initialValue: this.router.url },
  );
  /** What the results on the screen were searched with. */
  protected readonly words = computed(() => {
    const tree = this.router.parseUrl(this.url());
    const q: unknown = tree.queryParams['q'];
    return this.url().startsWith('/shop?') && typeof q === 'string' ? q : '';
  });

  constructor() {
    // Only in the browser: the pages are built without a server to ask.
    afterNextRender(() => void this.info.load());
    // A new page starts at its top. Going back is left to the browser, which knows where one was.
    this.router.events
      .pipe(
        filter((e) => e instanceof NavigationEnd),
        takeUntilDestroyed(),
      )
      .subscribe((e) => {
        if (e.id > 1 && this.router.currentNavigation()?.trigger === 'imperative') {
          this.window?.scrollTo(0, 0);
        }
      });
  }

  protected search(event: Event, text: string): void {
    event.preventDefault();
    this.suggestions()?.clear();
    this.trigger()?.closePanel();
    this.find({ q: text.trim() || null });
  }

  protected find(queryParams: Params): void {
    void this.router.navigate(['/shop'], { queryParams });
  }
}
