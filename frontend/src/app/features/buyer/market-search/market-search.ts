import { Component, computed, inject, linkedSignal, resource, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatAutocompleteTrigger } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { ActivatedRoute, Params, Router, RouterLink } from '@angular/router';
import { BuyerMarketplaceApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { SiteInfo } from '../../../core/site/site-info';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { ProductGrid } from '../../../shared/product-grid/product-grid';
import { SearchSuggestions } from '../../../shared/search-suggestions/search-suggestions';

/** The server answers at most this many pages, so catalogs are harder to copy. */
const MAX_PAGES = 10;

/**
 * Products of every listed supplier. The search is in the URL, so back and refresh keep it, and it
 * runs when it is sent, not on every letter: each one counts against the buyer's limit. Suggestions
 * are counted on their own.
 */
@Component({
  selector: 'app-market-search',
  imports: [
    MatAutocompleteTrigger,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSelectModule,
    PageHeader,
    Panel,
    ProductGrid,
    RouterLink,
    SearchSuggestions,
  ],
  templateUrl: './market-search.html',
  styleUrl: './market-search.scss',
})
export class MarketSearch {
  private readonly api = inject(BuyerMarketplaceApi);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly suggestions = viewChild.required(SearchSuggestions);
  private readonly trigger = viewChild.required(MatAutocompleteTrigger);
  protected readonly suggest = (q: string) =>
    this.api.suggestInMarketplace({ q, supplierId: this.supplier() || undefined });
  protected readonly site = inject(SiteInfo).site;
  private readonly query = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });

  protected readonly q = computed(() => this.query().get('q') ?? '');
  protected readonly category = computed(() => this.query().get('category') ?? '');
  protected readonly supplier = computed(() => this.query().get('supplier') ?? '');
  protected readonly pageIndex = computed(() =>
    Math.min(MAX_PAGES - 1, Math.max(0, Math.trunc(Number(this.query().get('page'))) || 0)),
  );
  protected readonly searched = computed(() => !!(this.q() || this.category()));
  /** Chosen in the form, but not searched for yet. */
  protected readonly chosen = linkedSignal(() => this.category());

  protected readonly products = resource({
    params: () =>
      this.searched()
        ? {
            q: this.q() || undefined,
            category: this.category() || undefined,
            supplierId: this.supplier() || undefined,
            page: this.pageIndex(),
          }
        : undefined,
    loader: ({ params }) => this.api.searchMarketplace(params),
  });
  protected readonly categories = resource({
    loader: () => this.api.listMarketplaceCategories(),
  });
  protected readonly error = computed(() => {
    const error = this.products.error();
    return error ? toProblem(error).detail : null;
  });
  /** Only one supplier is searched: its name, once a result tells it. */
  protected readonly supplierName = computed(() =>
    this.products.hasValue() ? this.products.value().items[0]?.supplier?.name : undefined,
  );

  protected reachable(total: number, size: number): number {
    return Math.min(total, MAX_PAGES * size);
  }

  protected search(text: string): void {
    this.suggestions().clear();
    this.trigger().closePanel();
    this.go({ q: text.trim() || null, category: this.chosen() || null, page: null });
  }

  /** A suggested name, from any category: a chosen one could hide it. */
  protected find(name: string): void {
    this.go({ q: name, category: null, page: null });
    this.chosen.set('');
  }

  /** A suggested category: everything in it, without the letters that led there. */
  protected look(category: string): void {
    this.go({ q: null, category, page: null });
    this.chosen.set(category);
  }

  protected everySupplier(): void {
    this.go({ supplier: null, page: null });
  }

  protected changePage(event: PageEvent): void {
    this.go({ page: event.pageIndex || null });
  }

  private go(queryParams: Params): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams,
      queryParamsHandling: 'merge',
    });
  }
}
