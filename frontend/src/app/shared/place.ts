import { countryName } from './countries';

/** "Galle, Sri Lanka", with whichever of the two is known. */
export function placeName(at: { city?: string | null; country?: string | null }): string {
  return [at.city, at.country ? countryName(at.country) : null].filter(Boolean).join(', ');
}
