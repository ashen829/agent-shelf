const UNITS: readonly [Intl.RelativeTimeFormatUnit, number][] = [
  ['day', 86_400_000],
  ['hour', 3_600_000],
  ['minute', 60_000],
];

/**
 * A time from the API (ISO-8601, UTC) as words relative to now, in the browser's time zone:
 * "just now", "5 minutes ago", "in 3 days". Older than a week: the local date.
 */
export function relativeTime(iso: string, now: Date = new Date(), locale?: string): string {
  const then = new Date(iso);
  const diff = then.getTime() - now.getTime();
  const abs = Math.abs(diff);
  if (abs < 60_000) {
    return 'just now';
  }
  if (abs >= 7 * 86_400_000) {
    return then.toLocaleDateString(locale, { day: 'numeric', month: 'short', year: 'numeric' });
  }
  const format = new Intl.RelativeTimeFormat(locale, { numeric: 'auto' });
  for (const [unit, ms] of UNITS) {
    if (abs >= ms) {
      return format.format(Math.round(diff / ms), unit);
    }
  }
  return 'just now';
}
