import { Component, input, output, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatAutocomplete, MatAutocompleteModule } from '@angular/material/autocomplete';
import { catchError, from, of, Subject, switchMap, timer } from 'rxjs';
import { SearchSuggestions as Suggestions } from '../../api/generated/models';

const NONE: Suggestions = { categories: [], products: [] };
/** After the last letter, so a quick typist asks once. */
const WAIT_MS = 200;

interface Choice {
  kind: 'category' | 'words';
  name: string;
}

/**
 * What a search box offers while someone types (ADR 0037). Give the box
 * `[matAutocomplete]="suggestions.panel()"` and tell this component what was typed. It is only a
 * help: without an answer the box works as before.
 */
@Component({
  selector: 'app-search-suggestions',
  imports: [MatAutocompleteModule],
  template: `
    <mat-autocomplete
      class="app-suggestions"
      aria-label="Suggestions"
      [displayWith]="shown"
      (optionSelected)="choose($event.option.value)"
    >
      @if (found().categories.length > 0) {
        <mat-optgroup label="Categories">
          @for (name of found().categories; track name) {
            <mat-option [value]="{ kind: 'category', name }">{{ name }}</mat-option>
          }
        </mat-optgroup>
      }
      @if (found().products.length > 0) {
        <mat-optgroup label="Products">
          @for (name of found().products; track name) {
            <mat-option [value]="{ kind: 'words', name }">{{ name }}</mat-option>
          }
        </mat-optgroup>
      }
    </mat-autocomplete>
  `,
})
export class SearchSuggestions {
  readonly load = input.required<(typed: string) => Promise<Suggestions>>();
  readonly category = output<string>();
  readonly words = output<string>();
  readonly panel = viewChild.required(MatAutocomplete);

  private readonly texts = new Subject<string>();
  protected readonly found = toSignal(
    this.texts.pipe(
      switchMap((text) =>
        text.length < 2
          ? of(NONE)
          : timer(WAIT_MS).pipe(
              switchMap(() => from(this.load()(text))),
              catchError(() => of(NONE)),
            ),
      ),
    ),
    { initialValue: NONE },
  );

  typed(text: string): void {
    this.texts.next(text.trim());
  }

  /** Forgets what was typed, also an answer that is still on its way. */
  clear(): void {
    this.texts.next('');
  }

  protected choose(choice: Choice): void {
    this.clear();
    (choice.kind === 'category' ? this.category : this.words).emit(choice.name);
  }

  /** What the box says after a choice: a category is a filter, not words to search for. */
  protected readonly shown = (choice: Choice | null): string =>
    choice?.kind === 'words' ? choice.name : '';
}
