import { Location } from '@angular/common';
import { Component, computed, inject } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthStore } from '../../../core/auth/auth-store';
import { SiteInfo } from '../../../core/site/site-info';
import { Brand } from '../../../shared/brand/brand';
import { PrivacyNote } from '../../../shared/privacy-note';
import { MISSING_LINK, PasswordForm } from '../password-form/password-form';

/**
 * Opened from the sign-up email: choosing a password creates the account and opens the app. The
 * token is in the part of the address after "#", which is never sent to a server, and is taken out
 * of the address bar at once.
 */
@Component({
  selector: 'app-verify-email',
  imports: [Brand, PrivacyNote, PasswordForm, RouterLink],
  templateUrl: './verify-email.html',
  styleUrl: '../auth-page.scss',
})
export class VerifyEmail {
  private readonly store = inject(AuthStore);
  private readonly router = inject(Router);

  protected readonly token = inject(ActivatedRoute).snapshot.fragment?.trim() ?? '';
  protected readonly missing = MISSING_LINK;
  /** The form waits for it: without it we wouldn't know what there is to accept. */
  protected readonly info = inject(SiteInfo);
  protected readonly terms = computed(() => {
    const text = this.info.site()?.supplierAgreement;
    return text ? { ...text, name: 'supplier agreement' } : null;
  });

  constructor() {
    void this.info.load();
    inject(Location).replaceState('/verify-email');
  }

  protected readonly save = async (
    password: string,
    termsVersion: string | null,
  ): Promise<void> => {
    await this.store.verifyEmail(this.token, password, termsVersion);
    await this.router.navigateByUrl('/dashboard');
  };
}
