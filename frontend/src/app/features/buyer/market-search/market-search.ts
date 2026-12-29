import {
  Component,
  computed,
  inject,
  linkedSignal,
  resource,
  signal,
  viewChild,
} from '@angular/core';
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
import { CompareBar } from '../../../shared/compare-bar/compare-bar';
import { categoryTree } from '../../../shared/category-tree';
import { detailChips } from '../../../shared/detail-filters/chosen-details';
import { DetailFilters } from '../../../shared/detail-filters/detail-filters';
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
    CompareBar,
    DetailFilters,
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
  /** By product details, like `size:25` (ADR 0039). Fields belong to a category. */
  protected readonly details = computed(() => (this.category() ? this.query().getAll('f') : []));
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
            f: this.details().length ? this.details() : undefined,
            page: this.pageIndex(),
          }
        : undefined,
    loader: ({ params }) => this.api.searchMarketplace(params),
  });
  protected readonly categories = resource({
    loader: () => this.api.listMarketplaceCategories(),
  });
  protected readonly tree = computed(() =>
    categoryTree(this.categories.hasValue() ? this.categories.value().items : []),
  );
  private readonly offeredFilters = resource({
    params: () =>
      this.category()
        ? { category: this.category(), supplierId: this.supplier() || undefined }
        : undefined,
    loader: ({ params }) => this.api.getMarketplaceFilters(params),
  });
  /** None when they didn't load: the search works without them. */
  protected readonly offered = computed(() =>
    this.offeredFilters.hasValue() ? this.offeredFilters.value().items : [],
  );
  protected readonly chips = computed(() => detailChips(this.offered(), this.details()));
  protected readonly filtersOpen = signal(false);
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
    const category = this.chosen() || null;
    this.go({
      q: text.trim() || null,
      category,
      page: null,
      ...(category === (this.category() || null) ? {} : { f: null }),
    });
  }

  /** A suggested name, from any category: a chosen one could hide it. */
  protected find(name: string): void {
    this.go({ q: name, category: null, f: null, page: null });
    this.chosen.set('');
  }

  /** A suggested category: everything in it, without the letters that led there. */
  protected look(category: string): void {
    this.go({ q: null, category, f: null, page: null });
    this.chosen.set(category);
  }

  protected narrow(details: string[]): void {
    this.go({ f: details, page: null });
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
