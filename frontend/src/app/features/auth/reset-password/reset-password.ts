import { Location } from '@angular/common';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Audience, PATHS, TAGLINES } from '../../../core/auth/audience';
import { AuthStore } from '../../../core/auth/auth-store';
import { BuyerStore } from '../../../core/buyer/buyer-store';
import { Brand } from '../../../shared/brand/brand';
import { MISSING_LINK, PasswordForm } from '../password-form/password-form';

/**
 * Opened from the "choose a new password" email. The token is in the part of the address after "#",
 * which is never sent to a server, and is taken out of the address bar at once.
 */
@Component({
  selector: 'app-reset-password',
  imports: [Brand, MatButtonModule, PasswordForm, RouterLink],
  templateUrl: './reset-password.html',
  styleUrl: '../auth-page.scss',
})
export class ResetPassword implements OnInit {
  /** Bound from the route's data. */
  readonly audience = input<Audience>('supplier');

  private readonly suppliers = inject(AuthStore);
  private readonly buyers = inject(BuyerStore);
  private readonly location = inject(Location);

  protected readonly token = inject(ActivatedRoute).snapshot.fragment?.trim() ?? '';
  protected readonly missing = MISSING_LINK;
  protected readonly tagline = computed(() => TAGLINES[this.audience()]);
  protected readonly paths = computed(() => PATHS[this.audience()]);
  protected readonly done = signal(false);

  ngOnInit(): void {
    this.location.replaceState(this.paths() + '/reset-password');
  }

  protected readonly save = async (password: string): Promise<void> => {
    const store = this.audience() === 'buyer' ? this.buyers : this.suppliers;
    await store.resetPassword(this.token, password);
    this.done.set(true);
  };
}
