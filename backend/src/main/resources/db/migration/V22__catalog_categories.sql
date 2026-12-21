-- catalog module: categories with field templates (ADR 0020).
--
-- A category is now a record of its own. A product keeps the category's name in the existing text
-- column (search, sorting and the agent tools read it) and points to the category by ID.

CREATE TABLE catalog.category (
    id          UUID         PRIMARY KEY,
    supplier_id UUID         NOT NULL,
    name        VARCHAR(100) COLLATE "und-x-icu" NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    version     BIGINT       NOT NULL
);

-- A name is unique per supplier, ignoring case. This index also makes "find or create by name" safe
-- when two imports run at the same moment (INSERT ... ON CONFLICT DO NOTHING).
CREATE UNIQUE INDEX category_supplier_name_uk ON catalog.category (supplier_id, lower(name));

-- Lets other tables prove that a category belongs to the same supplier (composite foreign keys).
ALTER TABLE catalog.category ADD CONSTRAINT category_supplier_id_uk UNIQUE (supplier_id, id);

-- The fields a product of this category can have: its template.
CREATE TABLE catalog.category_field (
    id          UUID         PRIMARY KEY,
    supplier_id UUID         NOT NULL,
    category_id UUID         NOT NULL,
    field_key   VARCHAR(40)  NOT NULL CHECK (field_key ~ '^[a-z][a-z0-9_]{0,39}$'),
    label       VARCHAR(100) NOT NULL,
    field_type  VARCHAR(20)  NOT NULL CHECK (field_type IN
        ('TEXT', 'LONG_TEXT', 'NUMBER', 'YES_NO', 'DATE', 'CHOICE', 'MULTI_CHOICE')),
    unit        VARCHAR(30),
    required    BOOLEAN      NOT NULL,
    position    INTEGER      NOT NULL CHECK (position >= 0),
    choices     JSONB,
    CONSTRAINT category_field_category_fk FOREIGN KEY (supplier_id, category_id)
        REFERENCES catalog.category (supplier_id, id) ON DELETE CASCADE,
    CONSTRAINT category_field_key_uk UNIQUE (category_id, field_key)
);

-- A product's category must belong to the same supplier: the database refuses anything else.
-- With no category (NULL) the constraint does not apply.
ALTER TABLE catalog.product ADD COLUMN category_id UUID;
ALTER TABLE catalog.product ADD CONSTRAINT product_category_fk
    FOREIGN KEY (supplier_id, category_id) REFERENCES catalog.category (supplier_id, id);
CREATE INDEX product_supplier_category_id_ix ON catalog.product (supplier_id, category_id);

-- Existing products: one category per supplier and name, ignoring case and spaces around the
-- text. "Pipes" and "pipes" become one category, written the way most of its products write it.
WITH spellings AS (
    SELECT supplier_id,
           lower(btrim(category)) AS name_key,
           btrim(category)        AS spelling,
           count(*)               AS products
    FROM catalog.product
    WHERE category IS NOT NULL AND btrim(category) <> ''
    GROUP BY supplier_id, lower(btrim(category)), btrim(category)
),
chosen AS (
    SELECT DISTINCT ON (supplier_id, name_key) supplier_id, spelling
    FROM spellings
    ORDER BY supplier_id, name_key, products DESC, spelling
)
INSERT INTO catalog.category (id, supplier_id, name, created_at, updated_at, version)
SELECT uuidv7(), supplier_id, spelling, now(), now(), 0
FROM chosen;

UPDATE catalog.product p
SET category_id = c.id,
    category    = c.name
FROM catalog.category c
WHERE c.supplier_id = p.supplier_id
  AND lower(c.name) = lower(btrim(p.category));
