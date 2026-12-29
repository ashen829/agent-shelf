import { computed, Injectable, signal } from '@angular/core';

export interface Compared {
  id: string;
  name: string;
}

const KEY = 'agentshelf.compare';
/** More columns are hard to read next to each other (ADR 0040). */
export const MAX_COMPARED = 4;

/** The products someone wants to see next to each other. They stay in this browser tab. */
@Injectable({ providedIn: 'root' })
export class Comparison {
  private readonly state = signal<readonly Compared[]>(read());

  readonly items = this.state.asReadonly();
  readonly count = computed(() => this.items().length);
  readonly full = computed(() => this.count() >= MAX_COMPARED);
  /** For the address of the page that compares them. */
  readonly ids = computed(() =>
    this.items()
      .map((i) => i.id)
      .join(','),
  );

  has(id: string): boolean {
    return this.items().some((i) => i.id === id);
  }

  toggle({ id, name }: Compared): void {
    if (this.has(id)) {
      this.save(this.items().filter((i) => i.id !== id));
    } else if (!this.full()) {
      this.save([...this.items(), { id, name }]);
    }
  }

  clear(): void {
    this.save([]);
  }

  private save(items: readonly Compared[]): void {
    this.state.set(items);
    try {
      sessionStorage.setItem(KEY, JSON.stringify(items));
    } catch {
      // Storage is full or switched off: it still works until the page is closed.
    }
  }
}

function read(): Compared[] {
  try {
    const stored: unknown = JSON.parse(sessionStorage.getItem(KEY) ?? '[]');
    return Array.isArray(stored) && stored.every(isCompared) ? stored.slice(0, MAX_COMPARED) : [];
  } catch {
    return [];
  }
}

function isCompared(i: Partial<Compared> | null): i is Compared {
  return typeof i?.id === 'string' && typeof i.name === 'string';
}
