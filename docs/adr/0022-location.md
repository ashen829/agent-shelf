# 0022: Product location with PostGIS; agents send coordinates

- Status: Accepted
- Date: 2026-12-21

## Context
For vehicles, rooms, furniture pickup and many other products, where the product is matters as much
as what it is. Agents should be able to ask for products "within 10 km of Kandy". That needs a
location per product and a distance search that stays fast with 100,000 products. Turning place
names into coordinates (geocoding) normally needs a paid outside service, which brings cost, terms
of use and privacy questions.

## Decision
- **PostGIS**, the standard geography extension for PostgreSQL:
  - The database image becomes PostgreSQL 18 with PostGIS 3.6. Local development, CI and
    Testcontainers all use it (see "Settled while building slice 7e" for which image).
  - A migration runs `CREATE EXTENSION IF NOT EXISTS postgis`.
- **One optional location per product:**
  - `location_name` (up to 200 characters, for example "Peradeniya Road, Kandy");
  - `latitude` and `longitude` (`NUMERIC(9,6)`, checked to be within range, both or neither);
  - a generated `location GEOGRAPHY(Point, 4326)` column built from them, with a GiST index.

  JPA maps only the plain columns. Distance queries are native SQL with `ST_DWithin` and
  `ST_Distance`, so Hibernate Spatial isn't needed. Slice 7e confirms that PostgreSQL accepts the
  generated column.
- **No geocoding service in M7.**
  - The supplier enters a place name and coordinates. The dashboard explains how to copy
    coordinates from a map app.
  - Imports accept latitude and longitude columns, or one "lat, lng" column.
  - Agents send coordinates themselves, since AI assistants know where places are.
- **Agent search:** `latitude`, `longitude` and `radiusKm` (1–500). Results include the distance,
  rounded to 0.1 km, and are sorted nearest first when no search words are given.
- The dashboard says that a product's location is shown to buyers, so suppliers enter a business
  location, not a home address.

## Options considered
- **PostGIS (chosen):** accurate distances on the earth, indexed searches, and widely supported by
  managed PostgreSQL services such as AWS RDS, Google Cloud SQL, Azure, Supabase and Neon.
- **The `earthdistance` and `cube` extensions:** they ship with PostgreSQL, but they treat the earth
  as a perfect sphere, offer fewer functions and are less used.
- **Plain columns with a bounding box and the haversine formula in SQL:** no extension, but we would
  hand-write and test what PostGIS already does well.
- **A geocoding service (Google, Mapbox, OpenStreetMap Nominatim):** friendlier for suppliers, but it
  adds cost, terms of use and sends their data to a third party. Revisit after pilot feedback (M8).

## Consequences
- Agents can find products near a place without AgentShelf paying for geocoding.
- Suppliers type or paste coordinates, which is less friendly than picking on a map. The pilots will
  tell us whether a map picker is worth it.
- The database image changes in local development, CI and later in production. The hosting ADR (M8)
  must pick a service that offers PostGIS.
- One location per product covers most cases. Products available at several places would need a
  separate table later.

## Settled while building slice 7e (2026-12-25)
- The image is `imresamu/postgis:18-3.6-alpine`, pinned by digest. The official
  `postgis/postgis` image is amd64 only, so it runs under slow emulation on Apple Silicon. This one
  is built from the same Dockerfiles for amd64 and arm64 by a maintainer of the official images,
  and uses the same Alpine base as the former `postgres:18.7-alpine`, so existing local data
  volumes keep working. Dependabot updates the digest; `TestDatabaseImageTest` fails until the
  integration tests use the same image as Compose and CI.
- PostGIS is created in the `public` schema by migration V27. Production needs a role allowed to
  create it; the hosting ADR (M8) checks this.
- PostgreSQL accepts the generated `GEOGRAPHY` column (`ST_SetSRID(ST_MakePoint(lng, lat),
  4326)::geography`), and an integration test checks `ST_DWithin` and `ST_Distance` on it.
- A location is a name and coordinates together. Coordinates over 6 decimals are rounded; `0, 0`
  is refused as a likely mistake; a pair whose first number can't be a latitude but whose second
  can is reported as swapped.
- An edit replaces the location: leaving it out removes it. Imports change locations only when
  location columns are chosen; a row with all location cells empty has none.

## Settled while building slice 7f (2026-12-29)
- The distance condition is part of the same criteria query as every other search filter, through
  two registered SQL functions (`location_within`, `location_distance`), instead of a separate native
  query. Hibernate Spatial still isn't needed: `Product` maps the point as a read-only column that
  only queries use.
- `latitude`, `longitude` and `radiusKm` must be given together. Results are nearest first when
  there are no search words, and by name otherwise.
