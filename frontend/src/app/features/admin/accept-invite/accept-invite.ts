import { Location } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AdminStore } from '../../../core/admin/admin-store';
import { Brand } from '../../../shared/brand/brand';
import { MISSING_LINK, PasswordForm } from '../../auth/password-form/password-form';

/**
 * Opened from an admin's invitation: choose a password. The token is in the part of the address
 * after "#", which is never sent to a server, and is taken out of the address bar at once.
 */
@Component({
  selector: 'app-accept-invite',
  imports: [Brand, MatButtonModule, PasswordForm, RouterLink],
  templateUrl: './accept-invite.html',
  styleUrl: '../../auth/auth-page.scss',
})
export class AcceptInvite {
  private readonly store = inject(AdminStore);

  protected readonly token = inject(ActivatedRoute).snapshot.fragment?.trim() ?? '';
  protected readonly missing = MISSING_LINK;
  protected readonly done = signal(false);

  constructor() {
    inject(Location).replaceState('/admin/accept-invite');
  }

  protected readonly save = async (password: string): Promise<void> => {
    await this.store.acceptInvite(this.token, password);
    this.done.set(true);
  };
}
