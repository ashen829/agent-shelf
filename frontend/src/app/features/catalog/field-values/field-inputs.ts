import { Component, input } from '@angular/core';
import { ReactiveFormsModule } from '@angular/forms';
import { provideLocalDateAdapter } from './local-date-adapter';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { CategoryFieldDto } from '../../../api/generated/models';
import { FieldValuesGroup } from './field-values';

/** The inputs for a category's fields, one control per field type. */
@Component({
  selector: 'app-field-inputs',
  imports: [
    MatDatepickerModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
  ],
  providers: [provideLocalDateAdapter()],
  templateUrl: './field-inputs.html',
  styleUrl: './field-inputs.scss',
})
export class FieldInputs {
  readonly fields = input.required<readonly CategoryFieldDto[]>();
  readonly group = input.required<FieldValuesGroup>();
}
