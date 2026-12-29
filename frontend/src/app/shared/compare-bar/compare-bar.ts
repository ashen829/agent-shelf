import { Component, inject, input } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { Comparison, MAX_COMPARED } from '../../core/compare/comparison';

/** Stays in view while products are chosen for comparing, and leads to the comparison. */
@Component({
  selector: 'app-compare-bar',
  imports: [MatButtonModule, RouterLink],
  template: `
    @if (comparison.count() > 0) {
      <section aria-label="Compare products">
        <p role="status">
          {{ comparison.count() }} of {{ max }} chosen to compare{{
            comparison.count() === 1 ? '. Choose one more.' : ''
          }}
        </p>
        <button mat-button type="button" (click)="comparison.clear()">Clear</button>
        @if (comparison.count() > 1) {
          <a mat-flat-button [routerLink]="path()" [queryParams]="{ ids: comparison.ids() }"
            >Compare</a
          >
        }
      </section>
    }
  `,
  styleUrl: './compare-bar.scss',
})
export class CompareBar {
  readonly path = input('/shop/compare');

  protected readonly comparison = inject(Comparison);
  protected readonly max = MAX_COMPARED;
}
