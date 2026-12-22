import { Component, computed, input, output } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { provideLocalDateAdapter } from './local-date-adapter';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { CategoryFieldDto } from '../../../api/generated/models';
import { FieldFilters, filterableFields, RangeFilter } from './field-filters';
import { parseIsoDate, toIsoDate } from './field-values';

const NUMBER = /^\s*[+-]?\d{1,15}(\.\d{1,6})?\s*$/;

type Value = string | string[] | Date | null;

/**
 * Filters on a category's fields for the product list. Changes apply with the Apply button, so
 * the list doesn't reload on every keystroke.
 */
@Component({
  selector: 'app-field-filters-panel',
  imports: [
    MatButtonModule,
    MatDatepickerModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
  ],
  providers: [provideLocalDateAdapter()],
  templateUrl: './field-filters-panel.html',
  styleUrl: './field-filters-panel.scss',
})
export class FieldFiltersPanel {
  readonly fields = input.required<readonly CategoryFieldDto[]>();
  readonly value = input.required<FieldFilters>();
  readonly apply = output<FieldFilters>();

  protected readonly shown = computed(() => filterableFields(this.fields()));
  /** Rebuilt when the fields or the applied filters change, so it always starts from the URL. */
  protected readonly form = computed(() => new FormGroup(controls(this.shown(), this.value())));

  protected isRange(field: CategoryFieldDto): boolean {
    return field.type === 'NUMBER' || field.type === 'DATE';
  }

  protected submit(): void {
    const form = this.form();
    if (form.invalid) {
      form.markAllAsTouched();
      return;
    }
    this.apply.emit(read(this.shown(), form));
  }

  protected clear(): void {
    this.apply.emit({});
  }
}

function controls(
  fields: readonly CategoryFieldDto[],
  value: FieldFilters,
): Record<string, FormControl<Value>> {
  const result: Record<string, FormControl<Value>> = {};
  for (const field of fields) {
    const current = value[field.key];
    switch (field.type) {
      case 'NUMBER':
      case 'DATE': {
        const range = (
          typeof current === 'object' && !Array.isArray(current) ? current : {}
        ) as RangeFilter;
        const toControl = (bound?: string) =>
          field.type === 'DATE'
            ? new FormControl<Value>(parseIsoDate(bound))
            : new FormControl<Value>(bound ?? '', Validators.pattern(NUMBER));
        result[`${field.key}.min`] = toControl(range.min);
        result[`${field.key}.max`] = toControl(range.max);
        break;
      }
      case 'CHOICE':
      case 'MULTI_CHOICE':
        result[field.key] = new FormControl<Value>(
          Array.isArray(current) ? current : typeof current === 'string' ? [current] : [],
        );
        break;
      case 'YES_NO':
        result[field.key] = new FormControl<Value>(
          typeof current === 'boolean' ? String(current) : '',
        );
        break;
      default:
        result[field.key] = new FormControl<Value>(typeof current === 'string' ? current : '');
    }
  }
  return result;
}

function read(
  fields: readonly CategoryFieldDto[],
  form: FormGroup<Record<string, FormControl<Value>>>,
): FieldFilters {
  const filters: FieldFilters = {};
  const text = (value: Value) => (typeof value === 'string' ? value.trim() : '');
  for (const field of fields) {
    switch (field.type) {
      case 'NUMBER':
      case 'DATE': {
        const bound = (value: Value) =>
          value instanceof Date ? toIsoDate(value) : text(value) || undefined;
        const min = bound(form.controls[`${field.key}.min`].value);
        const max = bound(form.controls[`${field.key}.max`].value);
        if (min !== undefined || max !== undefined) {
          filters[field.key] = {
            ...(min !== undefined && { min }),
            ...(max !== undefined && { max }),
          };
        }
        break;
      }
      case 'CHOICE':
      case 'MULTI_CHOICE': {
        const picked = form.controls[field.key].value;
        if (Array.isArray(picked) && picked.length > 0) {
          filters[field.key] = picked;
        }
        break;
      }
      case 'YES_NO': {
        const picked = form.controls[field.key].value;
        if (picked === 'true' || picked === 'false') {
          filters[field.key] = picked === 'true';
        }
        break;
      }
      default: {
        const value = text(form.controls[field.key].value);
        if (value !== '') {
          filters[field.key] = value;
        }
      }
    }
  }
  return filters;
}
