import { Component, computed, inject, input, resource, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ReviewResponse } from '../../../api/generated/models';
import { AdminApi, ListingReviewsApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { ReasonDialog, ReasonDialogData } from '../../../shared/reason-dialog/reason-dialog';
import { StatusChip } from '../../../shared/status-chip/status-chip';
import { countryName } from '../../../shared/countries';
import { actionLabel, exactTime, LISTING_STATUS } from '../admin-labels';

const PRODUCTS_PER_PAGE = 10;
const HISTORY_SIZE = 20;

type Decision = 'send-back' | 'suspend' | 'lift';

const DECISIONS: Record<Decision, ReasonDialogData & { done: string }> = {
  'send-back': {
    title: 'Send back',
    message: 'The supplier can change the listing and send it again.',
    hint: 'The supplier reads this',
    confirm: 'Send back',
    done: 'Sent back to the supplier.',
  },
  suspend: {
    title: 'Suspend this listing',
    message:
      'Buyers can no longer find the supplier, and only staff can end it. The supplier’s own agent keys keep working.',
    hint: 'The supplier reads this',
    confirm: 'Suspend',
    done: 'Suspended.',
  },
  lift: {
    title: 'Lift the suspension',
    message: 'The supplier can put the listing back when they want to.',
    hint: 'Only staff read this, in the log',
    confirm: 'Lift',
    done: 'The suspension is over.',
  },
};

/** One supplier: what they say, what buyers would see, what staff did, and the decision. */
@Component({
  selector: 'app-review-detail',
  imports: [
    MatButtonModule,
    MatCheckboxModule,
    MatPaginatorModule,
    MatProgressBarModule,
    PageHeader,
    Panel,
    ReactiveFormsModule,
    RouterLink,
    StatusChip,
  ],
  templateUrl: './review-detail.html',
  styleUrl: './review-detail.scss',
})
export class ReviewDetail {
  /** Bound from the route. */
  readonly id = input.required<string>();

  private readonly api = inject(ListingReviewsApi);
  private readonly admin = inject(AdminApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly status = LISTING_STATUS;
  protected readonly countryName = countryName;
  protected readonly exactTime = exactTime;
  protected readonly actionLabel = actionLabel;
  protected readonly productsPerPage = PRODUCTS_PER_PAGE;

  protected readonly listing = resource({
    params: () => ({ id: this.id() }),
    loader: ({ params }) => this.api.getListingReview(params),
  });
  protected readonly productPage = signal(0);
  protected readonly products = resource({
    params: () => ({ id: this.id(), page: this.productPage(), size: PRODUCTS_PER_PAGE }),
    loader: ({ params }) => this.api.listReviewProducts(params),
  });
  protected readonly history = resource({
    params: () => ({ targetId: this.id(), size: HISTORY_SIZE }),
    loader: ({ params }) => this.admin.listAdminActions(params),
  });

  protected readonly loadError = computed(() => {
    const error = this.listing.error();
    return error ? toProblem(error).detail : null;
  });
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly stale = signal(false);

  protected readonly checks = new FormGroup({
    registrationChecked: new FormControl(false, { nonNullable: true }),
    websiteChecked: new FormControl(false, { nonNullable: true }),
    contactChecked: new FormControl(false, { nonNullable: true }),
    productsChecked: new FormControl(false, { nonNullable: true }),
  });

  protected waiting(l: ReviewResponse): boolean {
    return l.status === 'IN_REVIEW' || l.changesInReview;
  }

  protected allChecked(): boolean {
    return Object.values(this.checks.getRawValue()).every(Boolean);
  }

  /** What the supplier wants to change, next to what buyers see now. */
  protected changes(l: ReviewResponse): { label: string; now: string; next: string }[] {
    const now = l.checked;
    if (!now || !l.changesInReview) {
      return [];
    }
    return [
      { label: 'Company name', now: now.name, next: l.name },
      { label: 'Website', now: now.website ?? '', next: l.website ?? '' },
      {
        label: 'Registration number',
        now: now.registrationNumber ?? '',
        next: l.registrationNumber ?? '',
      },
      { label: 'Contact email', now: now.contactEmail ?? '', next: l.contactEmail ?? '' },
    ].filter((c) => c.now !== c.next);
  }

  protected async approve(l: ReviewResponse): Promise<void> {
    if (!this.allChecked()) {
      return;
    }
    const body = { version: l.version, ...this.checks.getRawValue() };
    await this.send(
      () => this.api.approveListing({ id: l.id, body }),
      'Approved. Buyers see this supplier as checked.',
    );
  }

  protected async decide(l: ReviewResponse, decision: Decision): Promise<void> {
    const { done, ...data } = DECISIONS[decision];
    const reason = await firstValueFrom(
      this.dialog
        .open<ReasonDialog, ReasonDialogData, string>(ReasonDialog, { data, width: '520px' })
        .afterClosed(),
    );
    if (!reason) {
      return;
    }
    const params = { id: l.id, body: { version: l.version, reason } };
    await this.send(() => {
      switch (decision) {
        case 'send-back':
          return this.api.sendBackListing(params);
        case 'suspend':
          return this.api.suspendListing(params);
        case 'lift':
          return this.api.liftListingSuspension(params);
      }
    }, done);
  }

  protected reload(): void {
    this.stale.set(false);
    this.error.set(null);
    this.checks.reset();
    this.listing.reload();
    this.products.reload();
    this.history.reload();
  }

  private async send(call: () => Promise<ReviewResponse>, done: string): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      this.listing.set(await call());
      this.checks.reset();
      this.history.reload();
      this.snackBar.open(done, undefined, { duration: 4000 });
    } catch (e) {
      const problem = toProblem(e);
      if (problem.status === 409) {
        this.stale.set(true);
      } else {
        this.error.set(problem.detail);
      }
    } finally {
      this.busy.set(false);
    }
  }
}
