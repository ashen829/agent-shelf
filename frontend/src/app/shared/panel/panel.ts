import { Component, input } from '@angular/core';

/**
 * A white section of a page with an optional heading and actions. The one container style the
 * app uses for grouped content, so every page reads the same way.
 */
@Component({
  selector: 'app-panel',
  host: {
    '[attr.role]': "heading() ? 'region' : null",
    '[attr.aria-labelledby]': 'heading() ? headingId : null',
  },
  template: `
    @if (heading(); as h) {
      <header class="head">
        <div>
          <h2 [id]="headingId">{{ h }}</h2>
          @if (description(); as d) {
            <p class="description">{{ d }}</p>
          }
        </div>
        <div class="actions"><ng-content select="[actions]" /></div>
      </header>
    }
    <div class="body" [class.flush]="flush()"><ng-content /></div>
  `,
  styles: `
    :host {
      display: block;
      background: var(--mat-sys-surface);
      border: 1px solid var(--app-line);
      border-radius: var(--app-radius);
    }
    .head {
      display: flex;
      align-items: flex-start;
      justify-content: space-between;
      gap: var(--app-space-3);
      padding: var(--app-space-4) var(--app-space-5) 0;
    }
    h2 {
      font-size: var(--app-text-lg);
      line-height: 1.4;
    }
    .description {
      margin: 2px 0 0;
      color: var(--app-ink-muted);
      font-size: var(--app-text-sm);
    }
    .head > div:first-child {
      min-width: 0;
    }
    .actions {
      display: flex;
      flex: none;
      gap: var(--app-space-2);
      margin-top: calc(-1 * var(--app-space-1));
    }
    .actions:empty {
      display: none;
    }
    .body {
      padding: var(--app-space-4) var(--app-space-5) var(--app-space-5);
    }
    .body.flush {
      padding: var(--app-space-2) 0 0;
    }
    @media (max-width: 599.98px) {
      .head {
        padding: var(--app-space-4) var(--app-space-4) 0;
      }
      .body {
        padding: var(--app-space-3) var(--app-space-4) var(--app-space-4);
      }
    }
  `,
})
export class Panel {
  private static next = 0;

  readonly heading = input<string>();
  readonly description = input<string>();
  /** No inner padding, for lists and tables that run edge to edge. */
  readonly flush = input(false);

  protected readonly headingId = `app-panel-${Panel.next++}`;
}
