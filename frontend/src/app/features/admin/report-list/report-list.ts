import { Component, computed, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialog } from '@angular/material/dialog';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ReportResponse } from '../../../api/generated/models';
import { ReportsApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { EmptyState } from '../../../shared/empty-state/empty-state';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { ReasonDialog, ReasonDialogData } from '../../../shared/reason-dialog/reason-dialog';
import { StatusChip } from '../../../shared/status-chip/status-chip';
import { relativeTime } from '../../../shared/time';
import { REPORT_REASONS } from '../admin-labels';

const PAGE_SIZE = 25;

/**
 * What buyers told us about suppliers. The details are strangers' text, shown as plain text.
 * Closing one records what was done; suspending is a separate step on the listing or the buyer.
 */
@Component({
  selector: 'app-report-list',
  imports: [
    EmptyState,
    MatButtonModule,
    MatButtonToggleModule,
    MatPaginatorModule,
    MatProgressBarModule,
    PageHeader,
    Panel,
    RouterLink,
    StatusChip,
  ],
  templateUrl: './report-list.html',
  styleUrl: '../queue.scss',
})
export class ReportList {
  private readonly api = inject(ReportsApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly pageSize = PAGE_SIZE;
  protected readonly reasons = REPORT_REASONS;
  protected readonly relativeTime = relativeTime;
  protected readonly query = signal({ closed: false, page: 0 });
  protected readonly reports = resource({
    params: () => this.query(),
    loader: ({ params }) => this.api.listReports({ ...params, size: PAGE_SIZE }),
  });
  protected readonly loadError = computed(() => {
    const error = this.reports.error();
    return error ? toProblem(error).detail : null;
  });
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected show(closed: boolean): void {
    this.query.set({ closed, page: 0 });
  }

  protected changePage(page: number): void {
    this.query.update((q) => ({ ...q, page }));
  }

  protected async close(report: ReportResponse): Promise<void> {
    const note = await firstValueFrom(
      this.dialog
        .open<ReasonDialog, ReasonDialogData, string>(ReasonDialog, {
          data: {
            title: 'Close this report?',
            message: 'Write what you found and what you did about it.',
            hint: 'Only staff read this, in the log',
            confirm: 'Close report',
          },
          width: '520px',
        })
        .afterClosed(),
    );
    if (note) {
      await this.act(
        () => this.api.closeReport({ id: report.id, body: { version: report.version, note } }),
        'The report is closed.',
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
      this.reports.reload();
      this.snackBar.open(done, undefined, { duration: 4000 });
    } catch (e) {
      this.error.set(toProblem(e).detail);
    } finally {
      this.busy.set(false);
    }
  }
}
