# 0021: Product photos in S3-compatible storage, processed in the background; videos as links

- Status: Accepted
- Date: 2026-12-21

## Context
Suppliers want photos and videos on their products, and buyers' AI assistants should be able to
show them. Uploaded files are untrusted: a file can lie about its type, carry scripts (SVG), hide
the owner's GPS position in its metadata, or decompress to billions of pixels and exhaust memory.
Media must not slow the app down, must not be served from the app's own origin, and must keep
storage costs predictable. The architecture already plans file storage behind a port.

## Decision
- **A new `media` module** owns files, their processing and their links. It stores
  `media.media_item` rows with these columns:
  - supplier;
  - owner kind (`PRODUCT` now) and owner ID;
  - kind (`PHOTO` or `VIDEO_LINK`);
  - status (`UPLOADED`, `READY` or `REJECTED`, with a reason);
  - content type, size, width, height and SHA-256;
  - storage keys and alt text;
  - position, timestamps and `@Version`.

  It references the product by ID only. `MediaApi` gives other modules the ready media of products.
  Catalog doesn't depend on media; the agent gateway reads both.
- **A `FileStorage` port** with an S3 adapter (AWS SDK for Java v2 S3 client, path-style access,
  any S3-compatible service) and an in-memory adapter for unit tests. There are two areas:
  - private, for originals;
  - public, for processed images.
- **Upload:** `POST` to the backend as multipart, then a background job processes the file.
  - **Limits:**
    - 10 MB per file;
    - 20 photos per product;
    - a storage quota per supplier (setting, default 2 GB);
    - a rate limit on uploads.
  - **Type:** the server reads the file's first bytes and ignores the name and the browser's
    content type. It accepts JPEG, PNG and WebP. It refuses SVG (it can carry scripts) and every
    other type.
  - **Storage:** the original is stored privately with status `UPLOADED`.
- **Processing job** (db-scheduler, like imports):
  - It reads the image size from the header first and refuses anything over 40 megapixels before
    decoding.
  - It decodes with Java ImageIO and the TwelveMonkeys plug-ins (pure Java; they add WebP reading).
  - It writes a large version (at most 2,000 px wide) and a thumbnail (400 px), as JPEG, or as PNG
    when the image has transparency. Re-encoding drops all metadata, including GPS position.
  - The status becomes `READY`, or `REJECTED` with a reason the dashboard shows.
  - Jobs are idempotent and retried with backoff.
- **Serving:**
  - Processed images get random, unguessable keys on a separate media origin
    (`AGENTSHELF_MEDIA_PUBLIC_URL`: a bucket or CDN domain), never on the app's origin.
  - Each object is stored with a fixed `Content-Type`, `Content-Disposition: inline` and
    `X-Content-Type-Options: nosniff`.
  - They are public, so buyers' AI clients can load them without signing in. The dashboard tells
    suppliers that photos are shown to buyers.
  - Originals are never served.
- **Videos are links only** in M7: `https` links to YouTube or Vimeo, checked against that list and
  normalised. There are at most 5 per product. The server never fetches them. Uploading video files
  needs transcoding, more storage and more checks, and stays in "Later".
- **Bulk photos:** the dashboard can upload many files at once and match each file name to a SKU
  (`PVC-20.jpg` belongs to `PVC-20`). Files without a matching SKU are listed, not guessed.
- **No photos from links in import files.** The server would fetch addresses that someone else
  chose, which can be abused to reach internal systems (SSRF). It needs its own ADR if suppliers
  ask for it.
- **Clean-up job:** deletes media rows and stored files of deleted products, and uploads that never
  finished processing.
- **Local development and tests use SeaweedFS** (Apache 2.0, one container with an S3 endpoint), in
  Docker Compose and as a Testcontainers `GenericContainer`. The production storage service (for
  example AWS S3 or Cloudflare R2) is chosen in the M8 hosting ADR.

## Options considered
- **S3-compatible object storage (chosen):** the industry standard, cheap, served by many providers,
  and works with a CDN.
- **Files in PostgreSQL** (like import files, ADR 0005): simple for small temporary files, but
  photos would bloat the database and its backups, and every image would go through the app.
- **The server's disk:** breaks the stateless backend that runs on many instances.
- **MinIO for local development:** its community edition stopped publishing images in 2025 and
  was later archived.
- **Garage:** AGPL, and it needs a cluster layout command before first use.
- **LocalStack:** large, and its free edition now needs an account token.
- **Uploading straight to storage with presigned links:** saves app bandwidth, but the server must
  still check and re-encode every file, so the gain is small at our sizes. Revisit if uploads grow.

## Consequences
- Two new dependencies: the AWS SDK S3 client and TwelveMonkeys ImageIO. There is one more container
  in local development and CI.
- Image processing uses CPU in background jobs, never in a request.
- Photos are public by link. Suppliers are told, and links can't be guessed.
- Storage costs grow with photos. Quotas, size limits and the clean-up job keep them bounded.
- TwelveMonkeys can read WebP but not write it, so processed images are JPEG or PNG.

## Settled while building slice 7d (2026-12-23)
- No conditional beans: the storage bean is chosen from the bound `MediaProperties`. With photos
  off it is a stub that refuses every call, and the endpoints answer 404.
- The upload counter commits in its own transaction, so refused uploads still count against the
  limit of 30 a minute.
- Width and height are stored after the EXIF rotation. An image with transparency (PNG or WebP)
  becomes PNG; everything else becomes JPEG at quality 0.85.
- S3 object metadata can't set `X-Content-Type-Options: nosniff`. The public bucket's CDN or proxy
  adds it in M8, together with HTTPS.
- The dashboard's Content Security Policy allows images from one more origin, the storage's,
  given to the frontend container as `MEDIA_ORIGIN`.
- Local development and CI use SeaweedFS 4.59 (`--profile media`); production uses any
  S3-compatible service.

## Settled while building slice 7d.2 (2026-12-25)
- Video links live in `media_item` with kind `VIDEO`: one list, one order and one limit (20
  photos and videos together) per product. Accepted: `youtube.com/watch?v=`, `/shorts/`,
  `/embed/`, `/live/`, `youtu.be/`, `youtube-nocookie.com/embed/`, `vimeo.com/<number>[/<hash>]`
  and `player.vimeo.com/video/<number>[?h=<hash>]`, over http or https, with no user info or
  port. The server keeps only the provider and the checked ID and rebuilds the link; the
  dashboard shows it as a link, not an embedded player, so the CSP needs no frame sources.
- Upload by SKU uses the multipart file name, only to find the product: the exact name (without
  folders and extension) first, then without a `_n` or ` (n)` suffix. A dash is never a suffix,
  because many SKUs contain one. A file that matches no product counts toward the upload limit.
- The dashboard uploads bulk photos one at a time and waits out `429` using `Retry-After`, so the
  30-a-minute limit stays as it is.
- Product covers come from one query (`DISTINCT ON (product_id)`) for the products on the page;
  `catalog` still never calls `media`.
