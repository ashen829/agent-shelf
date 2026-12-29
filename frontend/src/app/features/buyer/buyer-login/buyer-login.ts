import { Component, inject, input, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router, RouterLink } from '@angular/router';
import { buyerReturnUrl, isOAuthRequest } from '../../../core/auth/return-url';
import { BuyerStore } from '../../../core/buyer/buyer-store';
import { Brand } from '../../../shared/brand/brand';
import { LeaveApp } from '../../../shared/leave-app';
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
export class BuyerLogin implements OnInit {
  /** Bound from the `?returnUrl=` query parameter. */
  readonly returnUrl = input<string>();

  private readonly store = inject(BuyerStore);
  private readonly router = inject(Router);
  private readonly leave = inject(LeaveApp);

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

  /** An assistant that is connecting is told apart, so the buyer knows why they are here. */
  protected readonly connecting = signal(false);

  ngOnInit(): void {
    this.connecting.set(isOAuthRequest(buyerReturnUrl(this.returnUrl())));
  }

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
      await this.next();
    } catch (e) {
      this.error.set(loginErrorMessage(e));
    } finally {
      this.submitting.set(false);
    }
  }

  private async next(): Promise<void> {
    const url = buyerReturnUrl(this.returnUrl());
    if (isOAuthRequest(url)) {
      this.leave.to(url);
    } else {
      await this.router.navigateByUrl(url);
    }
  }
}
