import { Component, computed, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { RouterLink } from '@angular/router';
import { BuyerBasketResult } from '../../../api/generated/models';
import { BuyerMarketplaceApi } from '../../../api/generated/services';
import { Basket, BasketItem, belowMinimum, MAX_QUANTITY } from '../../../core/buyer/basket';
import { BuyerStore } from '../../../core/buyer/buyer-store';
import { toProblem } from '../../../core/errors/problem';
import { countryName } from '../../../shared/countries';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';

/** The collected products, by supplier, and the form that asks each supplier for a quote. */
@Component({
  selector: 'app-market-request',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    PageHeader,
    Panel,
    ReactiveFormsModule,
    RouterLink,
  ],
  templateUrl: './market-request.html',
  styleUrl: './market-request.scss',
})
export class MarketRequest {
  private readonly api = inject(BuyerMarketplaceApi);
  protected readonly basket = inject(Basket);
  protected readonly buyer = inject(BuyerStore).buyer;

  protected readonly suppliers = computed(() => {
    const groups = new Map<string, { id: string; name: string; items: BasketItem[] }>();
    for (const item of this.basket.items()) {
      const group = groups.get(item.supplierId) ?? {
        id: item.supplierId,
        name: item.supplierName,
        items: [],
      };
      group.items.push(item);
      groups.set(item.supplierId, group);
    }
    return [...groups.values()];
  });
  protected readonly form = new FormGroup({
    reference: new FormControl(this.basket.reference(), {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/\S/), Validators.maxLength(64)],
    }),
    deliveryArea: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(100)],
    }),
    notes: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(1000)] }),
  });
  protected readonly sending = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly result = signal<BuyerBasketResult | null>(null);
  protected readonly max = MAX_QUANTITY;
  protected readonly belowMinimum = belowMinimum;
  protected readonly tooFew = computed(() => this.basket.items().some(belowMinimum));
  protected readonly countryName = countryName;

  protected change(item: BasketItem, input: HTMLInputElement): void {
    const quantity = Number(input.value);
    if (Number.isInteger(quantity) && quantity >= 1 && quantity <= MAX_QUANTITY) {
      this.basket.put({ ...item, quantity });
    } else {
      input.value = String(item.quantity);
    }
  }

  protected async send(): Promise<void> {
    if (this.form.invalid || this.sending() || this.tooFew()) {
      this.form.markAllAsTouched();
      return;
    }
    this.sending.set(true);
    this.error.set(null);
    this.result.set(null);
    try {
      const { reference, deliveryArea, notes } = this.form.getRawValue();
      const made = await this.api.requestMarketplaceQuotes({
        body: {
          reference: reference.trim(),
          items: this.basket.items().map(({ productId, quantity }) => ({ productId, quantity })),
          deliveryArea: deliveryArea.trim() || null,
          notes: notes.trim() || null,
        },
      });
      this.result.set(made);
      // What was refused stays, to correct and send again.
      const refused = new Set(made.refused.flatMap((r) => r.productIds));
      this.basket.remove(
        this.basket
          .items()
          .map((i) => i.productId)
          .filter((id) => !refused.has(id)),
      );
    } catch (e) {
      this.error.set(toProblem(e).detail);
    } finally {
      this.sending.set(false);
    }
  }
}
