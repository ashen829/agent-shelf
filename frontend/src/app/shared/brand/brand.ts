import { Component } from '@angular/core';

/** The AgentShelf mark and name: a shelf unit with goods on it. Decorative; the name is text. */
@Component({
  selector: 'app-brand',
  template: `
    <svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true" focusable="false">
      <path
        d="M4 3h16a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1zm1 2v5h14V5H5zm0 7v7h14v-7H5zm2-5h3v2H7V7zm0 7h5v4H7v-4z"
      />
    </svg>
    <span>AgentShelf</span>
  `,
  styles: `
    :host {
      display: inline-flex;
      align-items: center;
      gap: var(--app-space-2);
      font-size: var(--app-text-lg);
      font-weight: 600;
      letter-spacing: -0.01em;
    }
    svg {
      fill: var(--mat-sys-primary);
    }
  `,
})
export class Brand {}
