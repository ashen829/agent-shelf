import { CategoryFieldDto, ColumnProfileDto } from '../../../../api/generated/models';
import { slug } from '../../categories/category-form/category-fields';

/** What a file column does with field values: nothing, fill a field, or become a new field. */
export type ColumnTarget = 'skip' | 'new' | `field:${string}`;

export function fieldTarget(key: string): ColumnTarget {
  return `field:${key}`;
}

export function targetKey(target: ColumnTarget): string | null {
  return target.startsWith('field:') ? target.slice('field:'.length) : null;
}

const normalize = (text: string) =>
  text
    .trim()
    .toLowerCase()
    .replace(/[\s_-]+/g, ' ');

/** The field whose label or key is the column's header, ignoring case and spacing. */
export function matchField(
  header: string,
  fields: readonly CategoryFieldDto[],
): CategoryFieldDto | undefined {
  const wanted = normalize(header);
  return fields.find((f) => normalize(f.label) === wanted || normalize(f.key) === wanted);
}

/** A key for a new field from its label, different from every key already taken. */
export function uniqueKey(label: string, taken: ReadonlySet<string>): string {
  const base = slug(label) || 'field';
  if (!taken.has(base)) {
    return base;
  }
  for (let n = 2; ; n++) {
    const suffix = `_${n}`;
    const key = base.slice(0, 40 - suffix.length).replace(/_+$/, '') + suffix;
    if (!taken.has(key)) {
      return key;
    }
  }
}

/**
 * Why rows may be refused when this column fills this field, judged on the whole file's profile,
 * or null when it looks fine.
 */
export function fitWarning(field: CategoryFieldDto, column: ColumnProfileDto): string | null {
  if (column.filled === 0) {
    return null;
  }
  const strict: CategoryFieldDto['type'][] = ['NUMBER', 'DATE', 'YES_NO'];
  if (strict.includes(field.type) && column.suggestedType !== field.type) {
    const kind = { NUMBER: 'numbers', DATE: 'dates like 2025-03-31', YES_NO: 'yes or no' }[
      field.type as 'NUMBER' | 'DATE' | 'YES_NO'
    ];
    return `Not every value in "${column.header}" is ${kind}: rows with other values will be refused.`;
  }
  if (field.type === 'CHOICE' && column.choices.length > 0) {
    const allowed = new Set((field.choices ?? []).map((c) => c.toLowerCase()));
    const unknown = column.choices.filter((c) => !allowed.has(c.toLowerCase()));
    if (unknown.length > 0) {
      const shown = unknown.slice(0, 3).join(', ') + (unknown.length > 3 ? '…' : '');
      return `"${column.header}" has values that aren't choices of ${field.label} (${shown}): those rows will be refused.`;
    }
  }
  return null;
}

/** Required fields that no column fills: new products without them will be refused. */
export function missingRequired(
  fields: readonly CategoryFieldDto[],
  filled: ReadonlySet<string>,
): CategoryFieldDto[] {
  return fields.filter((f) => f.required && !filled.has(f.key));
}

/** The types a column can become: a choice only when it has few enough distinct values. */
export function allowedTypes(column: ColumnProfileDto): CategoryFieldDto['type'][] {
  const types: CategoryFieldDto['type'][] = ['TEXT', 'LONG_TEXT', 'NUMBER', 'YES_NO', 'DATE'];
  return column.choices.length > 0 ? [...types, 'CHOICE'] : types;
}
