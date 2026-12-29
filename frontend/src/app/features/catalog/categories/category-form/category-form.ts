import { Component, computed, effect, HostListener, inject, input, signal } from '@angular/core';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { CategoryResponse, CategoryTemplateItem } from '../../../../api/generated/models';
import { CategoriesApi } from '../../../../api/generated/services';
import { MarketplaceFeature } from '../../../../core/marketplace/marketplace-feature';
import { toProblem } from '../../../../core/errors/problem';
import { ConfirmDialog, ConfirmDialogData } from '../../../../shared/confirm-dialog/confirm-dialog';
import { PageHeader } from '../../../../shared/page-header/page-header';
import { Panel } from '../../../../shared/panel/panel';
import {
  FIELD_TYPES,
  FieldGroup,
  fieldGroup,
  hasChoices,
  MAX_FIELDS,
  toDto,
  uniqueKeys,
} from './category-fields';

/** Add a category (no id) or edit one (id from the route): its name and its field template. */
@Component({
  selector: 'app-category-form',
  imports: [
    PageHeader,
    Panel,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    ReactiveFormsModule,
    RouterLink,
  ],
  templateUrl: './category-form.html',
  styleUrl: './category-form.scss',
})
export class CategoryForm {
  /** Bound from the `:id` route parameter when editing. */
  readonly id = input<string>();

  private readonly api = inject(CategoriesApi);
  private readonly router = inject(Router);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  protected readonly marketplace = inject(MarketplaceFeature);

  protected readonly editing = computed(() => !!this.id());
  protected readonly loading = signal(false);
  protected readonly saving = signal(false);
  protected readonly deleting = signal(false);
  protected readonly error = signal<string | null>(null);
  /** Someone else saved this category after it was loaded. */
  protected readonly stale = signal(false);
  protected readonly templates = signal<readonly CategoryTemplateItem[]>([]);
  /** The categories this one can be under: top ones, and not itself. */
  protected readonly parents = signal<readonly { id: string; name: string }[]>([]);
  protected readonly fieldTypes = FIELD_TYPES;
  protected readonly maxFields = MAX_FIELDS;
  protected readonly hasChoices = hasChoices;
  private version: number | null = null;

  protected readonly form = new FormGroup({
    name: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(100)],
    }),
    /** Empty: under no other one (ADR 0039). */
    parentId: new FormControl('', { nonNullable: true }),
    fields: new FormArray<FieldGroup>([], { validators: [uniqueKeys] }),
  });

  protected get fields(): FormArray<FieldGroup> {
    return this.form.controls.fields;
  }

  /** The browser's own "leave this page?" prompt for a reload or a closed tab. */
  @HostListener('window:beforeunload', ['$event'])
  protected warnBeforeUnload(event: BeforeUnloadEvent): void {
    if (this.hasUnsavedChanges()) {
      event.preventDefault();
    }
  }

  constructor() {
    effect(() => {
      const id = this.id();
      void this.loadParents(id);
      if (id) {
        void this.load(id);
      } else {
        void this.loadTemplates();
      }
    });
  }

  /** True while there are changes the supplier has not saved (the route guard asks first). */
  hasUnsavedChanges(): boolean {
    return this.form.dirty && !this.saving();
  }

  protected typeHint(row: FieldGroup): string {
    return FIELD_TYPES.find((t) => t.value === row.controls.type.value)?.hint ?? '';
  }

  protected addField(): void {
    if (this.fields.length < MAX_FIELDS) {
      this.fields.push(fieldGroup());
      this.form.markAsDirty();
    }
  }

  protected removeField(index: number): void {
    this.fields.removeAt(index);
    this.form.markAsDirty();
  }

  protected moveField(index: number, by: -1 | 1): void {
    const target = index + by;
    const row = this.fields.at(index);
    if (target < 0 || target >= this.fields.length) {
      return;
    }
    this.fields.removeAt(index);
    this.fields.insert(target, row);
    this.form.markAsDirty();
  }

  /** Copies a starter template into this form. The supplier owns the copy and can change it. */
  protected useTemplate(templateId: string): void {
    const template = this.templates().find((t) => t.id === templateId);
    if (!template) {
      return;
    }
    this.fields.clear();
    for (const field of template.fields) {
      // A copied field is new: its key is not locked until the category is saved.
      this.fields.push(fieldGroup(field, false));
    }
    if (this.form.controls.name.value.trim() === '') {
      this.form.controls.name.setValue(template.name);
    }
    this.form.markAsDirty();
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
    this.saving.set(true);
    this.error.set(null);
    this.stale.set(false);
    try {
      const id = this.id();
      const name = this.form.controls.name.value.trim();
      const parentId = this.form.controls.parentId.value || null;
      const body = { name, parentId, fields: this.fields.controls.map(toDto) };
      const saved = id
        ? await this.api.updateCategory({ id, body: { ...body, version: this.version } })
        : await this.api.createCategory({ body });
      this.form.markAsPristine();
      this.snackBar.open(`Saved ${saved.name}.`, undefined, { duration: 4000 });
      await this.router.navigateByUrl('/categories');
    } catch (e) {
      this.showProblem(e);
    } finally {
      this.saving.set(false);
    }
  }

  protected async remove(): Promise<void> {
    const id = this.id();
    if (!id || this.deleting()) {
      return;
    }
    const data: ConfirmDialogData = {
      title: 'Delete this category?',
      message:
        'The category and its field template are removed. A category that still has products or subcategories can’t be deleted.',
      confirm: 'Delete category',
    };
    const confirmed = await firstValueFrom(
      this.dialog
        .open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, { data })
        .afterClosed(),
    );
    if (!confirmed) {
      return;
    }
    this.deleting.set(true);
    this.error.set(null);
    try {
      await this.api.deleteCategory({ id });
      this.form.markAsPristine();
      this.snackBar.open('Category deleted.', undefined, { duration: 4000 });
      await this.router.navigateByUrl('/categories');
    } catch (e) {
      this.error.set(toProblem(e).detail);
    } finally {
      this.deleting.set(false);
    }
  }

  private async loadTemplates(): Promise<void> {
    try {
      this.templates.set((await this.api.listCategoryTemplates({ size: 100 })).items);
    } catch {
      // Templates are a shortcut: without them the supplier can still build the fields by hand.
      this.templates.set([]);
    }
  }

  private async loadParents(id?: string): Promise<void> {
    try {
      const found: { id: string; name: string }[] = [];
      let last = false;
      for (let page = 0; !last; page++) {
        const { items, totalPages } = await this.api.listCategories({
          topOnly: true,
          page,
          size: 100,
        });
        found.push(...items);
        last = page + 1 >= totalPages;
      }
      this.parents.set(found.filter((c) => c.id !== id));
    } catch {
      // The category can still be saved where it is.
      this.parents.set([]);
    }
  }

  private async load(id: string): Promise<void> {
    this.loading.set(true);
    this.error.set(null);
    this.stale.set(false);
    try {
      this.fill(await this.api.getCategory({ id }));
    } catch (e) {
      this.error.set(toProblem(e).detail);
    } finally {
      this.loading.set(false);
    }
  }

  private fill(category: CategoryResponse): void {
    this.version = category.version;
    this.form.controls.name.setValue(category.name);
    this.form.controls.parentId.setValue(category.parentId ?? '');
    this.fields.clear();
    for (const field of category.fields) {
      this.fields.push(fieldGroup(field));
    }
    this.form.markAsPristine();
  }

  /** A name taken, a lost update, or a template rule: shown where the supplier can act on it. */
  private showProblem(e: unknown): void {
    const problem = toProblem(e);
    if (problem.status === 409 && problem.fieldErrors.length === 0) {
      this.stale.set(true);
      return;
    }
    let unmatched = false;
    for (const { field, message } of problem.fieldErrors) {
      const control = this.form.get(field);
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
