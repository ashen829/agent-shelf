import { inject } from '@angular/core';
import { CanActivateFn } from '@angular/router';
import { AuthStore } from './auth-store';

/**
 * Runs before every page of the app, but not of the website: finds out who is signed in, which also
 * gets the CSRF cookie that forms need.
 */
export const sessionGuard: CanActivateFn = async () => {
  await inject(AuthStore).load();
  return true;
};
