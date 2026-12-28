import { Component, computed, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { firstValueFrom } from 'rxjs';
import { ConnectionResponse } from '../../../api/generated/models';
import { ConnectionsApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { ConfirmDialog, ConfirmDialogData } from '../../../shared/confirm-dialog/confirm-dialog';
import { Panel } from '../../../shared/panel/panel';
import { relativeTime } from '../../../shared/time';
import { scopeLabel } from '../scopes';

/** The assistants that may use this account. There are never more than 20, so one page is all. */
@Component({
  selector: 'app-buyer-connections',
  imports: [MatButtonModule, MatProgressBarModule, Panel],
  templateUrl: './buyer-connections.html',
  styleUrl: './buyer-connections.scss',
})
export class BuyerConnections {
  private readonly api = inject(ConnectionsApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly label = scopeLabel;
  protected readonly time = relativeTime;
  protected readonly connections = resource({
    loader: () => this.api.listConnections({ page: 0, size: 20 }),
  });
  protected readonly loadError = computed(() => {
    const error = this.connections.error();
    return error ? toProblem(error).detail : null;
  });
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async end(connection: ConnectionResponse): Promise<void> {
    const confirmed = await firstValueFrom(
      this.dialog
        .open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
          data: {
            title: `Disconnect ${connection.assistant}?`,
            message:
              'It can’t use your account from now on. Quotes it already asked for stay with the suppliers.',
            confirm: 'Disconnect',
          },
          width: '480px',
        })
        .afterClosed(),
    );
    if (!confirmed || this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.api.endConnection({ id: connection.id });
      this.snackBar.open(`${connection.assistant} is disconnected.`, undefined, {
        duration: 4000,
      });
    } catch (e) {
      this.error.set(toProblem(e).detail);
    } finally {
      this.busy.set(false);
      this.connections.reload();
    }
  }
}
