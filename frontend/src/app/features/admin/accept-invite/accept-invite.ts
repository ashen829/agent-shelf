import { Location } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AdminStore } from '../../../core/admin/admin-store';
import { toProblem } from '../../../core/errors/problem';
import { Brand } from '../../../shared/brand/brand';

export const MISSING_INVITE = 'This link is incomplete. Open the link from the email again.';

/**
 * Opened from an admin's invitation: choose a password. The token is in the part of the address
 * after "#", which is never sent to a server, and is taken out of the address bar at once.
 */
@Component({
  selector: 'app-accept-invite',
  imports: [
    Brand,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    RouterLink,
  ],
  templateUrl: './accept-invite.html',
  styleUrl: '../../auth/auth-page.scss',
})
export class AcceptInvite {
  private readonly store = inject(AdminStore);
  protected readonly token = inject(ActivatedRoute).snapshot.fragment?.trim() ?? '';

  protected readonly password = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.minLength(12), Validators.maxLength(64)],
  });
  protected readonly submitting = signal(false);
  protected readonly done = signal(false);
  protected readonly error = signal<string | null>(this.token ? null : MISSING_INVITE);

  constructor() {
    inject(Location).replaceState('/admin/accept-invite');
  }

  protected async submit(): Promise<void> {
    if (this.password.invalid || this.submitting()) {
      this.password.markAsTouched();
      return;
    }
    this.submitting.set(true);
    this.error.set(null);
    try {
      await this.store.acceptInvite(this.token, this.password.value);
      this.done.set(true);
    } catch (e) {
      const problem = toProblem(e);
      const field = problem.fieldErrors.find((f) => f.field === 'password');
      this.error.set(field ? `Your password ${field.message}.` : problem.detail);
    } finally {
      this.submitting.set(false);
    }
  }
}
