import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AdminStore } from './admin-store';

/** Pages of the staff console. Asks the backend each time it is opened: sessions here are short. */
export const adminGuard: CanActivateFn = async (_route, state) => {
  const router = inject(Router);
  return (
    (await inject(AdminStore).refresh()) ||
    router.createUrlTree(['/admin/login'], { queryParams: { returnUrl: state.url } })
  );
};
