import { Component, input } from '@angular/core';

/** A square photo, or a quiet drawing of a box where there is none. Decorative: the name is next to it. */
@Component({
  selector: 'app-product-photo',
  template: `
    @if (url(); as src) {
      <img [src]="src" alt="" loading="lazy" decoding="async" width="400" height="400" />
    } @else {
      <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
        <path d="M12 3 4 7v10l8 4 8-4V7l-8-4zM4 7l8 4 8-4M12 11v10M8 5l8 4" />
      </svg>
    }
  `,
  styles: `
    :host {
      display: grid;
      place-items: center;
      overflow: hidden;
      aspect-ratio: 1;
      background: var(--app-page);
    }
    img {
      display: block;
      width: 100%;
      height: 100%;
      object-fit: cover;
    }
    svg {
      width: 28%;
      max-width: 64px;
      fill: none;
      stroke: var(--app-line-strong);
      stroke-width: 1;
      stroke-linejoin: round;
    }
  `,
})
export class ProductPhoto {
  readonly url = input<string | null>();
}
