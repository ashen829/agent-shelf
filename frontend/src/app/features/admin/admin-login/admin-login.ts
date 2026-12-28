import { Component, inject, input, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router } from '@angular/router';
import { AdminStore } from '../../../core/admin/admin-store';
import { adminReturnUrl } from '../../../core/auth/return-url';
import { Brand } from '../../../shared/brand/brand';
import { loginErrorMessage } from '../../auth/login/login';

/** Staff sign in twice over: their password, then the code we email them (ADR 0029). */
@Component({
  selector: 'app-admin-login',
  imports: [Brand, MatButtonModule, MatFormFieldModule, MatInputModule, ReactiveFormsModule],
  templateUrl: './admin-login.html',
  styleUrl: '../../auth/auth-page.scss',
})
export class AdminLogin {
  /** Bound from the `?returnUrl=` query parameter. */
  readonly returnUrl = input<string>();

  private readonly store = inject(AdminStore);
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
  protected readonly code = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.pattern(/^\s*\d{6}\s*$/)],
  });

  /** Set after the password was right. Only ever in memory. */
  protected readonly token = signal<string | null>(null);
  protected readonly submitting = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async start(): Promise<void> {
    if (this.form.invalid || this.submitting()) {
      this.form.markAllAsTouched();
      return;
    }
    await this.send(async () => {
      const { email, password } = this.form.getRawValue();
      this.token.set(await this.store.start(email, password));
      this.form.controls.password.reset();
      this.code.reset();
    });
  }

  protected async finish(token: string): Promise<void> {
    if (this.code.invalid || this.submitting()) {
      this.code.markAsTouched();
      return;
    }
    await this.send(async () => {
      await this.store.finish(token, this.code.value.trim());
      await this.router.navigateByUrl(adminReturnUrl(this.returnUrl()));
    });
  }

  protected startAgain(): void {
    this.token.set(null);
    this.error.set(null);
  }

  private async send(call: () => Promise<void>): Promise<void> {
    this.submitting.set(true);
    this.error.set(null);
    try {
      await call();
    } catch (e) {
      this.error.set(loginErrorMessage(e));
    } finally {
      this.submitting.set(false);
    }
  }
}
