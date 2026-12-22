# 0020: Categories with field templates, and custom field values in JSONB

- Status: Accepted
- Date: 2026-12-21

## Context
M7 opens AgentShelf to suppliers from any industry: vehicles, groceries, electronics, furniture,
spare parts, school items, hotel rooms. A product today has fixed fields (SKU, name, description,
unit, price, stock) and a free-text `category`. A car needs make, year and mileage; a room needs
beds and a view; a spare part needs the models it fits. Suppliers must be able to describe these
themselves, the server must check every value, and agents must be able to filter by them
(ADR 0023). Search must keep p95 under 300 ms at 50 calls per second with 100,000 products.

## Decision
- **Categories become records** in `catalog.category`: one supplier, a name (unique per supplier,
  ignoring case, sorted with the ICU collation) and an `@Version`. The product gets a nullable
  `category_id` (a foreign key inside the catalog module). The existing `category` text column stays
  as the category's name, so search and sorting keep working; the domain keeps it in step when a
  category is renamed. A migration turns each supplier's distinct category texts into categories
  without fields.
- **Each category has a field template** in `catalog.category_field`, edited as part of the
  category (one version, one transaction). A field has:
  - a key: `^[a-z][a-z0-9_]{0,39}$`, unique in its category, and never changed;
  - a label, a position and a required flag;
  - a type with its limits:

    | Type | Limits |
    |---|---|
    | `TEXT` | 500 characters |
    | `LONG_TEXT` | 5,000 characters |
    | `NUMBER` | `BigDecimal`, at most 6 decimal places, below 10^15 in size; optional unit, such as km or kg |
    | `YES_NO` | none |
    | `DATE` | an ISO date without time |
    | `CHOICE` and `MULTI_CHOICE` | 1–100 choices of up to 100 characters each |

  At most 50 fields per category.
- **Values live on the product** in `attributes JSONB NOT NULL DEFAULT '{}'`, keyed by field key.
  - Numbers are JSON numbers; PostgreSQL stores them as exact `numeric`, and Java reads them as
    `BigDecimal`, so no precision is lost.
  - Dates are `YYYY-MM-DD` strings.
  - Choices are the choice text.
  - The product's `@Version` covers its values.
- **The server checks values against the template on every write:** the product API, imports and
  approved AI suggestions. Unknown keys and wrong types are refused. Required fields are enforced
  when the supplier saves a product; for an import, a missing required value is a row error.
- **Template changes:**
  - Adding a field is always allowed.
  - Removing a field removes its values from the category's products in the same transaction.
  - A field's type can't change once a product has a value; the supplier adds a new field instead.
  - A choice still in use can't be removed; the error says how many products use it.
  - Moving a product to another category drops values whose keys the new template lacks. The
    dashboard shows which values before the supplier confirms.
- **Starter templates** (vehicles, groceries, electronics, furniture, spare parts, school items,
  rooms and stays) ship as versioned JSON files in the application. "Use a template" copies one into
  a supplier's own category. There is no live link: the supplier owns and edits the copy. Shared keys
  across suppliers (for example `year`, `brand`) come from these templates, which helps the
  marketplace later (M9).
- **Filtering:**
  - A GIN index (`jsonb_path_ops`) on `attributes` serves equality and containment (`@>`): yes/no,
    choice, multi-choice and exact text.
  - Number and date ranges compare `(attributes ->> key)` cast to `numeric` or `date`, inside rows
    already narrowed by supplier, status and category through existing indexes.
  - Slice 7h measures both with 100,000 products.
- **Fallback if ranges are too slow:** a typed index table,
  `catalog.product_attribute_value (product_id, supplier_id, field_key, number_value, date_value)`,
  with B-tree indexes, written in the same transaction as the product. It is a search index only;
  `attributes` stays the one source of truth.
- **Free-text search** also covers the values of text and choice fields. Slice 7b decides how the
  search text includes them, and slice 7h measures it.

## Options considered
- **JSONB on the product (chosen):** one row per product, values saved and versioned with it, a
  standard PostgreSQL index for equality. Range filters need measuring, and a fallback is defined.
- **Entity-attribute-value tables only:** typed columns index ranges well, but every read joins many
  rows, writes touch many rows, and checking a whole product at once is harder.
- **A database column per field:** fastest queries, but every supplier's template change becomes a
  schema migration on a shared table. Not workable for many tenants.
- **A search engine (OpenSearch, Elasticsearch):** strong faceted search, but a second system to run,
  secure and keep in sync. Revisit at marketplace scale (M9) if PostgreSQL falls short.

## Consequences
- Suppliers in any industry describe products their own way, and every value is still checked on
  the server.
- The catalog module owns categories, templates and values. Other modules see them through
  `CatalogApi` only.
- Template editing has rules that the dashboard must explain clearly, for example why a type can't
  change.
- The JSONB range filters are a measured risk: slice 7h checks them, and the fallback is ready.
- Category keys differ between suppliers unless they come from a starter template. Filtering across
  suppliers in M9 must handle that and needs its own ADR.

## Addendum: slice 7a (categories and templates)
Built in M7 slice 7a. Field values, their checks and filters come in 7b; what changed from the plan:
- **The product API still takes the category by name, not by ID.** The dashboard, imports and
  approved AI suggestions all name a category, and names are unique per supplier ignoring case, so
  one rule (`CategoryResolver`: find the category, or create it with no fields) serves all four. The
  product response now also returns `categoryId`. A name sent in another case maps to the existing
  category and is stored as the category's own spelling.
- **Creating by name is safe under load:** `INSERT ... ON CONFLICT DO NOTHING` on the unique index
  `(supplier_id, lower(name))`, so two imports that meet a new name at the same moment end up with
  one category.
- **The database refuses a product in another supplier's category** with a composite foreign key
  `(supplier_id, category_id)`. Migration V22 merges existing spellings that differ only in case or
  spaces, written the way most products wrote them.
- **A category's version also changes when its fields change.** The fields are part of the
  aggregate, so the version rises when they are added, removed or edited, even when the name stays
  the same. Clients always send the version they last received; a first version of 0 or 1 is not
  promised.
- **Starter templates are read and checked when the application starts** with the same rules as a
  supplier's own fields, and a test checks every file.
- **Template endpoints are paginated** like every list (`size` up to 100), although there are only
  seven templates.
- **A schema name must be unique across the API.** Two nested page records both called `Item`
  produced one OpenAPI schema and a wrong generated client. Nested records now carry their page's
  name (`CategorySummaryItem`, `CategoryTemplateItem`), and the generated client is checked in CI.

## Addendum: slice 7b (field values and filters)
Built in M7 slice 7b; what the build settled:
- **Values as the API shows them:** numbers are decimal text, like prices (`"45200.5"`), so no
  client loses digits; text, dates and choices are strings, yes/no is a boolean, several choices a
  list in template order. The API also accepts numbers as JSON numbers. A choice is stored as the
  template writes it, whatever the case sent.
- **Errors name the field:** a value that doesn't fit is a `422` whose `errors` list
  `attributes.<key>`, so the form shows it under the input. `DomainException` can now name a field
  for any module, like `ConflictException`.
- **Editing without `attributes` keeps the values** that still fit the (possibly new) category, so
  older clients and imports don't erase them; sending `attributes` replaces them all.
- **Template rules that need stored values:** removing a field removes its values (and bumps the
  products' versions); a type can't change and a choice can't be removed while products use them
  (`422`, saying how many). Renaming a choice counts as removing it. Adding a required field is
  allowed; products must fill it at their next save.
- **Search text:** instead of a server-maintained column, the generated `search_text` adds
  `catalog.attribute_search_text(attributes)`: every string value of up to 500 characters and every
  item of a list, lower-cased. Long text stays out of the index. Being an immutable function of the
  row, it can't drift from the values, also after bulk SQL updates.
- **Filters go in a request body:** `POST /api/v1/products/search` takes the product list's query
  plus `filters`, typed in the OpenAPI spec, with the same rules agents will get (ADR 0023): a
  category is required, at most 10 filters, unknown keys answered with the list of valid ones.
  Exact values use `@>` (indexed); ranges use `jsonb_path_exists` with the bounds as variables,
  which compares safely even when another category uses the same key with another type. Text
  matches the whole value, ignoring case.
- **Request size:** request bodies over 256 KB get `413` (`AGENTSHELF_MAX_REQUEST_BODY`); uploads
  keep the multipart limit.
- **Dates on the dashboard** are read as the local day: the date picker's adapter reads a typed
  `2025-03-31` as that day where the user is, not as midnight UTC.
