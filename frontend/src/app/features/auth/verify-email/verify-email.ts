import { Location } from '@angular/common';
import { Component, inject } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthStore } from '../../../core/auth/auth-store';
import { Brand } from '../../../shared/brand/brand';
import { MISSING_LINK, PasswordForm } from '../password-form/password-form';

/**
 * Opened from the sign-up email: choosing a password creates the account and opens the app. The
 * token is in the part of the address after "#", which is never sent to a server, and is taken out
 * of the address bar at once.
 */
@Component({
  selector: 'app-verify-email',
  imports: [Brand, PasswordForm, RouterLink],
  templateUrl: './verify-email.html',
  styleUrl: '../auth-page.scss',
})
export class VerifyEmail {
  private readonly store = inject(AuthStore);
  private readonly router = inject(Router);

  protected readonly token = inject(ActivatedRoute).snapshot.fragment?.trim() ?? '';
  protected readonly missing = MISSING_LINK;

  constructor() {
    inject(Location).replaceState('/verify-email');
  }

  protected readonly save = async (password: string): Promise<void> => {
    await this.store.verifyEmail(this.token, password);
    await this.router.navigateByUrl('/dashboard');
  };
}
