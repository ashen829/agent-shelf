import { Component, computed, inject, resource, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { EnrichmentJobResponse, SuggestionResponse } from '../../../api/generated/models';
import { AiSuggestionsApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { ConfirmDialog, ConfirmDialogData } from '../../../shared/confirm-dialog/confirm-dialog';
import { formatCost } from '../format-cost';
import { ProductFlags } from '../product-flags/product-flags';

type Status = SuggestionResponse['status'];
type Field = SuggestionResponse['field'];

export const FIELD_LABELS: Record<Field, string> = {
  NAME: 'Name',
  CATEGORY: 'Category',
  UNIT: 'Unit',
  DESCRIPTION: 'Description',
  ATTRIBUTE: 'Custom fields',
};

const TABS: readonly {
  status: Status;
  label: string;
  count: 'pending' | 'approved' | 'rejected' | 'outdated';
}[] = [
  { status: 'PENDING', label: 'To review', count: 'pending' },
  { status: 'APPROVED', label: 'Approved', count: 'approved' },
  { status: 'REJECTED', label: 'Rejected', count: 'rejected' },
  { status: 'OUTDATED', label: 'Not applied', count: 'outdated' },
];

const CONFIDENCE_FLOORS = [
  { value: 0, label: 'Any' },
  { value: 0.7, label: '70% or more' },
  { value: 0.8, label: '80% or more' },
  { value: 0.9, label: '90% or more' },
];

const PAGE_SIZES = [25, 50, 100];

/** The products a page of suggestions is about, in the order the server sent them. */
interface ProductGroup {
  productId: string;
  sku: string;
  name: string;
  suggestions: SuggestionResponse[];
}

/** Review AI suggestions: approve or reject each one, or approve many at once. */
import { PageHeader } from '../../../shared/page-header/page-header';

@Component({
  selector: 'app-suggestions-review',
  imports: [
    PageHeader,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSelectModule,
    ProductFlags,
    RouterLink,
  ],
  templateUrl: './suggestions-review.html',
  styleUrl: './suggestions-review.scss',
})
export class SuggestionsReview {
  private readonly api = inject(AiSuggestionsApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly tabs = TABS;
  protected readonly floors = CONFIDENCE_FLOORS;
  protected readonly pageSizes = PAGE_SIZES;
  protected readonly fieldLabels = FIELD_LABELS;
  protected readonly fields = Object.keys(FIELD_LABELS) as Field[];

  /** Suggestions (to approve) or flags (hints about duplicates and prices). */
  protected readonly view = signal<'SUGGESTIONS' | 'FLAGS'>('SUGGESTIONS');
  protected readonly status = signal<Status>('PENDING');
  protected readonly field = signal<Field | ''>('');
  protected readonly minConfidence = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(PAGE_SIZES[0]);
  /** True while a decision is being sent: keeps the buttons from being clicked twice. */
  protected readonly busy = signal(false);

  protected readonly overview = resource({ loader: () => this.api.getEnrichmentOverview() });

  protected readonly suggestions = resource({
    params: () => {
      const job = this.overview.hasValue() ? this.overview.value().latestJob : null;
      return job && job.status === 'COMPLETED'
        ? {
            id: job.id,
            status: this.status(),
            field: this.field() || undefined,
            minConfidence: this.minConfidence() || undefined,
            page: this.pageIndex(),
            size: this.pageSize(),
          }
        : undefined;
    },
    loader: ({ params }) => this.api.listEnrichmentSuggestions(params),
  });

  protected readonly job = computed(
    () => (this.overview.hasValue() ? this.overview.value().latestJob : null) ?? null,
  );

  protected readonly groups = computed<ProductGroup[]>(() => {
    const groups: ProductGroup[] = [];
    if (!this.suggestions.hasValue()) {
      return groups;
    }
    for (const s of this.suggestions.value().items) {
      let group = groups.at(-1);
      if (group?.productId !== s.productId) {
        group = {
          productId: s.productId,
          sku: s.productSku ?? 'Deleted product',
          name: s.productName ?? '',
          suggestions: [],
        };
        groups.push(group);
      }
      group.suggestions.push(s);
    }
    return groups;
  });

  protected readonly filtered = computed(() => !!(this.field() || this.minConfidence()));

  protected showStatus(status: Status): void {
    this.status.set(status);
    this.pageIndex.set(0);
  }

  protected filterField(field: Field | ''): void {
    this.field.set(field);
    this.pageIndex.set(0);
  }

  protected filterConfidence(value: number): void {
    this.minConfidence.set(value);
    this.pageIndex.set(0);
  }

  protected changePage(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
  }

  protected cost(job: EnrichmentJobResponse): string {
    return formatCost(job.costAmount, job.costCurrency);
  }

  protected percent(confidence: number): string {
    return `${Math.round(confidence * 100)}%`;
  }

  /** The changed field: "Name", or a custom field's own label such as "Mileage (km)". */
  protected fieldName(s: SuggestionResponse): string {
    return s.attributeLabel ?? FIELD_LABELS[s.field];
  }

  protected describe(s: SuggestionResponse): string {
    return `${this.fieldName(s).toLowerCase()} of ${s.productSku ?? 'a deleted product'}`;
  }

  protected async approve(s: SuggestionResponse): Promise<void> {
    await this.decide(async () => {
      const result = await this.api.approveEnrichmentSuggestion({ id: s.id });
      return result.status === 'APPROVED'
        ? `Approved the ${this.describe(s)}.`
        : `Not applied: ${s.productSku ?? 'the product'} was changed since this was suggested.`;
    });
  }

  protected async reject(s: SuggestionResponse): Promise<void> {
    await this.decide(async () => {
      await this.api.rejectEnrichmentSuggestion({ id: s.id });
      return `Rejected the ${this.describe(s)}.`;
    });
  }

  protected async approveAll(count: number): Promise<void> {
    const job = this.job();
    if (!job) {
      return;
    }
    const floor = this.minConfidence();
    const confirmed = await firstValueFrom(
      this.dialog
        .open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
          data: {
            title: `Approve ${count} ${count === 1 ? 'suggestion' : 'suggestions'}?`,
            message:
              `This changes ${count === 1 ? 'one product field' : 'product fields'} in your catalog` +
              (floor
                ? `, for suggestions the AI is ${this.percent(floor)} sure about or more`
                : '') +
              (this.field()
                ? `, for ${FIELD_LABELS[this.field() as Field].toLowerCase()} only`
                : '') +
              '. Products you changed since are left alone.',
            confirm: 'Approve all',
          },
        })
        .afterClosed(),
    );
    if (!confirmed) {
      return;
    }
    await this.decide(async () => {
      let approved = 0;
      let outdated = 0;
      for (;;) {
        const result = await this.api.approveAllEnrichmentSuggestions({
          id: job.id,
          body: { field: this.field() || null, minConfidence: floor || null },
        });
        approved += result.approved;
        outdated += result.outdated;
        // The server handles 500 at a time. Stop when done, or when a round did nothing.
        if (result.remaining === 0 || result.approved + result.outdated === 0) {
          break;
        }
      }
      return (
        `Approved ${approved} ${approved === 1 ? 'suggestion' : 'suggestions'}.` +
        (outdated ? ` ${outdated} left alone because the product changed.` : '')
      );
    });
  }

  private async decide(action: () => Promise<string>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    try {
      this.snackBar.open(await action(), undefined, { duration: 4000 });
    } catch (e) {
      this.snackBar.open(toProblem(e).detail, 'Close');
    } finally {
      this.busy.set(false);
      this.suggestions.reload();
    }
  }
}
