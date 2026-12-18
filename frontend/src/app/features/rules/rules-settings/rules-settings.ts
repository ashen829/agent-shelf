import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  resource,
  signal,
  untracked,
} from '@angular/core';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatChipInputEvent, MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import {
  OrderPreviewResponse,
  ProductResponse,
  SettingsResponse,
} from '../../../api/generated/models';
import { ProductsApi, RulesApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { formatPrice, PRICE_PATTERN, trimZeros } from '../../../shared/money';

const PERCENT_PATTERN = /^\d{1,2}(\.\d{1,2})?$/;
export const SEARCH_DELAY_MS = 300;

/** What the form holds while the supplier types: text, checked before it is sent. */
interface Draft {
  minimumOrder: string;
  maxDiscountPercent: string;
  quoteExpiryDays: string;
  deliveryAreas: string[];
}

/** The supplier's order rules, and a box to try an order against the saved ones. */
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';

@Component({
  selector: 'app-rules-settings',
  imports: [
    PageHeader,
    Panel,
    MatAutocompleteModule,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
  ],
  templateUrl: './rules-settings.html',
  styleUrl: './rules-settings.scss',
})
export class RulesSettings {
  private readonly rules = inject(RulesApi);
  private readonly products = inject(ProductsApi);
  private readonly snackBar = inject(MatSnackBar);
  private searchTimer: ReturnType<typeof setTimeout> | undefined;

  protected readonly formatPrice = formatPrice;

  protected readonly settings = resource({ loader: () => this.rules.getRuleSettings() });

  private readonly loadedVersion = signal<number | null>(null);
  private readonly saved = signal<Draft | null>(null);
  protected readonly draft = signal<Draft>({
    minimumOrder: '',
    maxDiscountPercent: '',
    quoteExpiryDays: '7',
    deliveryAreas: [],
  });
  protected readonly saving = signal(false);
  protected readonly stale = signal(false);
  protected readonly saveError = signal<string | null>(null);

  protected readonly errors = computed(() => errorsOf(this.draft()));
  protected readonly valid = computed(() => Object.values(this.errors()).every((e) => e === null));
  protected readonly dirty = computed(
    () => JSON.stringify(this.draft()) !== JSON.stringify(this.saved()),
  );

  // Try an order.
  protected readonly productQuery = signal('');
  private readonly searched = signal('');
  protected readonly chosen = signal<ProductResponse | null>(null);
  protected readonly quantity = signal('1');
  protected readonly area = signal('');
  protected readonly checking = signal(false);
  protected readonly checkError = signal<string | null>(null);
  protected readonly result = signal<OrderPreviewResponse | null>(null);
  protected readonly matches = resource({
    params: () => (this.searched() ? { q: this.searched(), size: 8 } : undefined),
    loader: ({ params }) => this.products.listProducts(params),
  });
  protected readonly canCheck = computed(
    () => this.chosen() !== null && /^\d+$/.test(this.quantity()) && Number(this.quantity()) >= 1,
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.searchTimer));
    effect(() => {
      if (this.settings.hasValue()) {
        const loaded = this.settings.value();
        untracked(() => this.show(loaded));
      }
    });
  }

  protected setField(
    field: 'minimumOrder' | 'maxDiscountPercent' | 'quoteExpiryDays',
    value: string,
  ): void {
    this.draft.update((d) => ({ ...d, [field]: value.trim() }));
    this.saveError.set(null);
  }

  protected addArea(event: MatChipInputEvent): void {
    const name = event.value.trim().replace(/\s+/g, ' ');
    if (name && !this.draft().deliveryAreas.some((a) => a.toLowerCase() === name.toLowerCase())) {
      this.draft.update((d) => ({ ...d, deliveryAreas: [...d.deliveryAreas, name] }));
    }
    event.chipInput.clear();
  }

  protected removeArea(name: string): void {
    this.draft.update((d) => ({ ...d, deliveryAreas: d.deliveryAreas.filter((a) => a !== name) }));
  }

  protected async save(): Promise<void> {
    if (this.saving() || !this.valid()) {
      return;
    }
    const d = this.draft();
    this.saving.set(true);
    this.saveError.set(null);
    try {
      const result = await this.rules.saveRuleSettings({
        body: {
          minimumOrder: d.minimumOrder || null,
          maxDiscountPercent: d.maxDiscountPercent || null,
          quoteExpiryDays: Number(d.quoteExpiryDays),
          deliveryAreas: d.deliveryAreas,
          version: this.loadedVersion(),
        },
      });
      this.settings.set(result);
      this.show(result);
      this.result.set(null);
      this.snackBar.open('Saved the rules.', undefined, { duration: 4000 });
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
    this.settings.reload();
  }

  protected searchProducts(text: string): void {
    this.productQuery.set(text);
    this.chosen.set(null);
    clearTimeout(this.searchTimer);
    this.searchTimer = setTimeout(() => this.searched.set(text.trim()), SEARCH_DELAY_MS);
  }

  protected choose(product: ProductResponse): void {
    this.chosen.set(product);
    this.productQuery.set(`${product.sku} ${product.name}`);
    this.result.set(null);
  }

  protected async check(): Promise<void> {
    const product = this.chosen();
    if (!product || !this.canCheck() || this.checking()) {
      return;
    }
    this.checking.set(true);
    this.checkError.set(null);
    try {
      this.result.set(
        await this.rules.previewOrder({
          body: {
            lines: [{ productId: product.id, quantity: Number(this.quantity()) }],
            deliveryArea: this.area().trim() || null,
          },
        }),
      );
    } catch (e) {
      this.result.set(null);
      this.checkError.set(toProblem(e).detail);
    } finally {
      this.checking.set(false);
    }
  }

  protected expiry(iso: string): string {
    return new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' }).format(
      new Date(iso),
    );
  }

  private show(settings: SettingsResponse): void {
    const loaded: Draft = {
      minimumOrder: settings.minimumOrder ? trimZeros(settings.minimumOrder.amount) : '',
      maxDiscountPercent: settings.maxDiscountPercent ?? '',
      quoteExpiryDays: String(settings.quoteExpiryDays),
      deliveryAreas: [...settings.deliveryAreas],
    };
    this.loadedVersion.set(settings.version ?? null);
    this.draft.set(loaded);
    this.saved.set(loaded);
    this.stale.set(false);
  }
}

function errorsOf(d: Draft): {
  minimumOrder: string | null;
  maxDiscountPercent: string | null;
  quoteExpiryDays: string | null;
} {
  const minimum = d.minimumOrder;
  const discount = d.maxDiscountPercent;
  const days = d.quoteExpiryDays;
  return {
    minimumOrder:
      minimum && (!PRICE_PATTERN.test(minimum) || Number(minimum) <= 0)
        ? 'Use an amount above 0, like 5000 or 4999.50, or leave it empty.'
        : null,
    maxDiscountPercent:
      discount &&
      (!PERCENT_PATTERN.test(discount) || Number(discount) <= 0 || Number(discount) > 90)
        ? 'Use a percentage above 0 and at most 90, like 20, or leave it empty.'
        : null,
    quoteExpiryDays:
      !/^\d+$/.test(days) || Number(days) < 1 || Number(days) > 90
        ? 'Use a whole number of days from 1 to 90.'
        : null,
  };
}
