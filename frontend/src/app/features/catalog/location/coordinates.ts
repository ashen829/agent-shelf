/**
 * Coordinates as map apps copy them, latitude first: "7.290572, 80.633728". The same rules as the
 * server's (ProductLocation); the server still checks every save.
 */
export interface Coordinates {
  latitude: number;
  longitude: number;
}

const PAIR = /^\s*(-?\d{1,3}(?:\.\d{1,15})?)°?\s*(?:,\s*|\s+)(-?\d{1,3}(?:\.\d{1,15})?)°?\s*$/;

/** The coordinates in the text, or why they can't be read. */
export function parseCoordinates(text: string): Coordinates | { error: string } {
  const match = PAIR.exec(text);
  if (!match) {
    return { error: 'Write latitude, longitude, like 7.290572, 80.633728.' };
  }
  const latitude = Number(match[1]);
  const longitude = Number(match[2]);
  if (Math.abs(latitude) > 90 && Math.abs(longitude) <= 90) {
    return { error: 'These look swapped: write the latitude (-90 to 90) first.' };
  }
  if (Math.abs(latitude) > 90) {
    return { error: 'Latitude must be between -90 and 90.' };
  }
  if (Math.abs(longitude) > 180) {
    return { error: 'Longitude must be between -180 and 180.' };
  }
  if (latitude === 0 && longitude === 0) {
    return { error: '0, 0 is in the ocean. Check the coordinates.' };
  }
  return { latitude, longitude };
}

/** Coordinates as the form shows them: "7.290572, 80.633728". */
export function formatCoordinates(c: Coordinates): string {
  return `${c.latitude}, ${c.longitude}`;
}
