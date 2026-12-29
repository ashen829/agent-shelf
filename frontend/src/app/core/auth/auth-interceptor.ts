import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { EXPECTS_UNAUTHENTICATED } from './auth-context';
import { AuthStore } from './auth-store';

/** When the session has expired, the next API call returns 401: go to the login page. */
export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const store = inject(AuthStore);
  const router = inject(Router);
  return next(request).pipe(
    catchError((error: unknown) => {
      if (
        error instanceof HttpErrorResponse &&
        error.status === 401 &&
        !request.context.get(EXPECTS_UNAUTHENTICATED)
      ) {
        const login = loginPage(request.url);
        if (login === '/login') {
          store.clear();
        }
        void router.navigate([login], {
          queryParams: { returnUrl: router.url },
        });
      }
      return throwError(() => error);
    }),
  );
};

/** Staff and buyers have a login of their own. */
function loginPage(url: string): string {
  if (url.includes('/api/v1/admin/')) {
    return '/admin/login';
  }
  return /\/api\/v1\/(buyer|chats)(\/|$)/.test(url) ? '/buyer/login' : '/login';
}
