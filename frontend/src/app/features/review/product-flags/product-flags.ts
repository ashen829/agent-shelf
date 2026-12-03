import { Component, computed, inject, input, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { FlagResponse } from '../../../api/generated/models';
import { AiSuggestionsApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';

type Status = FlagResponse['status'];
type Kind = FlagResponse['kind'];

export const KIND_LABELS: Record<Kind, string> = {
  DUPLICATE: 'Possible duplicate',
  ODD_PRICE: 'Odd price',
};

const PAGE_SIZES = [25, 50, 100];

/** Flags found when the last check ended: products worth a second look. They change nothing. */
@Component({
  selector: 'app-product-flags',
  imports: [
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSelectModule,
    RouterLink,
  ],
  templateUrl: './product-flags.html',
  styleUrl: './product-flags.scss',
})
export class ProductFlags {
  /** The job whose flags to show. */
  readonly jobId = input.required<string>();

  private readonly api = inject(AiSuggestionsApi);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly kindLabels = KIND_LABELS;
  protected readonly kinds = Object.keys(KIND_LABELS) as Kind[];
  protected readonly pageSizes = PAGE_SIZES;

  protected readonly status = signal<Status>('OPEN');
  protected readonly kind = signal<Kind | ''>('');
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(PAGE_SIZES[0]);
  protected readonly busy = signal(false);

  protected readonly flags = resource({
    params: () => ({
      id: this.jobId(),
      status: this.status(),
      kind: this.kind() || undefined,
      page: this.pageIndex(),
      size: this.pageSize(),
    }),
    loader: ({ params }) => this.api.listEnrichmentFlags(params),
  });

  protected readonly filtered = computed(() => !!this.kind());

  protected showStatus(status: Status): void {
    this.status.set(status);
    this.pageIndex.set(0);
  }

  protected filterKind(kind: Kind | ''): void {
    this.kind.set(kind);
    this.pageIndex.set(0);
  }

  protected changePage(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
  }

  protected describe(flag: FlagResponse): string {
    return `${KIND_LABELS[flag.kind].toLowerCase()} for ${flag.productSku ?? 'a deleted product'}`;
  }

  protected async dismiss(flag: FlagResponse): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.dismissEnrichmentFlag({ id: flag.id });
      this.snackBar.open(`Dismissed the ${this.describe(flag)}.`, undefined, { duration: 4000 });
    } catch (e) {
      this.snackBar.open(toProblem(e).detail, 'Close');
    } finally {
      this.busy.set(false);
      this.flags.reload();
    }
  }
}
