import {
  Component,
  computed,
  effect,
  inject,
  input,
  OnInit,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { map, startWith } from 'rxjs';
import {
  CategoryFieldDto,
  ColumnProfileDto,
  FieldColumnDto,
  ImportPreviewResponse,
  NewFieldDto,
} from '../../../../api/generated/models';
import { CategoriesApi } from '../../../../api/generated/services';
import { FIELD_TYPES } from '../../categories/category-form/category-fields';
import {
  allowedTypes,
  ColumnTarget,
  fieldTarget,
  fitWarning,
  matchField,
  missingRequired,
  targetKey,
  uniqueKey,
} from './field-columns';

type FieldType = CategoryFieldDto['type'];

type ColumnForm = FormGroup<{
  target: FormControl<ColumnTarget>;
  label: FormControl<string>;
  type: FormControl<FieldType>;
  unit: FormControl<string>;
  required: FormControl<boolean>;
}>;

/** What the start request needs from this section (ADR 0024). */
export interface FieldColumnsValue {
  category: string | null;
  fields: FieldColumnDto[];
  newFields: NewFieldDto[];
}

/**
 * Which file columns fill which custom fields. With the file's category column, each row uses its
 * own category and columns map to fields those categories have; otherwise every row goes into one
 * category, whose fields columns can fill or become.
 */
@Component({
  selector: 'app-import-field-columns',
  imports: [
    MatAutocompleteModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
  ],
  templateUrl: './import-field-columns.html',
  styleUrl: './import-field-columns.scss',
})
export class ImportFieldColumns implements OnInit {
  readonly preview = input.required<ImportPreviewResponse>();
  /** Columns the product fields use: they can't also fill a custom field. */
  readonly usedColumns = input.required<readonly number[]>();
  /** The column the product's category comes from, if the supplier chose one. */
  readonly categoryColumn = input<number | null>(null);

  private readonly categoriesApi = inject(CategoriesApi);

  protected readonly fieldTypes = FIELD_TYPES;
  protected readonly categoryName = new FormControl('', {
    nonNullable: true,
    validators: [Validators.maxLength(100)],
  });
  protected readonly typedName = toSignal(
    this.categoryName.valueChanges.pipe(
      startWith(''),
      map((name) => name.trim()),
    ),
    { initialValue: '' },
  );
  /** Each row uses its own category from the file's category column. */
  protected readonly perRow = computed(() => this.categoryColumn() !== null);

  private readonly categories = resource({
    loader: () => this.categoriesApi.listCategories({ size: 100 }),
  });
  protected readonly categoryNames = computed(() =>
    this.categories.hasValue() ? this.categories.value().items.map((c) => c.name) : [],
  );
  protected readonly nameOptions = computed(() => {
    const typed = this.typedName().toLowerCase();
    return this.categoryNames().filter((n) => n.toLowerCase().includes(typed));
  });

  /** The fields columns can fill: the chosen category's, or every category's for per-row files. */
  private readonly templates = resource({
    params: () => {
      if (!this.categories.hasValue()) {
        return undefined;
      }
      const items = this.categories.value().items;
      if (this.perRow()) {
        return { ids: items.map((c) => c.id) };
      }
      const typed = this.typedName().toLowerCase();
      const match = items.find((c) => c.name.toLowerCase() === typed);
      return { ids: match ? [match.id] : [] };
    },
    loader: async ({ params }) =>
      Promise.all(params.ids.map((id) => this.categoriesApi.getCategory({ id }))),
  });
  /** Fields by key; for per-row files, the first category's label and type for a shared key. */
  protected readonly fields = computed<CategoryFieldDto[]>(() => {
    if (!this.templates.hasValue()) {
      return [];
    }
    const byKey = new Map<string, CategoryFieldDto>();
    for (const template of this.templates.value()) {
      for (const field of template.fields) {
        if (!byKey.has(field.key)) {
          byKey.set(field.key, field);
        }
      }
    }
    return [...byKey.values()];
  });
  /** One category is named that doesn't exist yet: it will be created, with any new fields. */
  protected readonly newCategory = computed(
    () =>
      !this.perRow() &&
      this.typedName() !== '' &&
      !this.categoryNames().some((n) => n.toLowerCase() === this.typedName().toLowerCase()),
  );
  /** New fields need one category for every row. */
  protected readonly canAddFields = computed(() => !this.perRow() && this.typedName() !== '');

  /** A form per column, kept even while a product field uses the column. */
  protected readonly forms: ColumnForm[] = [];
  protected readonly rows = computed(() => {
    const used = new Set(this.usedColumns());
    return this.preview().columns.filter((c) => !used.has(c.index));
  });
  private readonly changed = signal(0);

  ngOnInit(): void {
    for (const column of this.preview().columns) {
      this.forms[column.index] = this.columnForm(column);
    }
    this.bump();
  }

  constructor() {
    // Columns whose header names a field are matched to it, unless the supplier chose already.
    effect(() => {
      const fields = this.fields();
      this.changed();
      for (const column of this.rows()) {
        const form = this.forms[column.index];
        if (!form || form.controls.target.dirty || form.controls.target.value !== 'skip') {
          continue;
        }
        const match = matchField(column.header, fields);
        if (match) {
          form.controls.target.setValue(fieldTarget(match.key));
          this.bump();
        }
      }
    });
    // A field that is no longer offered (another category, or per-row files) is unmatched.
    effect(() => {
      const keys = new Set(this.fields().map((f) => f.key));
      const canAdd = this.canAddFields();
      for (const form of this.forms) {
        const target = form?.controls.target.value;
        const key = target ? targetKey(target) : null;
        if ((key !== null && !keys.has(key)) || (target === 'new' && !canAdd)) {
          form.controls.target.setValue('skip');
          this.bump();
        }
      }
    });
  }

  protected bump(): void {
    this.changed.update((n) => n + 1);
  }

  protected column(index: number): ColumnProfileDto {
    return this.preview().columns[index];
  }

  protected example(index: number): string {
    return this.preview().rows[0]?.values[index] ?? '';
  }

  protected targetOf(index: number): ColumnTarget {
    this.changed();
    return this.forms[index]?.controls.target.value ?? 'skip';
  }

  protected fieldOf(index: number): CategoryFieldDto | undefined {
    const key = targetKey(this.targetOf(index));
    return key === null ? undefined : this.fields().find((f) => f.key === key);
  }

  protected typesFor(column: ColumnProfileDto): FieldType[] {
    return allowedTypes(column);
  }

  protected typeLabel(type: FieldType): string {
    return FIELD_TYPES.find((t) => t.value === type)?.label ?? type;
  }

  /** Warnings shown before starting: required fields without a column, values that won't fit. */
  protected readonly warnings = computed(() => {
    this.changed();
    const filled = new Set<string>();
    const fits: string[] = [];
    for (const column of this.rows()) {
      const field = this.fieldOf(column.index);
      if (field) {
        filled.add(field.key);
        const warning = fitWarning(field, column);
        if (warning) {
          fits.push(warning);
        }
      }
    }
    const required = this.perRow()
      ? []
      : missingRequired(this.fields(), filled).map(
          (f) =>
            `${f.label} is required in ${this.typedName()}: new products without it will be refused.`,
        );
    return [...required, ...fits];
  });

  /** The section's choices for the start request, or null while something is invalid. */
  value(): FieldColumnsValue | null {
    if (this.categoryName.invalid) {
      this.categoryName.markAsTouched();
      return null;
    }
    const fields: FieldColumnDto[] = [];
    const newFields: NewFieldDto[] = [];
    const taken = new Set(this.fields().map((f) => f.key));
    for (const column of this.rows()) {
      const form = this.forms[column.index];
      const target = form.controls.target.value;
      const key = targetKey(target);
      if (key !== null) {
        fields.push({ column: column.index, key });
      } else if (target === 'new') {
        if (form.invalid) {
          form.markAllAsTouched();
          return null;
        }
        const v = form.getRawValue();
        const newKey = uniqueKey(v.label, taken);
        taken.add(newKey);
        newFields.push({
          column: column.index,
          field: {
            key: newKey,
            label: v.label.trim(),
            type: v.type,
            unit: v.type === 'NUMBER' && v.unit.trim() !== '' ? v.unit.trim() : null,
            required: v.required,
            choices: v.type === 'CHOICE' ? column.choices : null,
          },
        });
      }
    }
    const name = this.typedName();
    return { category: this.perRow() || name === '' ? null : name, fields, newFields };
  }

  private columnForm(column: ColumnProfileDto): ColumnForm {
    const label =
      column.header
        .replace(/\p{Cc}/gu, '')
        .trim()
        .slice(0, 100) || `Column ${column.index + 1}`;
    return new FormGroup({
      target: new FormControl<ColumnTarget>('skip', { nonNullable: true }),
      label: new FormControl(label, {
        nonNullable: true,
        validators: [Validators.required, Validators.maxLength(100)],
      }),
      type: new FormControl<FieldType>(column.suggestedType, { nonNullable: true }),
      unit: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(30)] }),
      required: new FormControl(false, { nonNullable: true }),
    });
  }
}
