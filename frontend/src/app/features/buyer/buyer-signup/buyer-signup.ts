import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { RouterLink } from '@angular/router';
import { BuyerStore } from '../../../core/buyer/buyer-store';
import { toProblem } from '../../../core/errors/problem';
import { Brand } from '../../../shared/brand/brand';
import { maxUtf8Bytes } from '../../auth/signup/validators';
import { BuyerFields } from '../buyer-fields';
import { profileControls, showFieldErrors } from '../buyer-form';

@Component({
  selector: 'app-buyer-signup',
  imports: [
    Brand,
    BuyerFields,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    RouterLink,
  ],
  templateUrl: './buyer-signup.html',
  styleUrl: '../../auth/auth-page.scss',
})
export class BuyerSignup {
  private readonly store = inject(BuyerStore);

  protected readonly form = new FormGroup({
    ...profileControls(),
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email, Validators.maxLength(254)],
    }),
    password: new FormControl('', {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.minLength(12),
        Validators.maxLength(64),
        maxUtf8Bytes(72),
      ],
    }),
  });
  /** Where the link was sent, once the form is accepted. */
  protected readonly sentTo = signal<string | null>(null);
  protected readonly submitting = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async submit(): Promise<void> {
    if (this.form.invalid || this.submitting()) {
      this.form.markAllAsTouched();
      return;
    }
    this.submitting.set(true);
    this.error.set(null);
    try {
      const value = this.form.getRawValue();
      await this.store.signup(value);
      this.sentTo.set(value.email.trim());
    } catch (e) {
      this.error.set(showFieldErrors(this.form, toProblem(e)));
    } finally {
      this.submitting.set(false);
    }
  }
}
