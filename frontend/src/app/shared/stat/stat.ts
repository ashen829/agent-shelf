import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

/** One number with its label, optionally with a hint or a link to where it can be acted on. */
@Component({
  selector: 'app-stat',
  imports: [RouterLink],
  template: `
    <dl>
      <dt>{{ label() }}</dt>
      <dd [class]="tone()">{{ value() }}</dd>
      @if (link(); as l) {
        <dd class="link">
          <a [routerLink]="l.path">{{ l.label }}</a>
        </dd>
      } @else if (hint(); as h) {
        <dd class="hint">{{ h }}</dd>
      }
    </dl>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
    dl {
      margin: 0;
      display: flex;
      flex-direction: column;
      gap: 2px;
      min-width: 0;
    }
    dt {
      color: var(--app-ink-muted);
      font-size: var(--app-text-sm);
    }
    dd {
      margin: 0;
      font-size: var(--app-text-xl);
      font-weight: 600;
      line-height: 1.3;
    }
    dd.attention {
      color: var(--app-waiting);
    }
    dd.hint,
    dd.link {
      font-size: var(--app-text-sm);
      font-weight: 400;
    }
    dd.hint {
      color: var(--app-ink-muted);
    }
  `,
})
export class Stat {
  readonly label = input.required<string>();
  readonly value = input.required<string | number>();
  readonly hint = input<string>();
  readonly link = input<{ path: string; label: string }>();
  /** `attention` colours the number when it asks the supplier to act. */
  readonly tone = input<'plain' | 'attention'>('plain');
}
