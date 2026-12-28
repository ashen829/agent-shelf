import { FormControl, FormGroup, Validators } from '@angular/forms';
import { Problem } from '../../core/errors/problem';

const text = () =>
  new FormControl('', {
    nonNullable: true,
    validators: [
      Validators.required,
      Validators.minLength(2),
      Validators.maxLength(100),
      Validators.pattern(/\S.*\S/),
    ],
  });

/** Who the buyer is: the same three fields at sign-up and on the account page. */
export function profileControls() {
  return {
    companyName: text(),
    contactName: text(),
    country: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  };
}

/** Puts the server's field errors under their inputs. Returns the message for above the form. */
export function showFieldErrors(form: FormGroup, problem: Problem): string | null {
  let shown = 0;
  for (const { field, message } of problem.fieldErrors) {
    const control = form.get(field);
    if (control) {
      control.setErrors({ ...control.errors, server: message });
      control.markAsTouched();
      shown++;
    }
  }
  return shown > 0 && shown === problem.fieldErrors.length ? null : problem.detail;
}
