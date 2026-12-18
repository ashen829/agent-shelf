import { Component, input } from '@angular/core';

/** What to show when a list has nothing in it yet: what it is for, and what to do next. */
@Component({
  selector: 'app-empty-state',
  template: `
    <p class="title">{{ title() }}</p>
    @if (message(); as m) {
      <p class="message">{{ m }}</p>
    }
    <div class="actions"><ng-content /></div>
  `,
  styles: `
    :host {
      display: block;
      padding: var(--app-space-5);
      border: 1px dashed var(--app-line);
      border-radius: var(--app-radius);
      background: var(--mat-sys-surface);
    }
    p {
      margin: 0;
      max-width: 60ch;
    }
    .title {
      font-weight: 500;
    }
    .message {
      margin-top: var(--app-space-1);
      color: var(--app-ink-muted);
    }
    .actions {
      margin-top: var(--app-space-3);
    }
    .actions:empty {
      display: none;
    }
  `,
})
export class EmptyState {
  readonly title = input.required<string>();
  readonly message = input<string>();
}
