import { Component, inject } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';

export interface ReasonDialogData {
  title: string;
  message: string;
  /** Who reads the reason. */
  hint: string;
  confirm: string;
  /** The reason can be left empty: the dialog then closes with ''. */
  optional?: boolean;
}

const MAX_LENGTH = 1000;

/** A question that needs a written reason. Closes with the reason, or nothing when cancelled. */
@Component({
  selector: 'app-reason-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
  ],
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <form (submit)="$event.preventDefault(); confirm()">
      <mat-dialog-content>
        <p>{{ data.message }}</p>
        <mat-form-field class="reason">
          <mat-label>{{ data.optional ? 'Reason (optional)' : 'Reason' }}</mat-label>
          <textarea matInput rows="4" [formControl]="reason" [maxlength]="maxLength"></textarea>
          <mat-hint>{{ data.hint }}</mat-hint>
          @if (reason.invalid) {
            <mat-error>Write a reason.</mat-error>
          }
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <!-- Without a value it would close with an empty text, which is an answer here. -->
        <button mat-button type="button" [mat-dialog-close]="undefined">Cancel</button>
        <button mat-flat-button type="submit">{{ data.confirm }}</button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `
    p {
      margin: 0 0 var(--app-space-4);
    }
    .reason {
      width: 100%;
    }
  `,
})
export class ReasonDialog {
  protected readonly data = inject<ReasonDialogData>(MAT_DIALOG_DATA);
  private readonly dialog = inject<MatDialogRef<ReasonDialog, string>>(MatDialogRef);

  protected readonly maxLength = MAX_LENGTH;
  protected readonly reason = new FormControl('', {
    nonNullable: true,
    validators: this.data.optional ? [] : [Validators.required, Validators.pattern(/\S/)],
  });

  protected confirm(): void {
    if (this.reason.invalid) {
      this.reason.markAsTouched();
      return;
    }
    this.dialog.close(this.reason.value.trim());
  }
}
