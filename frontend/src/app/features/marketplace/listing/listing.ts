import { Component, effect, inject, resource, signal, untracked } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ListingResponse } from '../../../api/generated/models';
import { ListingApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { ConfirmDialog, ConfirmDialogData } from '../../../shared/confirm-dialog/confirm-dialog';
import { EmptyState } from '../../../shared/empty-state/empty-state';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { StatusChip, StatusTone } from '../../../shared/status-chip/status-chip';
import { countryOptions } from '../../../shared/countries';
import { ListingLogo } from './listing-logo';

type Status = ListingResponse['status'];
type Step = 'submit' | 'withdraw' | 'takeDown' | 'putBack';

const STATUS: Record<Status, { label: string; tone: StatusTone; text: string }> = {
  DRAFT: {
    label: 'Draft',
    tone: 'neutral',
    text: 'Only you can see this. Fill it in, save it, then send it to us for a check.',
  },
  IN_REVIEW: {
    label: 'In review',
    tone: 'waiting',
    text: 'We are checking your company. Buyers find you once we have finished. To change something, withdraw the listing first.',
  },
  LISTED: {
    label: 'Public',
    tone: 'success',
    text: 'Buyers and their AI assistants can find your products. Changes on this page are public as soon as you save them.',
  },
  UNLISTED: {
    label: 'Taken down',
    tone: 'neutral',
    text: 'Buyers can’t find you now. You can put the listing back at any time.',
  },
  SUSPENDED: {
    label: 'Suspended',
    tone: 'danger',
    text: 'We took this listing down. Contact us to solve it.',
  },
};

const DONE: Record<Step, string> = {
  submit: 'Sent for review.',
  withdraw: 'Withdrawn. You can change it again.',
  takeDown: 'Taken down. Buyers no longer find you.',
  putBack: 'Your listing is public again.',
};

/** The supplier's public listing: who they are, what buyers see, and whether it is public. */
@Component({
  selector: 'app-listing',
  imports: [
    EmptyState,
    ListingLogo,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    PageHeader,
    Panel,
    ReactiveFormsModule,
    RouterLink,
    StatusChip,
  ],
  templateUrl: './listing.html',
  styleUrl: './listing.scss',
})
export class Listing {
  private readonly api = inject(ListingApi);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);

  protected readonly countries = countryOptions();
  protected readonly status = STATUS;
  protected readonly listing = resource({ loader: () => this.api.getListing() });
  protected readonly busy = signal(false);
  /** Someone else saved the listing after it was loaded. */
  protected readonly stale = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly form = new FormGroup({
    name: text(100, Validators.required, Validators.minLength(2)),
    website: text(200),
    registrationNumber: text(60),
    summary: text(1000),
    city: text(100),
    country: text(2),
    contactEmail: text(254, Validators.email),
    pricesVisible: new FormControl(false, { nonNullable: true }),
    stockVisible: new FormControl(false, { nonNullable: true }),
    locationsVisible: new FormControl(false, { nonNullable: true }),
    visitorsAllowed: new FormControl(false, { nonNullable: true }),
    visitorsSeePrices: new FormControl(false, { nonNullable: true }),
  });

  constructor() {
    effect(() => {
      if (this.listing.hasValue()) {
        const loaded = this.listing.value();
        untracked(() => this.show(loaded));
      }
    });
  }

  /** The route guard asks before leaving with changes that are not saved. */
  hasUnsavedChanges(): boolean {
    return this.form.dirty && !this.busy();
  }

  protected reload(): void {
    this.stale.set(false);
    this.error.set(null);
    this.listing.reload();
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const orNull = (value: string) => value.trim() || null;
    await this.run(
      (version) =>
        this.api.saveListing({
          body: {
            name: v.name.trim(),
            website: orNull(v.website),
            registrationNumber: orNull(v.registrationNumber),
            summary: orNull(v.summary),
            city: orNull(v.city),
            country: orNull(v.country),
            contactEmail: orNull(v.contactEmail),
            pricesVisible: v.pricesVisible,
            stockVisible: v.stockVisible,
            locationsVisible: v.locationsVisible,
            visitorsAllowed: v.visitorsAllowed,
            visitorsSeePrices: v.visitorsSeePrices,
            version,
          },
        }),
      'Saved your listing.',
    );
  }

  protected async step(step: Step): Promise<void> {
    if (step === 'takeDown' && !(await this.confirmTakeDown())) {
      return;
    }
    await this.run((version) => {
      const body = { version: version ?? 0 };
      switch (step) {
        case 'submit':
          return this.api.submitListing({ body });
        case 'withdraw':
          return this.api.withdrawListing({ body });
        case 'takeDown':
          return this.api.takeDownListing({ body });
        case 'putBack':
          return this.api.putBackListing({ body });
      }
    }, DONE[step]);
  }

  private async confirmTakeDown(): Promise<boolean> {
    const data: ConfirmDialogData = {
      title: 'Take your listing down?',
      message:
        'Buyers in the marketplace stop finding your products at once. Quotes they already asked for stay in your inbox. You can put the listing back later.',
      confirm: 'Take down',
    };
    return !!(await firstValueFrom(
      this.dialog
        .open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, { data })
        .afterClosed(),
    ));
  }

  private async run(
    call: (version: number | null) => Promise<ListingResponse>,
    done: string,
  ): Promise<void> {
    if (this.busy() || !this.listing.hasValue()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const saved = await call(this.listing.value().version ?? null);
      this.listing.set(saved);
      this.show(saved);
      this.snackBar.open(done, undefined, { duration: 4000 });
    } catch (e) {
      this.showProblem(e);
    } finally {
      this.busy.set(false);
    }
  }

  private show(l: ListingResponse): void {
    this.form.reset({
      name: l.name,
      website: l.website ?? '',
      registrationNumber: l.registrationNumber ?? '',
      summary: l.summary ?? '',
      city: l.city ?? '',
      country: l.country ?? '',
      contactEmail: l.contactEmail ?? '',
      pricesVisible: l.pricesVisible,
      stockVisible: l.stockVisible,
      locationsVisible: l.locationsVisible,
      visitorsAllowed: l.visitorsAllowed,
      visitorsSeePrices: l.visitorsSeePrices,
    });
    if (l.status === 'IN_REVIEW' || l.status === 'SUSPENDED') {
      this.form.disable();
    } else {
      this.form.enable();
    }
  }

  /** A lost update, or a value the server refuses: shown where the supplier can act on it. */
  private showProblem(e: unknown): void {
    const problem = toProblem(e);
    if (problem.status === 409) {
      this.stale.set(true);
      return;
    }
    let placed = problem.fieldErrors.length > 0;
    for (const { field, message } of problem.fieldErrors) {
      const control = this.form.get(field);
      if (control) {
        control.setErrors({ server: message });
        control.markAsTouched();
      } else {
        placed = false;
      }
    }
    this.error.set(placed ? 'Check the marked fields. Nothing was changed.' : problem.detail);
  }
}

function text(max: number, ...more: ReturnType<typeof Validators.maxLength>[]) {
  return new FormControl('', {
    nonNullable: true,
    validators: [Validators.maxLength(max), ...more],
  });
}
