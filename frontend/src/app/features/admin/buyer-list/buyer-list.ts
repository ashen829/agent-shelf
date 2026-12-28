import { Component, computed, inject, input, linkedSignal, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { firstValueFrom } from 'rxjs';
import { AdminBuyerResponse } from '../../../api/generated/models';
import { AdminBuyersApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { EmptyState } from '../../../shared/empty-state/empty-state';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { ReasonDialog, ReasonDialogData } from '../../../shared/reason-dialog/reason-dialog';
import { StatusChip } from '../../../shared/status-chip/status-chip';
import { countryName } from '../../../shared/countries';
import { relativeTime } from '../../../shared/time';

type Status = AdminBuyerResponse['status'];

const PAGE_SIZE = 25;

/** Buyer accounts: look one up, stop it, or let it back in. */
@Component({
  selector: 'app-buyer-list',
  imports: [
    EmptyState,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatProgressBarModule,
    PageHeader,
    Panel,
    StatusChip,
  ],
  templateUrl: './buyer-list.html',
  styleUrl: '../queue.scss',
})
export class BuyerList {
  /** `?search=`, for links from the reports. */
  readonly search = input<string | undefined>();

  private readonly api = inject(AdminBuyersApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly pageSize = PAGE_SIZE;
  protected readonly countryName = countryName;
  protected readonly relativeTime = relativeTime;
  protected readonly query = linkedSignal<{ status: Status | ''; search: string; page: number }>(
    () => ({ status: '', search: this.search() ?? '', page: 0 }),
  );
  protected readonly buyers = resource({
    params: () => this.query(),
    loader: ({ params }) =>
      this.api.listBuyers({
        status: params.status || undefined,
        search: params.search || undefined,
        page: params.page,
        size: PAGE_SIZE,
      }),
  });
  protected readonly loadError = computed(() => {
    const error = this.buyers.error();
    return error ? toProblem(error).detail : null;
  });
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected show(status: Status | ''): void {
    this.query.update((q) => ({ ...q, status, page: 0 }));
  }

  protected find(search: string): void {
    this.query.update((q) => ({ ...q, search: search.trim(), page: 0 }));
  }

  protected changePage(page: number): void {
    this.query.update((q) => ({ ...q, page }));
  }

  protected async decide(buyer: AdminBuyerResponse): Promise<void> {
    const suspend = buyer.status === 'ACTIVE';
    const reason = await firstValueFrom(
      this.dialog
        .open<ReasonDialog, ReasonDialogData, string>(ReasonDialog, {
          data: suspend
            ? {
                title: `Suspend ${buyer.companyName}?`,
                message:
                  'They can’t sign in and their assistants stop working at once. Quotes they asked for stay with the suppliers.',
                hint: 'Only staff read this, in the log',
                confirm: 'Suspend',
              }
            : {
                title: `Lift the suspension of ${buyer.companyName}?`,
                message: 'They can sign in again, and assistants still connected work again.',
                hint: 'Only staff read this, in the log',
                confirm: 'Lift suspension',
              },
          width: '520px',
        })
        .afterClosed(),
    );
    if (reason) {
      const request = { id: buyer.id, body: { version: buyer.version, reason } };
      await this.act(
        () => (suspend ? this.api.suspendBuyer(request) : this.api.liftBuyerSuspension(request)),
        suspend ? `${buyer.companyName} is suspended.` : `${buyer.companyName} can sign in again.`,
      );
    }
  }

  private async act(call: () => Promise<unknown>, done: string): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await call();
      this.buyers.reload();
      this.snackBar.open(done, undefined, { duration: 4000 });
    } catch (e) {
      this.error.set(toProblem(e).detail);
    } finally {
      this.busy.set(false);
    }
  }
}
