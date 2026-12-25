import { Component, computed, DestroyRef, inject, resource, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Params, Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ListProducts$Params } from '../../../api/generated/fn/products/list-products';
import { ProductResponse } from '../../../api/generated/models';
import { CategoriesApi, PhotosApi, ProductsApi, RulesApi } from '../../../api/generated/services';
import { BulkPhotosData, BulkPhotosDialog } from '../bulk-photos/bulk-photos-dialog';
import {
  decodeFilters,
  encodeFilters,
  FieldFilters,
  filterableFields,
  filterCount,
} from '../field-values/field-filters';
import { FieldFiltersPanel } from '../field-values/field-filters-panel';
import { toProblem } from '../../../core/errors/problem';
import { ConfirmDialog, ConfirmDialogData } from '../../../shared/confirm-dialog/confirm-dialog';
import { AiSuggestionsCard } from '../ai-suggestions/ai-suggestions-card';
import { formatPrice } from '../../../shared/money';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { StatusChip } from '../../../shared/status-chip/status-chip';

type Status = 'ACTIVE' | 'ARCHIVED';
type Sort = NonNullable<ListProducts$Params['sort']>;
type Stock = NonNullable<ListProducts$Params['stock']>;

const SORTS: readonly { value: Sort; label: string }[] = [
  { value: 'NAME', label: 'Name A–Z' },
  { value: 'NAME_DESC', label: 'Name Z–A' },
  { value: 'SKU', label: 'SKU' },
  { value: 'PRICE', label: 'Price: low to high' },
  { value: 'PRICE_DESC', label: 'Price: high to low' },
  { value: 'UPDATED_DESC', label: 'Recently changed' },
];
const PAGE_SIZES = [20, 50, 100];

/** Wait this long after the last keystroke before searching. */
export const SEARCH_DELAY_MS = 300;

/**
 * The supplier's products: searched, filtered, sorted and paged. All of that lives in the URL,
 * so back, refresh and shared links show the same list.
 */
@Component({
  selector: 'app-product-list',
  imports: [
    PageHeader,
    Panel,
    StatusChip,
    AiSuggestionsCard,
    FieldFiltersPanel,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSelectModule,
    MatTableModule,
    RouterLink,
  ],
  templateUrl: './product-list.html',
  styleUrl: './product-list.scss',
})
export class ProductList {
  private readonly api = inject(ProductsApi);
  private readonly rules = inject(RulesApi);
  private readonly categoriesApi = inject(CategoriesApi);
  private readonly photosApi = inject(PhotosApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly query = toSignal(this.route.queryParamMap, { requireSync: true });
  private searchTimer: ReturnType<typeof setTimeout> | undefined;

  protected readonly sorts = SORTS;
  protected readonly status = computed<Status>(() =>
    this.query().get('status') === 'ARCHIVED' ? 'ARCHIVED' : 'ACTIVE',
  );
  protected readonly q = computed(() => this.query().get('q') ?? '');
  protected readonly category = computed(() => this.query().get('category') ?? '');
  protected readonly stock = computed<Stock | ''>(() => {
    const value = this.query().get('stock');
    return value === 'IN_STOCK' || value === 'OUT_OF_STOCK' ? value : '';
  });
  protected readonly sort = computed<Sort>(
    () => SORTS.find((s) => s.value === this.query().get('sort'))?.value ?? 'NAME',
  );
  protected readonly pageIndex = computed(() => Math.max(0, Number(this.query().get('page')) || 0));
  protected readonly pageSize = computed(() => {
    const size = Number(this.query().get('size'));
    return PAGE_SIZES.includes(size) ? size : 20;
  });
  /** Filters on the selected category's fields; they only apply with a category. */
  protected readonly fieldFilters = computed<FieldFilters>(() =>
    this.category() ? decodeFilters(this.query().get('filters')) : {},
  );
  protected readonly fieldFilterCount = computed(() => filterCount(this.fieldFilters()));
  protected readonly filtered = computed(
    () => !!(this.q() || this.category() || this.stock() || this.fieldFilterCount()),
  );
  /** Whether the field filters are open; they open by themselves when some apply. */
  protected readonly showFieldFilters = signal(false);
  protected readonly fieldFiltersOpen = computed(
    () => this.showFieldFilters() || this.fieldFilterCount() > 0,
  );
  /** What is in the search box right now (the URL follows after a short pause). */
  protected readonly searchText = signal(this.query().get('q') ?? '');
  protected readonly columns = computed(() => [
    ...(this.photosOn() ? ['photo'] : []),
    'sku',
    'name',
    'category',
    'price',
    'stockQty',
    'actions',
  ]);
  protected readonly formatPrice = formatPrice;

  protected readonly products = resource({
    params: () => ({
      status: this.status(),
      q: this.q() || undefined,
      category: this.category() || undefined,
      stock: this.stock() || undefined,
      sort: this.sort(),
      page: this.pageIndex(),
      size: this.pageSize(),
      filters: this.fieldFilterCount() > 0 ? this.fieldFilters() : undefined,
    }),
    loader: ({ params: { filters, ...list } }) =>
      // Field filters need the search endpoint: a URL can't type them well (ADR 0020).
      filters
        ? this.api.searchProducts({ body: { ...list, filters } })
        : this.api.listProducts(list),
  });

  /** The selected category's template, for its field filters. */
  protected readonly categoryTemplate = resource({
    params: () => this.category() || undefined,
    loader: async ({ params: name }) => {
      const page = await this.categoriesApi.listCategories({ size: 100 });
      const match = page.items.find((c) => c.name === name);
      return match ? this.categoriesApi.getCategory({ id: match.id }) : null;
    },
  });
  protected readonly filterFields = computed(() => {
    const template = this.categoryTemplate.hasValue() ? this.categoryTemplate.value() : null;
    return template ? filterableFields(template.fields) : [];
  });

  /** Which products on this page have quantity prices (a small marker next to the name). */
  private readonly tiered = resource({
    params: () => {
      const items = this.products.hasValue() ? this.products.value().items : [];
      return items.length > 0 ? { productIds: items.map((p) => p.id) } : undefined;
    },
    loader: ({ params }) => this.rules.listProductsWithTiers(params),
  });
  protected readonly hasTiers = computed(
    () => new Set(this.tiered.hasValue() ? this.tiered.value().productIds : []),
  );

  /** Whether photos are switched on: the photo column and bulk upload show only then. */
  protected readonly photoSettings = resource({
    loader: () => this.photosApi.getPhotoSettings(),
  });
  protected readonly photosOn = computed(
    () => this.photoSettings.hasValue() && this.photoSettings.value().enabled,
  );

  /** The first photo of each product on this page. */
  private readonly coverList = resource({
    params: () => {
      const items = this.products.hasValue() ? this.products.value().items : [];
      return this.photosOn() && items.length > 0
        ? { productIds: items.map((p) => p.id) }
        : undefined;
    },
    loader: ({ params }) => this.photosApi.listCovers(params),
  });
  protected readonly covers = computed(
    () =>
      new Map(
        (this.coverList.hasValue() ? this.coverList.value().items : []).map((c) => [
          c.productId,
          c.thumbnailUrl,
        ]),
      ),
  );

  protected readonly categories = resource({
    loader: () => this.api.listProductCategories({ size: 500 }),
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.searchTimer));
  }

  protected async addPhotosBySku(): Promise<void> {
    const settings = this.photoSettings.value();
    if (!settings) {
      return;
    }
    const added = await firstValueFrom(
      this.dialog
        .open<BulkPhotosDialog, BulkPhotosData, boolean>(BulkPhotosDialog, {
          data: { maxFileBytes: settings.maxFileBytes },
          width: '640px',
          maxWidth: 'calc(100vw - 32px)',
        })
        .afterClosed(),
    );
    if (added) {
      this.coverList.reload();
    }
  }

  protected onSearchInput(value: string): void {
    this.searchText.set(value);
    clearTimeout(this.searchTimer);
    this.searchTimer = setTimeout(
      () => this.update({ q: value.trim() || null, page: null }),
      SEARCH_DELAY_MS,
    );
  }

  protected showStatus(status: Status): void {
    this.update({ status: status === 'ARCHIVED' ? status : null, page: null });
  }

  protected filterCategory(category: string): void {
    // Field filters belong to one category's template: a new category starts without them.
    this.showFieldFilters.set(false);
    this.update({ category: category || null, filters: null, page: null });
  }

  protected toggleFieldFilters(): void {
    this.showFieldFilters.set(!this.fieldFiltersOpen());
  }

  protected applyFieldFilters(filters: FieldFilters): void {
    this.update({ filters: encodeFilters(filters), page: null });
  }

  protected filterStock(stock: Stock | ''): void {
    this.update({ stock: stock || null, page: null });
  }

  protected sortBy(sort: Sort): void {
    this.update({ sort: sort === 'NAME' ? null : sort, page: null });
  }

  protected changePage(event: PageEvent): void {
    this.update({
      page: event.pageIndex || null,
      size: event.pageSize === 20 ? null : event.pageSize,
    });
  }

  protected clearFilters(): void {
    clearTimeout(this.searchTimer);
    this.searchText.set('');
    this.showFieldFilters.set(false);
    this.update({ q: null, category: null, stock: null, filters: null, page: null });
  }

  /** Changes the URL; the list follows. Null removes a parameter. */
  private update(params: Params): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: params,
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }

  protected errorMessage(): string {
    return toProblem(this.products.error()).detail;
  }

  protected async archive(product: ProductResponse): Promise<void> {
    const confirmed = await firstValueFrom(
      this.dialog
        .open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
          data: {
            title: `Archive ${product.sku}?`,
            message:
              'AI agents will stop seeing it. It stays in your history and you can restore it later.',
            confirm: 'Archive',
          },
        })
        .afterClosed(),
    );
    if (!confirmed) {
      return;
    }
    await this.run(() => this.api.archiveProduct({ id: product.id }), `Archived ${product.sku}.`);
  }

  protected async restore(product: ProductResponse): Promise<void> {
    await this.run(() => this.api.restoreProduct({ id: product.id }), `Restored ${product.sku}.`);
  }

  private async run(action: () => Promise<unknown>, success: string): Promise<void> {
    try {
      await action();
      this.snackBar.open(success, undefined, { duration: 4000 });
    } catch (e) {
      this.snackBar.open(toProblem(e).detail, 'Close');
    }
    this.products.reload();
  }
}
