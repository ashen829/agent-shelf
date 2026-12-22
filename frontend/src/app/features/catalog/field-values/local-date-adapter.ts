import { Injectable, Provider } from '@angular/core';
import { DateAdapter, NativeDateAdapter, provideNativeDateAdapter } from '@angular/material/core';
import { parseIsoDate } from './field-values';

/**
 * The native date adapter, except that "2025-03-31" means that day where the user is. The browser
 * reads that text as midnight UTC, which is the day before anywhere west of UTC.
 */
@Injectable()
export class LocalDateAdapter extends NativeDateAdapter {
  override parse(value: unknown, parseFormat?: unknown): Date | null {
    const iso = typeof value === 'string' ? parseIsoDate(value.trim()) : null;
    return iso ?? super.parse(value, parseFormat);
  }
}

/** Date pickers that read typed ISO dates as local days. */
export function provideLocalDateAdapter(): Provider[] {
  return [...provideNativeDateAdapter(), { provide: DateAdapter, useClass: LocalDateAdapter }];
}
