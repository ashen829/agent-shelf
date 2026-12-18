import { relativeTime } from './time';

describe('relativeTime', () => {
  const now = new Date('2026-12-18T12:00:00Z');

  it('says "just now" within a minute, either way', () => {
    expect(relativeTime('2026-12-18T11:59:30Z', now, 'en')).toBe('just now');
    expect(relativeTime('2026-12-18T12:00:20Z', now, 'en')).toBe('just now');
  });

  it('counts minutes, hours and days in the past', () => {
    expect(relativeTime('2026-12-18T11:55:00Z', now, 'en')).toBe('5 minutes ago');
    expect(relativeTime('2026-12-18T09:00:00Z', now, 'en')).toBe('3 hours ago');
    expect(relativeTime('2026-12-16T12:00:00Z', now, 'en')).toBe('2 days ago');
  });

  it('counts into the future too', () => {
    expect(relativeTime('2026-12-21T12:00:00Z', now, 'en')).toBe('in 3 days');
  });

  it('shows a date for anything a week or more away', () => {
    expect(relativeTime('2026-12-01T12:00:00Z', now, 'en')).toBe('Dec 1, 2026');
  });
});
