import { Component, computed, input } from '@angular/core';

/** A supplier's logo, or the first letter of its name. Decorative: the name is next to it. */
@Component({
  selector: 'app-supplier-logo',
  host: { 'aria-hidden': 'true' },
  template: `
    @if (url(); as src) {
      <img [src]="src" alt="" loading="lazy" decoding="async" width="56" height="56" />
    } @else {
      {{ letter() }}
    }
  `,
  styles: `
    :host {
      display: grid;
      flex: none;
      place-items: center;
      width: 56px;
      height: 56px;
      overflow: hidden;
      border: 1px solid var(--app-line);
      border-radius: var(--app-radius);
      background: var(--app-accent-tint);
      box-sizing: border-box;
      color: var(--app-accent-ink);
      font-size: var(--app-text-xl);
      font-weight: 600;
    }
    img {
      width: 100%;
      height: 100%;
      background: var(--mat-sys-surface);
      object-fit: contain;
    }
  `,
})
export class SupplierLogo {
  readonly url = input<string | null>();
  readonly name = input.required<string>();
  protected readonly letter = computed(() => [...this.name().trim()][0]?.toUpperCase() ?? '');
}
