import { inject, Injector } from '@angular/core';
import { CanDeactivateFn } from '@angular/router';

/** A page with a form that can have changes the user has not saved yet. */
export interface HasUnsavedChanges {
  hasUnsavedChanges(): boolean;
}

/**
 * Asks before the user leaves a form with unsaved changes. The dialog is loaded on demand: this
 * file is part of the first download, so it must stay small (ADR 0019).
 */
export const unsavedChangesGuard: CanDeactivateFn<HasUnsavedChanges> = async (component) => {
  if (!component.hasUnsavedChanges()) {
    return true;
  }
  const injector = inject(Injector);
  const { askToLeave } = await import('./ask-to-leave');
  return askToLeave(injector);
};
