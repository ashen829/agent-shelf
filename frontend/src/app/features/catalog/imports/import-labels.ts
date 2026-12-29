import { ImportResponse } from '../../../api/generated/models';

type Status = ImportResponse['status'];

/** What each import status means to the supplier. */
export const STATUS_LABELS: Record<Status, string> = {
  UPLOADED: 'Waiting for you to match columns',
  QUEUED: 'Waiting to start',
  RUNNING: 'Importing',
  COMPLETED: 'Done',
  COMPLETED_WITH_ERRORS: 'Done, some rows have errors',
  FAILED: 'Failed',
};

export function isRunning(status: Status): boolean {
  return status === 'QUEUED' || status === 'RUNNING';
}

export function isFinished(status: Status): boolean {
  return status === 'COMPLETED' || status === 'COMPLETED_WITH_ERRORS' || status === 'FAILED';
}

/** Product fields a file column can fill, in the order the mapping form shows them. */
export const FIELDS = [
  { key: 'sku', label: 'SKU', required: true },
  { key: 'name', label: 'Name', required: true },
  { key: 'price', label: 'Price', required: true },
  { key: 'stockQty', label: 'Stock', required: false },
  { key: 'minOrderQty', label: 'Minimum order quantity', required: false },
  { key: 'unit', label: 'Unit', required: false },
  { key: 'category', label: 'Category', required: false },
  { key: 'description', label: 'Description', required: false },
  { key: 'variantGroup', label: 'Variant group', required: false },
  // A location (ADR 0022): a name, and latitude and longitude or one "lat, lng" column.
  { key: 'locationName', label: 'Location name', required: false },
  { key: 'latitude', label: 'Latitude', required: false },
  { key: 'longitude', label: 'Longitude', required: false },
  { key: 'coordinates', label: 'Coordinates (lat, lng)', required: false },
] as const;

/** Labels for the location parts that import errors name. */
const LOCATION_LABELS: Record<string, string> = {
  'location.name': 'Location name',
  'location.latitude': 'Latitude',
  'location.longitude': 'Longitude',
  'location.coordinates': 'Coordinates',
};

export type FieldKey = (typeof FIELDS)[number]['key'];

export const MAX_FILE_BYTES = 10 * 1024 * 1024;

/**
 * The label suppliers know for an API field name, for example "stockQty" -> "Stock". A category
 * field ("attributes.fuel_type") shows its key in words, "Fuel type"; the message names it too.
 */
export function fieldLabel(field: string | null | undefined): string {
  if (field?.startsWith('attributes.')) {
    const words = field.slice('attributes.'.length).replace(/_/g, ' ');
    return words.charAt(0).toUpperCase() + words.slice(1);
  }
  if (field && field in LOCATION_LABELS) {
    return LOCATION_LABELS[field];
  }
  return FIELDS.find((f) => f.key === field)?.label ?? '—';
}
