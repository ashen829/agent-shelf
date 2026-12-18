import { Component, input } from '@angular/core';

/**
 * The top of every page: its title (the page's only h1), an optional one-line description, and
 * room for the page's main actions on the right (`<ng-content select="[actions]">`).
 */
@Component({
  selector: 'app-page-header',
  template: `
    <div class="text">
      <h1>{{ title() }}</h1>
      @if (description(); as d) {
        <p class="description">{{ d }}</p>
      }
      <ng-content />
    </div>
    <div class="actions"><ng-content select="[actions]" /></div>
  `,
  styles: `
    :host {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-end;
      justify-content: space-between;
      gap: var(--app-space-4);
      margin-bottom: var(--app-space-5);
    }
    h1 {
      font-size: var(--app-text-2xl);
      line-height: 1.25;
    }
    .description {
      margin: var(--app-space-1) 0 0;
      color: var(--app-ink-muted);
      max-width: 70ch;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: var(--app-space-2);
    }
    .actions:empty {
      display: none;
    }
  `,
})
export class PageHeader {
  readonly title = input.required<string>();
  readonly description = input<string>();
}
