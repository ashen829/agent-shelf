import {
  Component,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  resource,
  signal,
  untracked,
} from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { BuyerPrice, BuyerProduct } from '../../../api/generated/models';
import { BuyerMarketplaceApi } from '../../../api/generated/services';
import { Basket, MAX_QUANTITY } from '../../../core/buyer/basket';
import { toProblem } from '../../../core/errors/problem';
import { CompareBar } from '../../../shared/compare-bar/compare-bar';
import { VariantPicker } from '../../../shared/variant-picker/variant-picker';
import { Comparison } from '../../../core/compare/comparison';
import { countryName } from '../../../shared/countries';
import { fieldText } from '../../../shared/field-text';
import { formatPrice } from '../../../shared/money';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { ReasonDialog, ReasonDialogData } from '../../../shared/reason-dialog/reason-dialog';
import { StatusChip } from '../../../shared/status-chip/status-chip';
import { basketItem } from '../basket-item';

@Component({
  selector: 'app-market-product',
  imports: [
    CompareBar,
    VariantPicker,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    PageHeader,
    Panel,
    ReactiveFormsModule,
    RouterLink,
    StatusChip,
  ],
  templateUrl: './market-product.html',
  styleUrl: './market-product.scss',
})
export class MarketProduct {
  /** Bound from the route. */
  readonly id = input.required<string>();

  private readonly api = inject(BuyerMarketplaceApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  protected readonly basket = inject(Basket);
  protected readonly comparison = inject(Comparison);

  protected readonly product = resource({
    params: () => ({ id: this.id() }),
    loader: ({ params }) => this.api.getMarketplaceProduct(params),
  });
  protected readonly loadError = computed(() => {
    const error = this.product.error();
    return error ? toProblem(error).detail : null;
  });
  protected readonly saved = linkedSignal(() =>
    this.product.hasValue() ? this.product.value().saved : false,
  );
  protected readonly inBasket = computed(() => this.basket.has(this.id()));
  protected readonly minimum = computed(() =>
    this.product.hasValue() ? (this.product.value().minOrderQty ?? 1) : 1,
  );
  protected readonly quantity = new FormControl(1, { nonNullable: true });
  protected readonly price = linkedSignal<string, BuyerPrice | null>({
    source: this.id,
    computation: () => null,
  });
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected readonly fieldText = fieldText;
  protected readonly formatPrice = formatPrice;
  protected readonly countryName = countryName;

  constructor() {
    // Another product, another minimum. What is in the request already keeps its quantity.
    effect(() => {
      const id = this.id();
      const minimum = this.minimum();
      this.quantity.setValidators([
        Validators.required,
        Validators.min(minimum),
        Validators.max(MAX_QUANTITY),
        Validators.pattern(/^\d+$/),
      ]);
      const chosen = untracked(() => this.basket.items().find((i) => i.productId === id));
      this.quantity.reset(chosen?.quantity ?? minimum);
    });
  }

  protected async checkPrice(): Promise<void> {
    if (!this.valid() || this.busy()) {
      return;
    }
    await this.run(async () => {
      this.price.set(
        await this.api.getMarketplacePrice({ id: this.id(), quantity: this.quantity.value }),
      );
    });
  }

  protected add(p: BuyerProduct): void {
    const item = basketItem(p, this.quantity.value);
    if (!this.valid() || !item) {
      return;
    }
    const known = this.inBasket();
    this.basket.put(item);
    this.snackBar.open(known ? 'Quantity changed.' : 'Added to your request.', undefined, {
      duration: 4000,
    });
  }

  protected async toggleSaved(p: BuyerProduct): Promise<void> {
    await this.run(async () => {
      const params = { productId: p.id };
      await (this.saved() ? this.api.removeSavedProduct(params) : this.api.saveProduct(params));
      this.saved.set(!this.saved());
      this.snackBar.open(
        this.saved() ? 'Saved for later.' : 'Removed from your saved products.',
        undefined,
        { duration: 4000 },
      );
    });
  }

  protected async report(p: BuyerProduct): Promise<void> {
    const details = await firstValueFrom(
      this.dialog
        .open<ReasonDialog, ReasonDialogData, string>(ReasonDialog, {
          data: {
            title: 'Report this product',
            message: `What is wrong with “${p.name}”?`,
            hint: 'Our staff read it. The supplier isn’t told who sent it.',
            confirm: 'Send report',
          },
          width: '480px',
        })
        .afterClosed(),
    );
    if (!details) {
      return;
    }
    await this.run(async () => {
      await this.api.reportMarketplaceProduct({
        body: { productId: p.id, reason: 'OTHER', details },
      });
      this.snackBar.open('Thank you. Our staff will look at it.', undefined, { duration: 4000 });
    });
  }

  private valid(): boolean {
    this.quantity.markAsTouched();
    return this.quantity.valid;
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (e) {
      this.error.set(toProblem(e).detail);
    } finally {
      this.busy.set(false);
    }
  }
}
