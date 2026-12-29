import { Component, computed, effect, inject, linkedSignal, resource, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { ActivatedRoute, Params, Router, RouterLink } from '@angular/router';
import { ShopApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { SiteInfo } from '../../../core/site/site-info';
import { PRICE_PATTERN } from '../../../shared/money';
import { CompareBar } from '../../../shared/compare-bar/compare-bar';
import { branchOf, categoryTree } from '../../../shared/category-tree';
import { detailChips } from '../../../shared/detail-filters/chosen-details';
import { DetailFilters } from '../../../shared/detail-filters/detail-filters';
import { ProductGrid } from '../../../shared/product-grid/product-grid';
import { lateMeta } from '../../../core/site/page-meta';

/** The server answers at most this many pages, so catalogs are harder to copy. */
const MAX_PAGES = 10;
const SHOWN_CATEGORIES = 12;

const SORTS = {
  best: { label: 'Best match', order: 'BEST_MATCH' },
  low: { label: 'Price: low to high', order: 'PRICE_LOW' },
  high: { label: 'Price: high to low', order: 'PRICE_HIGH' },
  newest: { label: 'Newest', order: 'NEWEST' },
} as const;
type Sort = keyof typeof SORTS;

/** Every filter as it is in the address, so back, refresh and shared links keep it. */
interface Filters {
  q: string;
  category: string;
  supplier: string;
  city: string;
  min: string;
  max: string;
  currency: string;
  stock: boolean;
  /** By product details, like `size:25` (ADR 0039). */
  details: string[];
  sort: Sort;
  page: number;
}

/** The shop's products with filters. */
@Component({
  selector: 'app-shop-search',
  imports: [
    CompareBar,
    DetailFilters,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSelectModule,
    ProductGrid,
    RouterLink,
  ],
  templateUrl: './shop-search.html',
  styleUrl: './shop-search.scss',
})
export class ShopSearch {
  private readonly api = inject(ShopApi);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly query = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });
  protected readonly site = inject(SiteInfo).site;

  protected readonly options = resource({ loader: () => this.api.getShopOptions() });
  protected readonly currencies = computed(() =>
    this.options.hasValue() ? this.options.value().currencies : [],
  );

  protected readonly filters = computed<Filters>(() => {
    const q = this.query();
    const text = (name: string) => q.get(name)?.trim() ?? '';
    const sort = text('sort');
    return {
      q: text('q'),
      category: text('category'),
      supplier: text('supplier'),
      city: text('city'),
      min: text('min'),
      max: text('max'),
      currency: text('currency'),
      stock: q.get('stock') === '1',
      // Fields belong to a category.
      details: text('category') ? q.getAll('f') : [],
      sort: sort in SORTS ? (sort as Sort) : 'best',
      page: Math.min(MAX_PAGES - 1, Math.max(0, Math.trunc(Number(q.get('page'))) || 0)),
    };
  });
  /** The currency that prices are compared in. */
  protected readonly currency = computed(() => this.filters().currency || this.currencies()[0]);

  protected readonly products = resource({
    params: () => {
      const f = this.filters();
      const comparesPrices = !!(f.min || f.max) || f.sort === 'low' || f.sort === 'high';
      const currency = comparesPrices ? this.currency() : undefined;
      if (comparesPrices && !currency && this.options.isLoading()) {
        return undefined;
      }
      // Nobody shows prices: there is nothing to compare.
      const priced = comparesPrices && !!currency;
      return {
        q: f.q || undefined,
        category: f.category || undefined,
        supplierId: f.supplier || undefined,
        city: f.city || undefined,
        minPrice: priced ? f.min || undefined : undefined,
        maxPrice: priced ? f.max || undefined : undefined,
        currency,
        inStock: f.stock || undefined,
        f: f.details.length ? f.details : undefined,
        sort: comparesPrices && !priced ? undefined : SORTS[f.sort].order,
        page: f.page || undefined,
      };
    },
    loader: ({ params }) => this.api.searchShop(params),
  });
  /** The results before, until new ones arrive: the page doesn't jump at every filter. */
  protected readonly page = linkedSignal<
    ReturnType<typeof this.found>,
    ReturnType<typeof this.found>
  >({
    source: () => this.found(),
    computation: (now, before) => now ?? (this.products.error() ? undefined : before?.value),
  });
  protected readonly error = computed(() => {
    const error = this.products.error();
    return error ? toProblem(error).detail : null;
  });

  protected readonly heading = computed(() => {
    const f = this.filters();
    return f.q ? `Results for “${f.q}”` : f.category || 'All products';
  });
  protected readonly supplierName = computed(
    () => this.page()?.items[0]?.supplier.name ?? 'One supplier',
  );
  private readonly tree = computed(() =>
    categoryTree(this.options.hasValue() ? this.options.value().categories : []),
  );
  /** The chosen category with the one above it and those next to it. */
  protected readonly branch = computed(() => {
    const category = this.filters().category;
    return category ? branchOf(this.tree(), category) : undefined;
  });
  /** The chosen branch, if it has several categories; otherwise the largest ones. */
  protected readonly categories = computed(() => {
    const branch = this.branch();
    return branch?.below.length
      ? [branch.top, ...branch.below]
      : this.tree()
          .map((b) => b.top)
          .sort((a, b) => b.products - a.products)
          .slice(0, SHOWN_CATEGORIES);
  });
  /** The category above the chosen one. */
  protected readonly above = computed(() => {
    const top = this.branch()?.top.name;
    return top && top.toLowerCase() !== this.filters().category.toLowerCase() ? top : null;
  });

  private readonly offered = resource({
    params: () => {
      const { category, supplier } = this.filters();
      return category ? { category, supplierId: supplier || undefined } : undefined;
    },
    loader: ({ params }) => this.api.getShopFilters(params),
  });
  /** None when they didn't load: the search works without them. */
  protected readonly details = computed(() =>
    this.offered.hasValue() ? this.offered.value().items : [],
  );
  protected readonly cities = computed(() =>
    this.options.hasValue() ? this.options.value().cities : [],
  );
  protected readonly sorts = computed(() =>
    (Object.keys(SORTS) as Sort[])
      .filter((key) => this.currencies().length > 0 || (key !== 'low' && key !== 'high'))
      .map((key) => ({ key, label: SORTS[key].label })),
  );
  /** What narrows the results, each with a way to take it off. */
  protected readonly active = computed(() => {
    const f = this.filters();
    const chips: { label: string; without: Params }[] = [];
    const add = (on: unknown, label: string, without: Params) => {
      if (on) chips.push({ label, without });
    };
    add(f.category, f.category, { category: null, f: null });
    for (const { label, without } of detailChips(this.details(), f.details)) {
      add(true, label, { f: without });
    }
    add(f.supplier, this.supplierName(), { supplier: null });
    add(f.city, f.city, { city: null });
    add(
      f.min || f.max,
      `${this.currency() ?? ''} ${f.min || '0'}${f.max ? ` to ${f.max}` : ' or more'}`.trim(),
      { min: null, max: null, currency: null },
    );
    add(f.stock, 'In stock', { stock: null });
    return chips;
  });

  protected readonly filtersOpen = signal(false);
  protected readonly priceError = signal<string | null>(null);

  constructor() {
    const meta = lateMeta();
    effect(() => {
      const found = this.page();
      const about = this.filters().category || this.filters().q;
      meta(
        this.heading(),
        `Wholesale products${about ? `: ${about}` : ''}. Compare checked suppliers on AgentShelf and ask for quotes. No payment on the site.`,
        !found || found.totalItems > 0,
      );
    });
  }

  private found() {
    return this.products.hasValue() ? this.products.value() : undefined;
  }

  protected reachable(total: number, size: number): number {
    return Math.min(total, MAX_PAGES * size);
  }

  /** Changes filters and starts at the first page again. */
  protected change(queryParams: Params): void {
    this.go({ page: null, ...queryParams });
  }

  protected changePrice(min: string, max: string, currency?: string): void {
    const prices = [min.trim(), max.trim()];
    if (prices.some((p) => p && (!PRICE_PATTERN.test(p) || Number(p) === 0))) {
      this.priceError.set('Enter prices like 12.50.');
      return;
    }
    if (prices[0] && prices[1] && Number(prices[0]) > Number(prices[1])) {
      this.priceError.set('The lowest price is above the highest.');
      return;
    }
    this.priceError.set(null);
    this.change({
      min: prices[0] || null,
      max: prices[1] || null,
      currency: prices[0] || prices[1] ? (currency ?? null) : null,
    });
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
