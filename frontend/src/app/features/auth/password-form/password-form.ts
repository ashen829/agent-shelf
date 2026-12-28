import { Component, input, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { toProblem } from '../../../core/errors/problem';
import { maxUtf8Bytes } from '../signup/validators';

export const MISSING_LINK = 'This link is incomplete. Open the link from the email again.';

/**
 * One field to choose a password, on every page an emailed link opens. The page passes `save`; when
 * it fails, its message is shown here and the person can try again.
 */
@Component({
  selector: 'app-password-form',
  imports: [MatButtonModule, MatFormFieldModule, MatInputModule, ReactiveFormsModule],
  templateUrl: './password-form.html',
  styleUrl: './password-form.scss',
})
export class PasswordForm {
  readonly save = input.required<(password: string) => Promise<void>>();
  readonly action = input('Save password');
  readonly busy = input('Saving…');

  protected readonly password = new FormControl('', {
    nonNullable: true,
    validators: [
      Validators.required,
      Validators.minLength(12),
      Validators.maxLength(64),
      maxUtf8Bytes(72),
    ],
  });
  protected readonly submitting = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async submit(): Promise<void> {
    if (this.password.invalid || this.submitting()) {
      this.password.markAsTouched();
      return;
    }
    this.submitting.set(true);
    this.error.set(null);
    try {
      await this.save()(this.password.value);
    } catch (e) {
      const problem = toProblem(e);
      const field = problem.fieldErrors.find((f) => f.field === 'password');
      this.error.set(field ? `Your password ${field.message}.` : problem.detail);
    } finally {
      this.submitting.set(false);
    }
  }
}
