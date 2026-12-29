import { Location } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { BuyerStore } from '../../../core/buyer/buyer-store';
import { SiteInfo } from '../../../core/site/site-info';
import { Brand } from '../../../shared/brand/brand';
import { PrivacyNote } from '../../../shared/privacy-note';
import { MISSING_LINK, PasswordForm } from '../../auth/password-form/password-form';

/**
 * Opened from a buyer's sign-up email: choosing a password creates the account. The token is in the
 * part of the address after "#", which is never sent to a server, and is taken out of the address
 * bar at once.
 */
@Component({
  selector: 'app-buyer-verify',
  imports: [Brand, PrivacyNote, MatButtonModule, PasswordForm, RouterLink],
  templateUrl: './buyer-verify.html',
  styleUrl: '../../auth/auth-page.scss',
})
export class BuyerVerify {
  private readonly store = inject(BuyerStore);

  protected readonly token = inject(ActivatedRoute).snapshot.fragment?.trim() ?? '';
  protected readonly missing = MISSING_LINK;
  /** The form waits for it: without it we wouldn't know what there is to accept. */
  protected readonly info = inject(SiteInfo);
  protected readonly terms = computed(() => {
    const text = this.info.site()?.buyerTerms;
    return text ? { ...text, name: 'buyer terms' } : null;
  });
  protected readonly done = signal(false);

  constructor() {
    void this.info.load();
    inject(Location).replaceState('/buyer/verify-email');
  }

  protected readonly save = async (
    password: string,
    termsVersion: string | null,
  ): Promise<void> => {
    await this.store.verifyEmail(this.token, password, termsVersion);
    this.done.set(true);
  };
}
