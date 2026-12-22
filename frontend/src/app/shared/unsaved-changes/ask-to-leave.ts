import { Injector } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { ConfirmDialog, ConfirmDialogData } from '../confirm-dialog/confirm-dialog';

/**
 * Asks whether to leave a form that has unsaved changes. Kept apart from the route guard so the
 * dialog code is loaded only when someone actually leaves a changed form.
 */
export async function askToLeave(injector: Injector): Promise<boolean> {
  const data: ConfirmDialogData = {
    title: 'Leave without saving?',
    message: 'You have changes that are not saved. If you leave now, they are lost.',
    confirm: 'Leave page',
  };
  const dialog = injector.get(MatDialog);
  const leave = await firstValueFrom(
    dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, { data }).afterClosed(),
  );
  return leave === true;
}
