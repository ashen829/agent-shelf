import {
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  input,
  resource,
  signal,
  untracked,
} from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { PreviewResponse, TiersResponse } from '../../../api/generated/models';
import { ProductsApi, RulesApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { formatPrice, PRICE_PATTERN, trimZeros } from '../../../shared/money';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { StatusChip } from '../../../shared/status-chip/status-chip';

/** One editable row: both fields are text while the supplier types. */
export interface Row {
  key: number;
  minQuantity: string;
  unitPrice: string;
}

interface RowErrors {
  quantity: string | null;
  price: string | null;
}

/** The lowest price the supplier's maximum discount allows. */
export interface Floor {
  amount: string;
  percent: string;
  text: string;
}

/** Quantities always shown in the example table, plus each quantity price's own minimum. */
const EXAMPLE_QUANTITIES = [1, 10, 50, 100, 500];
const MAX_EXAMPLES = 12;
const MAX_TIERS = 10;
export const PREVIEW_DELAY_MS = 300;

/** A product's quantity prices: edit them and watch what buyers would pay, as the server works it out. */
@Component({
  selector: 'app-price-tiers',
  imports: [
    PageHeader,
    Panel,
    StatusChip,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    RouterLink,
  ],
  templateUrl: './price-tiers.html',
  styleUrl: './price-tiers.scss',
})
export class PriceTiers {
  /** Bound from the `:id` route parameter. */
  readonly id = input.required<string>();

  private readonly products = inject(ProductsApi);
  private readonly rules = inject(RulesApi);
  private readonly snackBar = inject(MatSnackBar);
  private nextKey = 1;
  private previewTimer: ReturnType<typeof setTimeout> | undefined;

  protected readonly maxTiers = MAX_TIERS;
  protected readonly formatPrice = formatPrice;

  protected readonly product = resource({
    params: () => ({ id: this.id() }),
    loader: ({ params }) => this.products.getProduct(params),
  });
  protected readonly saved = resource({
    params: () => ({ id: this.id() }),
    loader: ({ params }) => this.rules.getProductTiers(params),
  });

  /** The version loaded (null: nothing saved yet), sent back on save to detect lost updates. */
  private readonly loadedVersion = signal<number | null>(null);
  private readonly savedRows = signal<readonly Row[]>([]);
  protected readonly rows = signal<Row[]>([]);
  /** Rows complete and valid enough to ask the server about: they feed the example prices. */
  private readonly tried = signal<{ minQuantity: number; unitPrice: string }[]>([], {
    // The same rows again are not news: no new request to the server.
    equal: (a, b) => JSON.stringify(a) === JSON.stringify(b),
  });
  /** True once the server's rows are on screen, so the first examples use them, not an empty list. */
  private readonly shown = signal(false);
  protected readonly submitted = signal(false);
  protected readonly saving = signal(false);
  protected readonly stale = signal(false);
  protected readonly saveError = signal<string | null>(null);

  protected readonly basePrice = computed(() => {
    const price = this.saved.hasValue() ? this.saved.value().basePrice : null;
    return price ? formatPrice(price.amount, price.currency) : '';
  });

  protected readonly preview = resource({
    params: () => (this.shown() ? { id: this.id(), tiers: this.tried() } : undefined),
    loader: ({ params }): Promise<PreviewResponse> => {
      const quantities = new Set(EXAMPLE_QUANTITIES);
      params.tiers.forEach((t) => quantities.add(t.minQuantity));
      return this.rules.previewPrices({
        body: {
          productId: params.id,
          tiers: params.tiers.map((t) => ({ ...t })),
          quantities: [...quantities].sort((a, b) => a - b).slice(0, MAX_EXAMPLES),
        },
      });
    },
  });

  /** The floor the maximum discount sets (null: no maximum discount), as the server enforces it. */
  protected readonly floor = computed((): Floor | null => {
    const settings = this.saved.hasValue() ? this.saved.value() : null;
    const lowest = settings?.lowestAllowedPrice;
    return settings?.maxDiscountPercent && lowest
      ? {
          amount: lowest.amount,
          percent: settings.maxDiscountPercent,
          text: formatPrice(lowest.amount, lowest.currency),
        }
      : null;
  });
  protected readonly rowErrors = computed(() =>
    this.rows().map((row) => errorsOf(row, this.floor())),
  );
  protected readonly valid = computed(() =>
    this.rowErrors().every((e) => e.quantity === null && e.price === null),
  );
  protected readonly dirty = computed(
    () => JSON.stringify(strip(this.rows())) !== JSON.stringify(strip(this.savedRows())),
  );
  /** The server's reason why the tried quantity prices can't be used, if it gave one. */
  protected readonly previewProblem = computed(() => {
    const error = this.preview.error();
    return error instanceof HttpErrorResponse && error.status === 422
      ? toProblem(error).detail
      : null;
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.previewTimer));
    effect(() => {
      if (this.saved.hasValue()) {
        // Only a new answer from the server resets the rows, never the supplier's own edits.
        const tiers = this.saved.value();
        untracked(() => this.show(tiers));
      }
    });
  }

  protected addRow(): void {
    if (this.rows().length >= MAX_TIERS) {
      return;
    }
    this.rows.update((rows) => [...rows, { key: this.nextKey++, minQuantity: '', unitPrice: '' }]);
  }

  protected removeRow(key: number): void {
    this.rows.update((rows) => rows.filter((r) => r.key !== key));
    this.changed();
  }

  protected edit(key: number, field: 'minQuantity' | 'unitPrice', value: string): void {
    this.rows.update((rows) =>
      rows.map((r) => (r.key === key ? { ...r, [field]: value.trim() } : r)),
    );
    this.changed();
  }

  protected async save(): Promise<void> {
    this.submitted.set(true);
    if (this.saving() || !this.valid() || !this.saved.hasValue()) {
      return;
    }
    this.saving.set(true);
    this.saveError.set(null);
    try {
      const result = await this.rules.saveProductTiers({
        id: this.id(),
        body: { tiers: this.complete(), version: this.loadedVersion() },
      });
      this.show(result);
      this.snackBar.open('Saved the quantity prices.', undefined, { duration: 4000 });
    } catch (e) {
      if (e instanceof HttpErrorResponse && e.status === 409) {
        this.stale.set(true);
      } else {
        this.saveError.set(toProblem(e).detail);
      }
    } finally {
      this.saving.set(false);
    }
  }

  protected reload(): void {
    this.stale.set(false);
    this.saveError.set(null);
    this.saved.reload();
  }

  protected percentOff(unitPrice: string, base: string): string {
    const off = (1 - Number(unitPrice) / Number(base)) * 100;
    return off > 0 ? `${Math.round(off)}% off` : '';
  }

  /** Shows what the server has: the rows, the version and the example prices. */
  private show(tiers: TiersResponse): void {
    this.loadedVersion.set(tiers.version ?? null);
    const rows = tiers.tiers.map((t) => ({
      key: this.nextKey++,
      minQuantity: String(t.minQuantity),
      unitPrice: trimZeros(t.unitPrice.amount),
    }));
    this.rows.set(rows);
    this.savedRows.set(rows);
    this.stale.set(false);
    this.submitted.set(false);
    this.tried.set(this.complete());
    this.shown.set(true);
  }

  /** The rows as the API wants them, leaving out the ones not filled in properly yet. */
  private complete(): { minQuantity: number; unitPrice: string }[] {
    return this.rows()
      .filter((row) => {
        const e = errorsOf(row);
        return e.quantity === null && e.price === null;
      })
      .map((row) => ({ minQuantity: Number(row.minQuantity), unitPrice: row.unitPrice }));
  }

  /** After a pause in typing, asks the server what the quantity prices would mean. */
  private changed(): void {
    this.saveError.set(null);
    clearTimeout(this.previewTimer);
    this.previewTimer = setTimeout(() => this.tried.set(this.complete()), PREVIEW_DELAY_MS);
  }
}

/**
 * What is wrong with one row, the way the server would refuse it on save. A price deeper than the
 * maximum discount is refused too, so it is an error here, not only a note in the preview.
 */
export function errorsOf(row: Row, floor: Floor | null = null): RowErrors {
  let quantity: string | null = null;
  if (row.minQuantity === '') {
    quantity = 'Enter a quantity.';
  } else if (!/^\d+$/.test(row.minQuantity) || Number(row.minQuantity) < 2) {
    quantity = 'Use a whole number, 2 or more.';
  } else if (Number(row.minQuantity) > 10_000_000) {
    quantity = 'Use at most 10,000,000.';
  }
  let price: string | null = null;
  if (row.unitPrice === '') {
    price = 'Enter a price.';
  } else if (!PRICE_PATTERN.test(row.unitPrice)) {
    price = 'Use a price like 12.50, with at most 4 decimal places.';
  } else if (floor && Number(row.unitPrice) < Number(floor.amount)) {
    price = `Deeper than your ${floor.percent}% maximum discount. Use ${floor.text} or more.`;
  }
  return { quantity, price };
}

function strip(rows: readonly Row[]): { minQuantity: string; unitPrice: string }[] {
  return rows.map(({ minQuantity, unitPrice }) => ({ minQuantity, unitPrice }));
}
