import { Component, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { TermsResponse } from '../../api/generated/models';
import { toProblem } from '../../core/errors/problem';

/** Shown on every page until the account accepted the current text. Work can go on meanwhile. */
@Component({
  selector: 'app-terms-notice',
  imports: [MatButtonModule],
  template: `
    @if (terms(); as t) {
      <section class="app-warning" aria-label="New terms">
        <p>
          Please read and accept our current
          <a [href]="t.url" target="_blank" rel="noopener">{{ name() }}</a>.
        </p>
        @if (error(); as message) {
          <p role="alert">{{ message }}</p>
        }
        <button mat-stroked-button type="button" [disabled]="busy()" (click)="save(t.version)">
          {{ busy() ? 'Saving…' : 'I accept' }}
        </button>
      </section>
    }
  `,
  styles: `
    button {
      margin-top: var(--app-space-3);
    }
  `,
})
export class TermsNotice {
  readonly terms = input.required<TermsResponse | null | undefined>();
  readonly name = input.required<string>();
  readonly accept = input.required<(version: string) => Promise<void>>();

  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async save(version: string): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.accept()(version);
    } catch (e) {
      this.error.set(toProblem(e).detail);
    } finally {
      this.busy.set(false);
    }
  }
}
