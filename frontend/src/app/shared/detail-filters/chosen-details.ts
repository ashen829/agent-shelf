import { DetailFilter } from '../../api/generated/models';

/**
 * Filters by product details as the address and the server write them (ADR 0039): `size:25`, and
 * `year.min:2018` for a range. The same key again means any of its values.
 */
export type Chosen = readonly string[];

export function part(key: string, value: string): string {
  return `${key}:${value}`;
}

/** An option as people read it. */
export function optionText(filter: DetailFilter, value: string): string {
  if (filter.type === 'YES_NO') {
    return value === 'true' ? 'Yes' : 'No';
  }
  return filter.unit ? `${value} ${filter.unit}` : value;
}

/** The value of `year.min` or `year.max`, or nothing. */
export function bound(chosen: Chosen, key: string, side: 'min' | 'max'): string {
  const start = part(`${key}.${side}`, '');
  return chosen.find((c) => c.startsWith(start))?.slice(start.length) ?? '';
}

/** The chosen filters with this range instead of the one before. Empty sides are open. */
export function withRange(chosen: Chosen, key: string, min: string, max: string): string[] {
  const others = chosen.filter((c) => !c.startsWith(`${key}.min:`) && !c.startsWith(`${key}.max:`));
  return [
    ...others,
    ...(min ? [part(`${key}.min`, min)] : []),
    ...(max ? [part(`${key}.max`, max)] : []),
  ];
}

export interface DetailChip {
  label: string;
  without: string[];
}

/** What is chosen, in words, each with what is left without it. */
export function detailChips(filters: readonly DetailFilter[], chosen: Chosen): DetailChip[] {
  const chips: DetailChip[] = [];
  const ranges = new Set<string>();
  for (const one of chosen) {
    const at = one.indexOf(':');
    const [key, side] = one.slice(0, at).split('.');
    const value = one.slice(at + 1);
    const filter = filters.find((f) => f.key === key);
    const name = filter?.label ?? key;
    if (!side) {
      chips.push({
        label: `${name}: ${filter ? optionText(filter, value) : value}`,
        without: chosen.filter((c) => c !== one),
      });
    } else if (!ranges.has(key)) {
      ranges.add(key);
      const [min, max] = [bound(chosen, key, 'min'), bound(chosen, key, 'max')];
      const words = min && max ? `${min} to ${max}` : min ? `from ${min}` : `up to ${max}`;
      chips.push({
        label: `${name}: ${words}${filter?.unit ? ` ${filter.unit}` : ''}`,
        without: withRange(chosen, key, '', ''),
      });
    }
  }
  return chips;
}
