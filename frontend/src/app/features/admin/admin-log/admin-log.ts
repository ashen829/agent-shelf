import { Component, computed, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { AdminApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { EmptyState } from '../../../shared/empty-state/empty-state';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { actionLabel, exactTime } from '../admin-labels';

const PAGE_SIZE = 25;

/** Everything staff did, newest first. Nobody can change it, not even through this page. */
@Component({
  selector: 'app-admin-log',
  imports: [
    EmptyState,
    MatButtonModule,
    MatPaginatorModule,
    MatProgressBarModule,
    PageHeader,
    Panel,
  ],
  templateUrl: './admin-log.html',
  styleUrl: './admin-log.scss',
})
export class AdminLog {
  private readonly api = inject(AdminApi);

  protected readonly actionLabel = actionLabel;
  protected readonly exactTime = exactTime;
  protected readonly pageSize = PAGE_SIZE;
  protected readonly page = signal(0);
  protected readonly log = resource({
    params: () => ({ page: this.page(), size: PAGE_SIZE }),
    loader: ({ params }) => this.api.listAdminActions(params),
  });
  protected readonly error = computed(() => {
    const error = this.log.error();
    return error ? toProblem(error).detail : null;
  });
}
