import { FormControl, FormGroup, ValidatorFn, Validators } from '@angular/forms';
import { CategoryFieldDto } from '../../../api/generated/models';

/** One value as the form holds it: text, a date, yes/no, or several choices. */
export type FieldControlValue = string | boolean | Date | string[] | null;

/** Values of a category's fields, keyed by field key. */
export type FieldValuesGroup = FormGroup<Record<string, FormControl<FieldControlValue>>>;

/** Same limits as the server (ADR 0020): checked here so the supplier sees them while typing. */
const NUMBER_PATTERN = /^\s*[+-]?\d{1,15}(\.\d{1,6})?\s*$/;

/** "2025-03-31" as a local date at midnight, or null when it isn't one. */
export function parseIsoDate(value: unknown): Date | null {
  if (typeof value !== 'string') {
    return null;
  }
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
  if (!match) {
    return null;
  }
  const [year, month, day] = [Number(match[1]), Number(match[2]) - 1, Number(match[3])];
  const date = new Date(year, month, day);
  return date.getFullYear() === year && date.getMonth() === month && date.getDate() === day
    ? date
    : null;
}

/** A local date as "2025-03-31", whatever the time zone. */
export function toIsoDate(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/** The form's starting value for a field, from the value the API returned. */
export function fromApi(field: CategoryFieldDto, value: unknown): FieldControlValue {
  switch (field.type) {
    case 'YES_NO':
      return typeof value === 'boolean' ? value : null;
    case 'DATE':
      return parseIsoDate(value);
    case 'MULTI_CHOICE':
      return Array.isArray(value) ? value.filter((v): v is string => typeof v === 'string') : [];
    default:
      return typeof value === 'string' ? value : null;
  }
}

/** The value to send, or undefined when the field is not set. */
export function toApi(field: CategoryFieldDto, value: FieldControlValue): unknown {
  switch (field.type) {
    case 'YES_NO':
      return typeof value === 'boolean' ? value : undefined;
    case 'DATE':
      return value instanceof Date ? toIsoDate(value) : undefined;
    case 'MULTI_CHOICE':
      return Array.isArray(value) && value.length > 0 ? value : undefined;
    default: {
      const text = typeof value === 'string' ? value.trim() : '';
      return text === '' ? undefined : text;
    }
  }
}

function validators(field: CategoryFieldDto): ValidatorFn[] {
  const list: ValidatorFn[] = [];
  if (field.required) {
    // Also an empty list for "several choices": Angular treats [] as empty.
    list.push(Validators.required);
  }
  if (field.type === 'TEXT') {
    list.push(Validators.maxLength(500));
  } else if (field.type === 'LONG_TEXT') {
    list.push(Validators.maxLength(5000));
  } else if (field.type === 'NUMBER') {
    list.push(Validators.pattern(NUMBER_PATTERN));
  }
  return list;
}

/**
 * Controls for a template. A field that keeps its key and type keeps the value already typed;
 * otherwise it starts from {@code initial} (the saved product's values).
 */
export function buildControls(
  fields: readonly CategoryFieldDto[],
  initial: Record<string, unknown>,
  current?: { fields: readonly CategoryFieldDto[]; group: FieldValuesGroup },
): Record<string, FormControl<FieldControlValue>> {
  const controls: Record<string, FormControl<FieldControlValue>> = {};
  for (const field of fields) {
    const previous = current?.fields.find((f) => f.key === field.key);
    const control = current?.group.controls[field.key];
    const start =
      previous && control && previous.type === field.type
        ? control.value
        : fromApi(field, initial[field.key]);
    controls[field.key] = new FormControl<FieldControlValue>(start, validators(field));
  }
  return controls;
}

/** The values to send: only set fields, in their API form. */
export function collect(
  fields: readonly CategoryFieldDto[],
  group: FieldValuesGroup,
): Record<string, unknown> {
  const values: Record<string, unknown> = {};
  for (const field of fields) {
    const value = toApi(field, group.controls[field.key]?.value ?? null);
    if (value !== undefined) {
      values[field.key] = value;
    }
  }
  return values;
}

/** Saved values that the new template has no field for: they are removed when saving. */
export function droppedKeys(
  initial: Record<string, unknown>,
  fields: readonly CategoryFieldDto[],
): string[] {
  const keys = new Set(fields.map((f) => f.key));
  return Object.keys(initial).filter((key) => !keys.has(key));
}

/** A field's value as a short text, for lists and warnings. */
export function displayValue(value: unknown): string {
  if (Array.isArray(value)) {
    return value.join(', ');
  }
  if (typeof value === 'boolean') {
    return value ? 'Yes' : 'No';
  }
  return value == null ? '' : String(value);
}
