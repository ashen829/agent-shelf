import { inject } from '@angular/core';
import { CanDeactivateFn } from '@angular/router';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { ConfirmDialog, ConfirmDialogData } from '../confirm-dialog/confirm-dialog';

/** A page with a form that can have changes the user has not saved yet. */
export interface HasUnsavedChanges {
  hasUnsavedChanges(): boolean;
}

/** Asks before the user leaves a form with unsaved changes. */
export const unsavedChangesGuard: CanDeactivateFn<HasUnsavedChanges> = async (component) => {
  if (!component.hasUnsavedChanges()) {
    return true;
  }
  const data: ConfirmDialogData = {
    title: 'Leave without saving?',
    message: 'You have changes that are not saved. If you leave now, they are lost.',
    confirm: 'Leave page',
  };
  const dialog = inject(MatDialog);
  const leave = await firstValueFrom(
    dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, { data }).afterClosed(),
  );
  return leave === true;
};
