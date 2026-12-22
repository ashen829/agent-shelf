# 0024: Importing custom field values from price lists

- Status: Accepted
- Date: 2026-12-22

## Context
Products now have custom field values (ADR 0020), but price lists only fill the built-in fields
(SKU, name, price and so on). Suppliers' files already carry columns like "Make", "Year" or "Fuel".
They should land in fields without typing them in again, with the same checks as the product form
and clear errors for rows that don't fit. One file may hold one kind of product, or several
categories in a category column. Imports run in the background (ADR 0003); the column-matching
screen must stay quick.

## Decision
- **Where a row's category comes from:** either the file's category column (as today), or one
  category for every row, which the supplier picks or names on the matching screen (found or created
  like any category name). The two can't be combined.
- **Columns map to field keys.** With one category, a column maps to one of its fields or becomes a
  **new field** of it. With a category column, a column maps to any key the supplier's categories
  use: each row is checked against its own category, and a value whose row's category has no such
  field is skipped and counted (`values_skipped`), not an error.
- **New fields are created when the import starts,** in the same transaction that queues it, using the
  normal template rules (at most 50 fields, key and choice limits). The label comes from the header,
  cleaned (control characters removed, at most 100 characters); the key comes from the label.
- **A suggested type for each column,** worked out on the matching screen from the whole stored file,
  conservatively (text when in doubt):
  - all numbers, with a point or a comma as decimal separator: number. A leading zero, as in a
    postcode, means text.
  - yes/no words (yes, no, true, false, y, n), possibly mixed with 1 and 0: yes/no.
  - ISO dates (`2025-03-31`): date.
  - 2 to 100 distinct values of up to 100 characters, each used at least twice on average: one
    choice, with the file's values as the choices, in order of first appearance.
  - any value over 500 characters: long text.

  The supplier can change the type, label and unit before starting.
- **Reading cells:** numbers use the file's decimal separator, with spaces as thousands separators
  (the price rules). Yes/no also accepts y/n and 1/0. Several choices are separated by `;`. Excel
  cells formatted as dates become ISO dates when the file is converted; other date texts are row
  errors.
- **Row rules:** a new product needs a value for every required field of its category. For an existing
  product, mapped fields replace the stored values (an empty cell clears one, but not a required
  one) and fields without a column keep their values. "Unchanged" also compares field values.
- **Storage:** `import_job.target_category_id` (same-supplier foreign key), `field_columns` (JSONB:
  column to key) and `values_skipped`.

## Options considered
- **Map columns to keys, checked per row (chosen):** one rule for both kinds of file, and the template
  stays the single source of truth for types and choices.
- **Infer types while importing, without asking:** fewer clicks, but a wrong guess (a postcode as a
  number) would silently create a wrong field. The supplier sees and confirms every new field.
- **New fields with a category column too:** the same new field would have to be added to every
  category named in the file. Possible later; one category per file covers the common case.
- **Read dates in local formats (31/03/2025):** ambiguous between day-first and month-first. ISO and
  Excel date cells only, with a clear row error otherwise.

## Consequences
- Price lists from any industry can fill product fields in one step, with every value checked.
- The matching screen gets busier; the category fields sit in their own section below the built-in
  fields, and columns whose header matches a field are matched automatically.
- Profiling reads the stored file once per preview. It is linear in the file size, which is capped
  (10 MB, 20,000 rows, 200 columns).
- Field names and choices created from a file are only as clean as the file. The supplier can rename
  them later on the Categories page, within the template rules.
