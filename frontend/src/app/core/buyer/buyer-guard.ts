import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { BuyerStore } from './buyer-store';

/** Pages of signed-in buyers. */
export const buyerGuard: CanActivateFn = async (_route, state) => {
  const router = inject(Router);
  return (
    (await inject(BuyerStore).refresh()) ||
    router.createUrlTree(['/buyer/login'], { queryParams: { returnUrl: state.url } })
  );
};
