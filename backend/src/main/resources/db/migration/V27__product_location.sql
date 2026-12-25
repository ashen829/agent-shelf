-- One optional location per product (ADR 0022): a place name and coordinates, entered by the
-- supplier. PostGIS turns them into a point for distance searches (slice 7f).

-- Needs a role allowed to create extensions; managed PostgreSQL services allow PostGIS.
CREATE EXTENSION IF NOT EXISTS postgis;

ALTER TABLE catalog.product
    ADD COLUMN location_name VARCHAR(200),
    -- 6 decimal places is about 10 cm: as precise as any map app gives.
    ADD COLUMN latitude      NUMERIC(8,6) CHECK (latitude BETWEEN -90 AND 90),
    ADD COLUMN longitude     NUMERIC(9,6) CHECK (longitude BETWEEN -180 AND 180),
    -- A location has a name and both coordinates, or none of them.
    ADD CONSTRAINT product_location_complete_check CHECK (
        (location_name IS NULL AND latitude IS NULL AND longitude IS NULL)
        OR (location_name IS NOT NULL AND latitude IS NOT NULL AND longitude IS NOT NULL));

-- The point on the earth, kept in step by PostgreSQL. Only distance queries read it.
ALTER TABLE catalog.product
    ADD COLUMN location GEOGRAPHY(Point, 4326) GENERATED ALWAYS AS (
        CASE WHEN latitude IS NULL OR longitude IS NULL THEN NULL
             ELSE ST_SetSRID(ST_MakePoint(longitude::float8, latitude::float8), 4326)::geography
        END) STORED;

CREATE INDEX product_location_ix ON catalog.product USING GIST (location);

-- Imports can fill the location (ADR 0022): a name column, and latitude and longitude columns or
-- one "lat, lng" column.
ALTER TABLE catalog.import_job
    ADD COLUMN column_location_name INT,
    ADD COLUMN column_latitude      INT,
    ADD COLUMN column_longitude     INT,
    ADD COLUMN column_coordinates   INT;
