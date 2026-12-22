import { CategoryFieldDto } from '../../../api/generated/models';

/** A range on a number or date field; dates as "2025-03-31". */
export interface RangeFilter {
  min?: string;
  max?: string;
}

/** Filters on a category's fields, as the search API takes them (ADR 0023). */
export type FieldFilters = Record<string, string | boolean | string[] | RangeFilter>;

/** Fields the list can filter by. Long text is for reading, not for filtering. */
export function filterableFields(fields: readonly CategoryFieldDto[]): CategoryFieldDto[] {
  return fields.filter((f) => f.type !== 'LONG_TEXT');
}

/**
 * Filters from the URL. The value is JSON written by {@link encodeFilters}; anything else (a
 * hand-edited or old link) is ignored rather than breaking the page.
 */
export function decodeFilters(param: string | null): FieldFilters {
  if (!param) {
    return {};
  }
  try {
    const parsed: unknown = JSON.parse(param);
    if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
      return {};
    }
    const filters: FieldFilters = {};
    for (const [key, value] of Object.entries(parsed as Record<string, unknown>)) {
      const clean = cleanValue(value);
      if (clean !== undefined) {
        filters[key] = clean;
      }
    }
    return filters;
  } catch {
    return {};
  }
}

/** Filters for the URL, or null when there are none. */
export function encodeFilters(filters: FieldFilters): string | null {
  return Object.keys(filters).length === 0 ? null : JSON.stringify(filters);
}

function cleanValue(value: unknown): FieldFilters[string] | undefined {
  if (typeof value === 'string') {
    return value.trim() === '' ? undefined : value;
  }
  if (typeof value === 'boolean') {
    return value;
  }
  if (Array.isArray(value)) {
    const items = value.filter((v): v is string => typeof v === 'string' && v !== '');
    return items.length > 0 ? items : undefined;
  }
  if (typeof value === 'object' && value !== null) {
    const { min, max } = value as Record<string, unknown>;
    const range: RangeFilter = {};
    if (typeof min === 'string' && min.trim() !== '') {
      range.min = min.trim();
    }
    if (typeof max === 'string' && max.trim() !== '') {
      range.max = max.trim();
    }
    return range.min !== undefined || range.max !== undefined ? range : undefined;
  }
  return undefined;
}

/** How many fields are being filtered. */
export function filterCount(filters: FieldFilters): number {
  return Object.keys(filters).length;
}
