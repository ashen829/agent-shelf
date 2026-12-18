# 0019: Visual design and design tokens

- Status: Accepted
- Date: 2026-12-18

## Context
The dashboard used Angular Material's default look: a bright blue toolbar, a flat list of seven
links, Roboto, and each page styling itself with its own sizes and colours. Helpers were copied
between pages (the screen-reader-only class existed six times), the dashboard still showed
"Coming in M2/M3/M4" for features that exist, and nothing told a supplier which quotes were
waiting for them. The redesign must stay on Angular Material (ADR 0004), add no runtime
dependency, and keep every accessible name the browser tests use.

## Decision
- **Who it is for:** small wholesalers working through a back office, often on a phone. The
  design is quiet and practical: white panels on a cool grey page, one deep teal for actions, no
  gradients, glow, glass or decorative motion. Motion only answers what the user does.
- **One accent where it matters:** quotes waiting for the supplier's answer. They lead the
  dashboard (a panel with an amber edge) and are counted next to "Quotes" in the menu. The count
  is hidden from the link's name and given as its description, so the link is still "Quotes" for
  screen readers and tests.
- **Palette:** generated with `ng generate @angular/material:theme-color` from primary `#0F6E6E`,
  tertiary `#9A5B00`, neutral `#68717B` and error `#B3261E` (`src/styles/_theme-colors.scss`,
  high-contrast mixins included). Status colours (waiting, success, danger, neutral) are text on a
  light tint with at least 4.5:1 contrast.
- **Type:** IBM Plex Sans 400/500/600, Latin subset, self-hosted in `public/fonts/` with its SIL
  Open Font License (replaces Roboto). Its tabular figures line up prices and counts.
- **Tokens:** Material's `--mat-sys-*` variables plus our own `--app-*` variables in
  `src/styles.scss` for page colour, lines, status colours, a 4 px spacing scale, type sizes and
  layout widths. Components use only these variables, never fixed colours or sizes, and still
  style Material only through its token mixins.
- **Layout:** a white top bar, and a side menu grouped into Products (Catalog, AI suggestions,
  Rules) and Buyers (Quotes, Insights, Agent access). Below 960 px the menu opens from a button
  and slides in under the top bar. Content is at most 1120 px wide.
- **Shared pieces** in `src/app/shared/`: `app-brand`, `app-page-header`, `app-panel`, `app-stat`,
  `app-status-chip` and `app-empty-state`, plus `relativeTime()`. Pages are built from these
  instead of their own copies.
- **Form fields:** Material's filled fields, recoloured through its form-field tokens (a light
  grey box with a thin line). Outlined fields were tried and dropped: their floating label sits on
  top of the field and takes the click, and setting the appearance app-wide at startup added
  about 105 kB to the first download.
- **Panels are not landmarks by default.** A panel's heading is an h2; only a panel worth jumping
  to (quotes waiting) is a named region, because a region's name also labels the fields inside it.
- **Tables on small screens** (`.app-card-table` in `styles.scss`): below 720 px of room, measured
  with a container query so it also works on laptops with the menu open, each row becomes a card.
  The table keeps explicit roles, so screen readers still read cells with their column names.
- **Links between pages carry what they point at:** a waiting quote on the dashboard opens that
  quote (`/quotes?open=<id>`), and the menu's count refreshes as soon as a quote is decided.
- **Shared page styles** in `styles.scss`: `.app-alert`, `.app-warning`, `.app-back`,
  `.app-empty`, `.app-form-row` and `.app-form-actions`.
- **Rolled out in four slices:** foundation and dashboard first (the theme restyles every page at
  once), then the catalog pages, the remaining pages, and sign-up/login with a final responsive,
  accessibility and performance pass.

## Consequences
- Every page changes look as soon as the theme lands; slices 2 to 4 rework page layouts on top.
- The first download got much smaller: 642 kB before the redesign, 560 kB without the Material
  toolbar and list, and 354 kB (90 kB compressed) once the signed-in layout loads after sign-in
  like the pages do. The warning budget is now 400 kB, so a regression shows in every build.
- Tables that scroll sideways are keyboard-focusable named regions ("…, table"), so keyboard users
  can scroll them; the browser tests run the WCAG checks on every signed-in page on a phone and a
  desktop screen.
- The topbar height lives in a token and in the shell (for the phone menu's offset); change both
  together.
- No screenshot comparison runs in CI; layouts are checked by eye at phone, tablet and desktop
  sizes, and structure and accessibility by the unit tests and the axe checks in the browser tests.
