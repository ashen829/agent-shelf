import { Component, computed, inject, resource, signal, viewChild } from '@angular/core';
import {
  FormControl,
  FormGroup,
  FormGroupDirective,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { firstValueFrom } from 'rxjs';
import { AdminResponse } from '../../../api/generated/models';
import { AdminApi } from '../../../api/generated/services';
import { AdminStore } from '../../../core/admin/admin-store';
import { toProblem } from '../../../core/errors/problem';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { ReasonDialog, ReasonDialogData } from '../../../shared/reason-dialog/reason-dialog';
import { StatusChip, StatusTone } from '../../../shared/status-chip/status-chip';

const PAGE_SIZE = 25;

const STATUS: Record<AdminResponse['status'], { label: string; tone: StatusTone }> = {
  INVITED: { label: 'Invited', tone: 'waiting' },
  ACTIVE: { label: 'Active', tone: 'success' },
  DISABLED: { label: 'Disabled', tone: 'neutral' },
};

/** Who may use this console. Everyone here can do everything, so keep the list short. */
@Component({
  selector: 'app-admin-team',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatProgressBarModule,
    PageHeader,
    Panel,
    ReactiveFormsModule,
    StatusChip,
  ],
  templateUrl: './admin-team.html',
  styleUrl: './admin-team.scss',
})
export class AdminTeam {
  private readonly api = inject(AdminApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly formDirective = viewChild(FormGroupDirective);

  protected readonly me = inject(AdminStore).admin;
  protected readonly status = STATUS;
  protected readonly pageSize = PAGE_SIZE;
  protected readonly page = signal(0);
  protected readonly admins = resource({
    params: () => ({ page: this.page(), size: PAGE_SIZE }),
    loader: ({ params }) => this.api.listAdmins(params),
  });
  protected readonly loadError = computed(() => {
    const error = this.admins.error();
    return error ? toProblem(error).detail : null;
  });

  protected readonly form = new FormGroup({
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email, Validators.maxLength(254)],
    }),
  });
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async invite(email: string): Promise<void> {
    await this.send(async () => {
      await this.api.inviteAdmin({ body: { email } });
      this.formDirective()?.resetForm();
    }, `Invitation sent to ${email}.`);
  }

  protected async submit(): Promise<void> {
    if (this.form.valid) {
      await this.invite(this.form.controls.email.value);
    }
  }

  protected async disable(admin: AdminResponse): Promise<void> {
    const reason = await firstValueFrom(
      this.dialog
        .open<ReasonDialog, ReasonDialogData, string>(ReasonDialog, {
          data: {
            title: `Disable ${admin.email}?`,
            message: 'They are signed out now and can’t sign in again without a new invitation.',
            hint: 'Only staff read this, in the log',
            confirm: 'Disable',
          },
          width: '520px',
        })
        .afterClosed(),
    );
    if (reason) {
      await this.send(
        () => this.api.disableAdmin({ id: admin.id, body: { reason } }),
        `${admin.email} is disabled.`,
      );
    }
  }

  private async send(call: () => Promise<void>, done: string): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await call();
      this.admins.reload();
      this.snackBar.open(done, undefined, { duration: 4000 });
    } catch (e) {
      this.error.set(toProblem(e).detail);
    } finally {
      this.busy.set(false);
    }
  }
}
