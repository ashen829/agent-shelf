import { Component, inject, input, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router, RouterLink } from '@angular/router';
import { buyerReturnUrl } from '../../../core/auth/return-url';
import { BuyerStore } from '../../../core/buyer/buyer-store';
import { Brand } from '../../../shared/brand/brand';
import { loginErrorMessage } from '../../auth/login/login';

@Component({
  selector: 'app-buyer-login',
  imports: [
    Brand,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    RouterLink,
  ],
  templateUrl: './buyer-login.html',
  styleUrl: '../../auth/auth-page.scss',
})
export class BuyerLogin {
  /** Bound from the `?returnUrl=` query parameter. */
  readonly returnUrl = input<string>();

  private readonly store = inject(BuyerStore);
  private readonly router = inject(Router);

  protected readonly form = new FormGroup({
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email, Validators.maxLength(254)],
    }),
    password: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(128)],
    }),
  });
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
      const { email, password } = this.form.getRawValue();
      await this.store.login(email, password);
      await this.router.navigateByUrl(buyerReturnUrl(this.returnUrl()));
    } catch (e) {
      this.error.set(loginErrorMessage(e));
    } finally {
      this.submitting.set(false);
    }
  }
}
