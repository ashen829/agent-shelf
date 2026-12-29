import { computed, inject, Injectable, signal } from '@angular/core';
import { BuyerStore } from './buyer-store';

export interface BasketItem {
  productId: string;
  name: string;
  sku: string;
  unit: string | null;
  supplierId: string;
  supplierName: string;
  quantity: number;
  /** The smallest quantity sold when it was added; the server decides again. */
  minimum?: number | null;
}

/** The supplier sells more than this at a time. */
export function belowMinimum(item: BasketItem): boolean {
  return item.quantity < (item.minimum ?? 1);
}

const KEY = 'agentshelf.basket';
/** The server refuses more (PriceCalculator.MAX_ORDER_LINES). */
export const MAX_ITEMS = 50;
export const MAX_QUANTITY = 10_000_000;

interface Stored {
  buyerId: string;
  reference: string;
  items: BasketItem[];
}

/**
 * What the buyer collected for a quote request. It stays in this browser tab, for this buyer only,
 * and holds no prices: the server works those out.
 */
@Injectable({ providedIn: 'root' })
export class Basket {
  private readonly buyers = inject(BuyerStore);
  private readonly state = signal<Stored | null>(read());

  private readonly mine = computed(() => {
    const stored = this.state();
    return stored && stored.buyerId === this.buyers.buyer()?.id ? stored : null;
  });
  readonly items = computed<readonly BasketItem[]>(() => this.mine()?.items ?? []);
  readonly count = computed(() => this.items().length);
  readonly full = computed(() => this.count() >= MAX_ITEMS);
  /**
   * Suggested reference. It stays the same until the request went through, so sending twice after a
   * lost answer makes nothing new.
   */
  readonly reference = computed(() => this.mine()?.reference ?? '');

  has(productId: string): boolean {
    return this.items().some((i) => i.productId === productId);
  }

  /** Adds a product, or changes its quantity. */
  put(item: BasketItem): void {
    const known = this.has(item.productId);
    if (!known && this.full()) {
      return;
    }
    this.save(
      known
        ? this.items().map((i) => (i.productId === item.productId ? item : i))
        : [...this.items(), item],
    );
  }

  /**
   * Adds several products at once, or none if they don't all fit. Known ones get the new quantity.
   */
  putAll(items: readonly BasketItem[]): boolean {
    const added = new Map(items.map((i) => [i.productId, i]));
    const kept = this.items().map((i) => added.get(i.productId) ?? i);
    const next = [...kept, ...[...added.values()].filter((i) => !this.has(i.productId))];
    if (next.length > MAX_ITEMS) {
      return false;
    }
    this.save(next);
    return true;
  }

  remove(productIds: readonly string[]): void {
    this.save(this.items().filter((i) => !productIds.includes(i.productId)));
  }

  /** Leaves nothing behind for the next person at this computer. */
  clear(): void {
    this.save([]);
  }

  private save(items: BasketItem[]): void {
    const buyerId = this.buyers.buyer()?.id;
    if (!buyerId) {
      return;
    }
    const next =
      items.length > 0 ? { buyerId, reference: this.reference() || newReference(), items } : null;
    this.state.set(next);
    try {
      if (next) {
        sessionStorage.setItem(KEY, JSON.stringify(next));
      } else {
        sessionStorage.removeItem(KEY);
      }
    } catch {
      // Storage is full or switched off: the basket still works until the page is closed.
    }
  }
}

/** Like "WEB-7K2M9QXA": short enough to say on the phone, random enough not to repeat. */
function newReference(): string {
  const letters = '23456789ABCDEFGHJKMNPQRSTUVWXYZ';
  const random = crypto.getRandomValues(new Uint8Array(8));
  return 'WEB-' + Array.from(random, (n) => letters[n % letters.length]).join('');
}

function read(): Stored | null {
  try {
    const stored = JSON.parse(sessionStorage.getItem(KEY) ?? 'null') as Stored | null;
    return stored && Array.isArray(stored.items) && stored.items.every(isItem) ? stored : null;
  } catch {
    return null;
  }
}

function isItem(i: Partial<BasketItem> | null): boolean {
  return (
    typeof i?.productId === 'string' &&
    typeof i.name === 'string' &&
    typeof i.supplierId === 'string' &&
    typeof i.supplierName === 'string' &&
    Number.isInteger(i.quantity)
  );
}
