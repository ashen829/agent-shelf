import { Component, input, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TermsResponse } from '../../../api/generated/models';
import { toProblem } from '../../../core/errors/problem';
import { maxUtf8Bytes } from '../signup/validators';

/** A text the person must accept to go on. */
export interface TermsToAccept extends TermsResponse {
  name: string;
}

export const MISSING_LINK = 'This link is incomplete. Open the link from the email again.';

/**
 * One field to choose a password, on every page an emailed link opens. The page passes `save`; when
 * it fails, its message is shown here and the person can try again.
 */
@Component({
  selector: 'app-password-form',
  imports: [
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
  ],
  templateUrl: './password-form.html',
  styleUrl: './password-form.scss',
})
export class PasswordForm {
  readonly save =
    input.required<(password: string, termsVersion: string | null) => Promise<void>>();
  readonly terms = input<TermsToAccept | null>(null);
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
  protected readonly accepted = new FormControl(false, { nonNullable: true });
  /** Tried to go on without accepting. */
  protected readonly mustAccept = signal(false);
  protected readonly submitting = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async submit(): Promise<void> {
    const refused = this.terms() !== null && !this.accepted.value;
    this.mustAccept.set(refused);
    if (this.password.invalid || refused || this.submitting()) {
      this.password.markAsTouched();
      return;
    }
    this.submitting.set(true);
    this.error.set(null);
    try {
      await this.save()(this.password.value, this.terms()?.version ?? null);
    } catch (e) {
      const problem = toProblem(e);
      const field = problem.fieldErrors.find((f) => f.field === 'password');
      this.error.set(field ? `Your password ${field.message}.` : problem.detail);
    } finally {
      this.submitting.set(false);
    }
  }
}
