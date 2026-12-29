import { Component, computed, effect, inject, input, resource, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router, RouterLink } from '@angular/router';
import {
  CategoryFieldDto,
  CategorySummaryItem,
  ProductRequest,
  ProductResponse,
} from '../../../api/generated/models';
import { CategoriesApi, ProductsApi } from '../../../api/generated/services';
import { AuthStore } from '../../../core/auth/auth-store';
import { toProblem } from '../../../core/errors/problem';
import { PRICE_PATTERN, trimZeros } from '../../../shared/money';
import { firstValueFrom } from 'rxjs';
import { ConfirmDialog, ConfirmDialogData } from '../../../shared/confirm-dialog/confirm-dialog';
import { FieldInputs } from '../field-values/field-inputs';
import { ProductPhotos } from '../product-photos/product-photos';
import { formatCoordinates, parseCoordinates } from '../location/coordinates';
import {
  buildControls,
  collect,
  displayValue,
  droppedKeys,
  FieldControlValue,
} from '../field-values/field-values';

/** Add a product (no id) or edit one (id from the route). */
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';

@Component({
  selector: 'app-product-form',
  imports: [
    FieldInputs,
    ProductPhotos,
    PageHeader,
    Panel,
    MatAutocompleteModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    ReactiveFormsModule,
    RouterLink,
  ],
  templateUrl: './product-form.html',
  styleUrl: './product-form.scss',
})
export class ProductForm {
  /** Bound from the `:id` route parameter when editing. */
  readonly id = input<string>();

  private readonly api = inject(ProductsApi);
  private readonly categoriesApi = inject(CategoriesApi);
  private readonly router = inject(Router);
  private readonly snackBar = inject(MatSnackBar);
  private readonly auth = inject(AuthStore);
  private readonly dialog = inject(MatDialog);

  protected readonly currency = computed(() => this.auth.account()?.supplier.currency ?? '');
  protected readonly editing = computed(() => !!this.id());
  protected readonly loading = signal(false);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  /** Someone else saved this product after it was loaded. */
  protected readonly stale = signal(false);
  private version: number | null = null;

  protected readonly form = new FormGroup({
    sku: new FormControl('', {
      nonNullable: true,
      // Surrounding spaces are fine (pasted codes): they are trimmed before saving.
      validators: [
        Validators.required,
        Validators.pattern(/^\s*[A-Za-z0-9][A-Za-z0-9._/-]{0,63}\s*$/),
      ],
    }),
    name: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(200)],
    }),
    description: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(2000)],
    }),
    category: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(100)] }),
    unit: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(30)] }),
    price: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(PRICE_PATTERN)],
    }),
    stockQty: new FormControl<number>(0, {
      nonNullable: true,
      validators: [Validators.required, Validators.min(0), Validators.pattern(/^\d+$/)],
    }),
    /** Empty: no minimum (ADR 0037). */
    minOrderQty: new FormControl<number | null>(null, {
      validators: [Validators.min(1), Validators.max(10_000_000), Validators.pattern(/^\d+$/)],
    }),
    /** Products of a category with the same text are variants of each other (ADR 0040). */
    variantGroup: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(100)],
    }),
    /** Where the product is (ADR 0022): a place name and coordinates, both or neither. */
    location: new FormGroup(
      {
        name: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(200)] }),
        coordinates: new FormControl('', { nonNullable: true, validators: [coordinatesValidator] }),
      },
      { validators: [completeLocation] },
    ),
    /** The category's custom fields (ADR 0020): rebuilt when the category changes. */
    attributes: new FormGroup<Record<string, FormControl<FieldControlValue>>>({}),
  });

  /** The supplier's categories, offered while typing. A new name creates a category. */
  private readonly categoryItems = signal<readonly CategorySummaryItem[]>([]);
  private readonly categoryText = toSignal(this.form.controls.category.valueChanges, {
    initialValue: '',
  });
  protected readonly categoryOptions = computed(() => {
    const typed = this.categoryText().trim().toLowerCase();
    return this.categoryItems()
      .map((c) => c.name)
      .filter((name) => name.toLowerCase().includes(typed));
  });
  /** The existing category the typed name refers to, ignoring case; none for a new name. */
  protected readonly matchedCategory = computed(() => {
    const typed = this.categoryText().trim().toLowerCase();
    return typed === ''
      ? undefined
      : this.categoryItems().find((c) => c.name.toLowerCase() === typed);
  });
  protected readonly template = resource({
    params: () => this.matchedCategory()?.id,
    loader: ({ params: id }) => this.categoriesApi.getCategory({ id }),
  });
  /** The fields to fill in, from the matched category's template. */
  protected readonly fields = computed<readonly CategoryFieldDto[]>(() =>
    this.matchedCategory() && this.template.hasValue() ? this.template.value().fields : [],
  );
  /** Whether the fields shown are the category's real template (or the category has none). */
  private readonly templateKnown = computed(
    () => !this.matchedCategory() || (this.template.hasValue() && !this.template.isLoading()),
  );
  /** The values the product was loaded with. */
  private readonly savedValues = signal<Record<string, unknown>>({});
  /**
   * Labels of fields seen in any template on this page, in the order they were first seen, to
   * name values that will be dropped in the order the form showed them.
   */
  private readonly labels = new Map<string, string>();
  /** Saved values the chosen category has no field for: they are removed on save. */
  protected readonly dropped = computed(() => {
    if (!this.templateKnown()) {
      return [];
    }
    const saved = this.savedValues();
    const order = [...this.labels.keys()];
    const position = (key: string) => (order.includes(key) ? order.indexOf(key) : order.length);
    return droppedKeys(saved, this.fields())
      .sort((a, b) => position(a) - position(b) || a.localeCompare(b))
      .map((key) => ({
        key,
        label: this.labels.get(key) ?? key,
        value: displayValue(saved[key]),
      }));
  });

  constructor() {
    void this.loadCategories();
    // A new template: new controls. A field that keeps its key and type keeps what was typed.
    let shown: readonly CategoryFieldDto[] = [];
    effect(() => {
      const fields = this.fields();
      fields.forEach((f) => {
        if (!this.labels.has(f.key)) {
          this.labels.set(f.key, f.label);
        }
      });
      this.form.setControl(
        'attributes',
        new FormGroup(
          buildControls(fields, this.savedValues(), {
            fields: shown,
            group: this.form.controls.attributes,
          }),
        ),
      );
      shown = fields;
    });
    effect(() => {
      const id = this.id();
      if (id) {
        void this.load(id);
      }
    });
  }

  protected async reload(): Promise<void> {
    const id = this.id();
    if (id) {
      await this.load(id);
    }
  }

  protected async submit(): Promise<void> {
    if (this.form.invalid || this.saving()) {
      this.form.markAllAsTouched();
      return;
    }
    if (this.dropped().length > 0 && !(await this.confirmDrop())) {
      return;
    }
    this.saving.set(true);
    this.error.set(null);
    this.stale.set(false);
    try {
      const id = this.id();
      const body = this.body();
      const saved = id
        ? await this.api.updateProduct({ id, body: { ...body, version: this.version } })
        : await this.api.createProduct({ body });
      this.snackBar.open(`Saved ${saved.sku}.`, undefined, { duration: 4000 });
      await this.router.navigateByUrl('/catalog');
    } catch (e) {
      this.showProblem(e);
    } finally {
      this.saving.set(false);
    }
  }

  /** Moving to another category removes values it has no field for: ask before saving. */
  private async confirmDrop(): Promise<boolean> {
    const names = this.dropped()
      .map((d) => d.label)
      .join(', ');
    const data: ConfirmDialogData = {
      title: 'Remove values?',
      message: `The category ${this.form.controls.category.value.trim() || '(none)'} has no field for: ${names}. Saving removes these values from the product.`,
      confirm: 'Save and remove',
    };
    const confirmed = await firstValueFrom(
      this.dialog
        .open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, { data })
        .afterClosed(),
    );
    return confirmed === true;
  }

  private async loadCategories(): Promise<void> {
    try {
      const page = await this.categoriesApi.listCategories({ size: 100 });
      this.categoryItems.set(page.items);
    } catch {
      // The suggestions are a convenience: the supplier can still type any category name.
      this.categoryItems.set([]);
    }
  }

  private async load(id: string): Promise<void> {
    this.loading.set(true);
    this.error.set(null);
    this.stale.set(false);
    try {
      this.fill(await this.api.getProduct({ id }));
    } catch (e) {
      this.error.set(toProblem(e).detail);
    } finally {
      this.loading.set(false);
    }
  }

  private fill(product: ProductResponse): void {
    this.version = product.version;
    this.savedValues.set({ ...product.attributes });
    this.form.reset({
      sku: product.sku,
      name: product.name,
      description: product.description ?? '',
      category: product.category ?? '',
      unit: product.unit ?? '',
      price: trimZeros(product.price.amount),
      stockQty: product.stockQty,
      minOrderQty: product.minOrderQty ?? null,
      variantGroup: product.variantGroup ?? '',
      location: {
        name: product.location?.name ?? '',
        coordinates: product.location ? formatCoordinates(product.location) : '',
      },
    });
  }

  private body(): ProductRequest {
    const v = this.form.getRawValue();
    return {
      sku: v.sku.trim(),
      name: v.name.trim(),
      description: v.description.trim() || null,
      category: v.category.trim() || null,
      unit: v.unit.trim() || null,
      price: v.price.trim(),
      stockQty: Number(v.stockQty),
      minOrderQty: v.minOrderQty,
      variantGroup: v.variantGroup.trim() || null,
      location: location(v.location.name, v.location.coordinates),
      // Only when the fields shown are the real template: otherwise the saved values are kept.
      attributes: this.templateKnown()
        ? collect(this.fields(), this.form.controls.attributes)
        : undefined,
    };
  }

  /** Whether the location lacks this part while the other is filled in, after a save attempt. */
  protected locationMissing(part: 'name' | 'coordinates'): boolean {
    const group = this.form.controls.location;
    return group.getError('missing') === part && group.controls[part].touched;
  }

  /** Field errors go under their inputs; a lost update gets its own message. */
  private showProblem(e: unknown): void {
    const problem = toProblem(e);
    if (problem.status === 409 && problem.fieldErrors.length === 0) {
      this.stale.set(true);
      return;
    }
    let unmatched = false;
    for (const { field, message } of problem.fieldErrors) {
      // Latitude and longitude are one input here.
      const control = this.form.get(
        field === 'location.latitude' || field === 'location.longitude'
          ? 'location.coordinates'
          : field,
      );
      if (control) {
        control.setErrors({ ...control.errors, server: message });
        control.markAsTouched();
      } else {
        unmatched = true;
      }
    }
    if (problem.fieldErrors.length === 0 || unmatched) {
      this.error.set(problem.detail);
    }
  }
}

/**
 * A location to save, or none when both inputs are empty: the edit then removes it. The validators
 * ran before.
 */
function location(name: string, coordinates: string): ProductRequest['location'] {
  const parsed = parseCoordinates(coordinates);
  if (!name.trim() || 'error' in parsed) {
    return undefined;
  }
  return { name: name.trim(), ...parsed };
}

function coordinatesValidator(control: AbstractControl<string>): ValidationErrors | null {
  if (!control.value.trim()) {
    return null;
  }
  const parsed = parseCoordinates(control.value);
  return 'error' in parsed ? { coordinates: parsed.error } : null;
}

/** A location needs both a name and coordinates; with neither the product has none. */
function completeLocation(group: AbstractControl): ValidationErrors | null {
  const name = (group.get('name')?.value as string).trim();
  const coordinates = (group.get('coordinates')?.value as string).trim();
  if (name && !coordinates) {
    return { missing: 'coordinates' };
  }
  if (!name && coordinates) {
    return { missing: 'name' };
  }
  return null;
}
