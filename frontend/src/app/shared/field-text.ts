/** The value of a custom field as text. Suppliers write it; its type decides how it reads. */
export function fieldText(f: { type: string; unit?: string | null; values: string[] }): string {
  const values =
    f.type === 'YES_NO' ? f.values.map((v) => (v === 'true' ? 'Yes' : 'No')) : f.values;
  return values.join(', ') + (f.unit ? ` ${f.unit}` : '');
}
