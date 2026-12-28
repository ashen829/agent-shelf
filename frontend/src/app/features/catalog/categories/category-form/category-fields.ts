import {
  AbstractControl,
  FormArray,
  FormControl,
  FormGroup,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { CategoryFieldDto } from '../../../../api/generated/models';

export type FieldType = CategoryFieldDto['type'];

export const FIELD_TYPES: readonly { value: FieldType; label: string; hint: string }[] = [
  { value: 'TEXT', label: 'Text', hint: 'A short text, up to 500 characters' },
  { value: 'LONG_TEXT', label: 'Long text', hint: 'A paragraph, up to 5,000 characters' },
  { value: 'NUMBER', label: 'Number', hint: 'A number, with an optional unit such as km' },
  { value: 'YES_NO', label: 'Yes or no', hint: 'On or off' },
  { value: 'DATE', label: 'Date', hint: 'A calendar date' },
  { value: 'CHOICE', label: 'One choice', hint: 'Pick one from a list you write' },
  { value: 'MULTI_CHOICE', label: 'Several choices', hint: 'Pick any from a list you write' },
];

export const MAX_FIELDS = 50;
export const MAX_CHOICES = 100;
export const MAX_CHOICE_LENGTH = 100;
const KEY_PATTERN = /^[a-z][a-z0-9_]{0,39}$/;

export function hasChoices(type: FieldType): boolean {
  return type === 'CHOICE' || type === 'MULTI_CHOICE';
}

export type FieldGroup = FormGroup<{
  key: FormControl<string>;
  label: FormControl<string>;
  type: FormControl<FieldType>;
  unit: FormControl<string>;
  required: FormControl<boolean>;
  /** Whether buyers in the marketplace see the field (ADR 0027). */
  marketplaceVisible: FormControl<boolean>;
  /** One choice per line. */
  choices: FormControl<string>;
}>;

/** A form row for one field. A saved field keeps its key: the key is how products refer to it. */
export function fieldGroup(
  field?: CategoryFieldDto,
  locked: boolean = field !== undefined,
): FieldGroup {
  const group: FieldGroup = new FormGroup(
    {
      key: new FormControl(field?.key ?? '', {
        nonNullable: true,
        validators: [Validators.required, Validators.pattern(KEY_PATTERN)],
      }),
      label: new FormControl(field?.label ?? '', {
        nonNullable: true,
        validators: [Validators.required, Validators.maxLength(100)],
      }),
      type: new FormControl<FieldType>(field?.type ?? 'TEXT', { nonNullable: true }),
      unit: new FormControl(field?.unit ?? '', {
        nonNullable: true,
        validators: [Validators.maxLength(30)],
      }),
      required: new FormControl(field?.required ?? false, { nonNullable: true }),
      marketplaceVisible: new FormControl(field?.marketplaceVisible ?? false, {
        nonNullable: true,
      }),
      choices: new FormControl((field?.choices ?? []).join('\n'), { nonNullable: true }),
    },
    { validators: [choicesValid] },
  );
  if (field) {
    if (locked) {
      group.controls.key.disable();
    }
  } else {
    // Until the supplier edits the key by hand, it follows the label: "Fuel type" becomes fuel_type.
    group.controls.label.valueChanges.subscribe((label) => {
      if (!group.controls.key.dirty) {
        group.controls.key.setValue(slug(label));
      }
    });
  }
  return group;
}

/** "Fuel type" becomes "fuel_type": lower-case letters, digits and underscores, up to 40. */
export function slug(label: string): string {
  const base = label
    .normalize('NFKD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 40)
    .replace(/_+$/g, '');
  return /^[a-z]/.test(base) || base === '' ? base : `f_${base}`.slice(0, 40).replace(/_+$/g, '');
}

export function parseChoices(text: string): string[] {
  return text
    .split('\n')
    .map((line) => line.trim())
    .filter((line) => line !== '');
}

/** Choice fields need 1 to 100 different choices of at most 100 characters. */
function choicesValid(control: AbstractControl): ValidationErrors | null {
  const group = control as FieldGroup;
  const { type, choices } = group.controls;
  if (!hasChoices(type.value)) {
    return null;
  }
  const list = parseChoices(choices.value);
  if (list.length === 0) {
    return { choices: 'Add at least one choice, one per line.' };
  }
  if (list.length > MAX_CHOICES) {
    return { choices: `Use at most ${MAX_CHOICES} choices.` };
  }
  if (list.some((choice) => choice.length > MAX_CHOICE_LENGTH)) {
    return { choices: `Keep each choice to ${MAX_CHOICE_LENGTH} characters or fewer.` };
  }
  const seen = new Set<string>();
  for (const choice of list) {
    const lower = choice.toLowerCase();
    if (seen.has(lower)) {
      return { choices: `“${choice}” is listed twice.` };
    }
    seen.add(lower);
  }
  return null;
}

/** No two fields may share a key. */
export function uniqueKeys(control: AbstractControl): ValidationErrors | null {
  const rows = (control as FormArray<FieldGroup>).controls;
  const seen = new Set<string>();
  for (const row of rows) {
    const key = row.controls.key.getRawValue();
    if (key === '') {
      continue;
    }
    if (seen.has(key)) {
      return { duplicateKey: key };
    }
    seen.add(key);
  }
  return null;
}

export function toDto(row: FieldGroup): CategoryFieldDto {
  const v = row.getRawValue();
  return {
    key: v.key.trim(),
    label: v.label.trim(),
    type: v.type,
    unit: v.type === 'NUMBER' && v.unit.trim() !== '' ? v.unit.trim() : null,
    required: v.required,
    marketplaceVisible: v.marketplaceVisible,
    choices: hasChoices(v.type) ? parseChoices(v.choices) : null,
  };
}
