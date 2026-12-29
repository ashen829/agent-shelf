# 0031: The public website is part of the Angular app, built ahead as finished HTML

- Status: Accepted
- Date: 2026-12-29

## Context
M10 needs a public website for suppliers and buyers. Search engines and AI crawlers must read it without
running JavaScript, and it must be fast on a phone. Later slices add pages for signed-in buyers.

## Decision
- **Same app, prerendered.** Angular's own build (`@angular/ssr`, `outputMode: static`) writes one HTML file
  per website page. nginx serves files as before; no Node server runs in production.
- **Addresses.** The website owns `/`, `/for-suppliers`, `/for-buyers`, `/how-results-work` and `/contact`. The
  dashboard moved from `/` to `/dashboard`. Unknown addresses show "Page not found".
- **Website pages don't ask who you are.** Finding out about the session moved from the app's start to a guard
  on the app's own routes. The website makes one call, `GET /api/v1/site`.
- **What differs per installation comes from settings,** through `GET /api/v1/site`: the company, the contact
  address, links to the legal texts and whether the marketplace is open. What isn't set isn't shown. Links must
  be `https://`, or the backend refuses to start. The MCP address is the page's own address.
- **The Content-Security-Policy stays as strict as it was.** Angular's event replay and incremental hydration
  need inline scripts, so they are off. The deployment test fails on an inline script.
- **Search engines:** `SITE_ROBOTS` is `noindex` unless production sets `all`. The app's pages are always
  `noindex`. `robots.txt` and `sitemap.xml` get their host from nginx.
- **Analytics: the web server's log, nothing else.** Page views per path and day come from the nginx access
  log, which has no query strings or referrers and already goes to the log collector (ADR 0026). No cookie, no
  script and no third party, so there is no consent to ask for. The privacy notice names the log.

## Options considered
- **A separate static site (Astro, Hugo):** less JavaScript, but a second toolchain, design system and
  deployment, and the pages for signed-in buyers would still be Angular.
- **A Node server that renders each request:** nothing here changes per request.
- **An analytics service:** another party that receives visitor data, and a consent banner.

## Consequences
- A page is added in two places: `app.routes.ts` and `app.routes.server.ts`, and to `sitemap.xml`.
- The first load of the app grew by about 8 kB compressed. The budget warning is now 450 kB.
- Old bookmarks of `/` show the website; signed-in suppliers reach the dashboard with "Supplier log in".
- We see which pages are read, but not where visitors come from or what they do next.
- The connection steps for Claude and ChatGPT describe other companies' menus. Check them before launch and
  every few months.
