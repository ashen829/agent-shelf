import { Component, computed, inject, input, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { RouterLink } from '@angular/router';
import { Audience, PATHS, TAGLINES } from '../../../core/auth/audience';
import { AuthStore } from '../../../core/auth/auth-store';
import { BuyerStore } from '../../../core/buyer/buyer-store';
import { toProblem } from '../../../core/errors/problem';
import { Brand } from '../../../shared/brand/brand';

/** Asks for a link to choose a new password. The answer never tells whether there is an account. */
@Component({
  selector: 'app-forgot-password',
  imports: [
    Brand,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    RouterLink,
  ],
  templateUrl: './forgot-password.html',
  styleUrl: '../auth-page.scss',
})
export class ForgotPassword {
  /** Bound from the route's data. */
  readonly audience = input<Audience>('supplier');

  private readonly suppliers = inject(AuthStore);
  private readonly buyers = inject(BuyerStore);

  protected readonly tagline = computed(() => TAGLINES[this.audience()]);
  protected readonly login = computed(() => PATHS[this.audience()] + '/login');
  protected readonly email = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.email, Validators.maxLength(254)],
  });
  /** Where a link was sent if there is an account, once the form is accepted. */
  protected readonly sentTo = signal<string | null>(null);
  protected readonly submitting = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async submit(): Promise<void> {
    if (this.email.invalid || this.submitting()) {
      this.email.markAsTouched();
      return;
    }
    this.submitting.set(true);
    this.error.set(null);
    const email = this.email.value.trim();
    try {
      await (this.audience() === 'buyer' ? this.buyers : this.suppliers).forgotPassword(email);
      this.sentTo.set(email);
    } catch (e) {
      const problem = toProblem(e);
      const field = problem.fieldErrors.find((f) => f.field === 'email');
      this.error.set(field ? 'Enter a valid email address.' : problem.detail);
    } finally {
      this.submitting.set(false);
    }
  }
}
