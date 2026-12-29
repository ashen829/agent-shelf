import { Component, computed, inject, input } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { ChatTurn } from '../../api/generated/models';
import { Basket, MAX_ITEMS } from '../../core/buyer/basket';
import { formatPrice } from '../../shared/money';
import { StatusChip } from '../../shared/status-chip/status-chip';

/**
 * One answer with the products it is about. The AI writes the text and suppliers the names: both
 * are shown as text only. Prices come from the server, never from the text.
 */
@Component({
  selector: 'app-chat-answer',
  imports: [MatButtonModule, RouterLink, StatusChip],
  templateUrl: './chat-answer.html',
  styleUrl: './chat-answer.scss',
})
export class ChatAnswer {
  readonly turn = input.required<ChatTurn>();
  /** Without an account: no prices, no stock, and nothing to send. */
  readonly visitor = input(false);

  private readonly basket = inject(Basket);
  protected readonly formatPrice = formatPrice;

  /** The buyer's own request already holds every suggested product in this quantity. */
  protected readonly added = computed(() =>
    this.turn().suggested.every((s) =>
      this.basket.items().some((i) => i.productId === s.product.id && i.quantity === s.quantity),
    ),
  );
  protected readonly tooMany = computed(() => {
    const more = this.turn().suggested.filter((s) => !this.basket.has(s.product.id)).length;
    return this.basket.count() + more > MAX_ITEMS;
  });

  /** Only fills the buyer's request. Sending it is a step of its own. */
  protected add(): void {
    for (const { product, quantity } of this.turn().suggested) {
      this.basket.put({
        productId: product.id,
        name: product.name,
        sku: product.sku,
        unit: product.unit ?? null,
        supplierId: product.supplierId,
        supplierName: product.supplierName,
        quantity,
        minimum: product.minOrderQty ?? null,
      });
    }
  }
}
