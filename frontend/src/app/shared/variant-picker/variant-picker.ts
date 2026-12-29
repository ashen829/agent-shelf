import { Component, computed, input } from '@angular/core';
import { QueryParamsHandling, RouterLink } from '@angular/router';
import { BuyerVariant, BuyerVariants } from '../../api/generated/models';

interface Choice {
  text: string;
  id: string;
  current: boolean;
  /** The other choices stay as they are. */
  exact: boolean;
}

/** Leads from a product to its variants, by what they differ in or by name (ADR 0040). */
@Component({
  selector: 'app-variant-picker',
  imports: [RouterLink],
  template: `
    @for (row of rows(); track row.label) {
      <div role="group" [attr.aria-label]="row.label">
        <p>
          {{ row.label }}
          @if (row.value) {
            <strong>{{ row.value }}</strong>
          }
        </p>
        <ul>
          @for (c of row.choices; track c.text) {
            <li>
              <a
                [routerLink]="[path(), c.id]"
                [queryParamsHandling]="keepQuery()"
                [class.other]="!c.exact"
                [attr.aria-current]="c.current ? 'true' : null"
                [attr.title]="c.exact ? null : 'Changes your other choices too'"
                >{{ c.text }}</a
              >
            </li>
          }
        </ul>
      </div>
    }
  `,
  styleUrl: './variant-picker.scss',
})
export class VariantPicker {
  readonly variants = input.required<BuyerVariants>();
  /** The product that is open. */
  readonly current = input.required<string>();
  readonly path = input('/shop/products');
  readonly keepQuery = input<QueryParamsHandling>('');

  protected readonly rows = computed(() => {
    const { fields, items } = this.variants();
    const open = items.find((i) => i.id === this.current());
    const kinds = new Set(items.map((i) => JSON.stringify(i.values)));
    // Two variants with the same values couldn't both be reached: their names tell them apart.
    if (!open || fields.length === 0 || kinds.size < items.length) {
      return [{ label: 'Variants', value: '', choices: items.map((i) => byName(i, open)) }];
    }
    const told = fields.map((_, at) => at).filter((at) => !toldBefore(items, at));
    return told.map((at) => ({
      label: fields[at],
      value: open.values[at],
      choices: [...new Set(items.map((i) => i.values[at]))].filter(Boolean).map((text): Choice => {
        const target = closest(
          items.filter((i) => i.values[at] === text),
          open,
        );
        return {
          text,
          id: target.id,
          current: text === open.values[at],
          exact: told.every((i) => i === at || target.values[i] === open.values[i]),
        };
      }),
    }));
  });
}

/** "454 g" and "0.454 kg" always change together: one choice for both is enough. */
function toldBefore(items: BuyerVariant[], at: number): boolean {
  const kinds = (...of: number[]) =>
    new Set(items.map((i) => JSON.stringify(of.map((f) => i.values[f])))).size;
  return items[0].values.some(
    (_, before) => before < at && kinds(before) === kinds(at) && kinds(before, at) === kinds(at),
  );
}

function byName(i: BuyerVariant, open?: BuyerVariant): Choice {
  return { text: i.name, id: i.id, current: i === open, exact: true };
}

/** The one that shares the most values with the open product. */
function closest(candidates: BuyerVariant[], open: BuyerVariant): BuyerVariant {
  const shared = (i: BuyerVariant) => i.values.filter((v, at) => v === open.values[at]).length;
  return candidates.reduce((best, i) => (shared(i) > shared(best) ? i : best));
}
