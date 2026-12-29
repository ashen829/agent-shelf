# 0035: A public storefront that ends in a quote request, not a payment

- Status: Accepted
- Date: 2026-12-29

## Context
The website explained AgentShelf, but nobody could look at products without an account. The owner wants it to work like
a large online shop (Alibaba, Amazon, Daraz): a home page with products, categories, filters, product and supplier pages.
Payments stay out: every quote still needs the supplier's approval.

## Decision
- **Addresses.** `/` is the shop's home page. Everything else is under `/shop`: the product grid with its filters in the
  address, `/shop/categories`, `/shop/products/{id}`, `/shop/suppliers` and `/shop/suppliers/{id}`. While the shop is off,
  `/` shows the earlier page for suppliers.
- **Off by default**: `AGENTSHELF_STOREFRONT_ENABLED`. It also needs the marketplace.
- **The supplier decides, as before.** Only suppliers who let visitors find their products are in the shop. A new choice,
  "show my prices to visitors", is off for everyone. It covers prices and whether a product is in stock, and works only while the supplier shows
  prices to buyers. Without it the shop says "Price by quote". The number in stock is never shown.
- **What is hidden can't be guessed.** Price filters, the in-stock filter and price sorting use only suppliers who show
  those values; when sorting by price, all others come last, in the published order.
- **Results keep the published order** (ADR 0027) unless the visitor chooses another one. Nobody can pay for a place, also not
  on the home page: suppliers take turns there, products with a photo first, and the mix changes daily.
- **Its own read-only API**, `GET /api/v1/shop/**`, on the same services as the buyers' search. The chat for visitors is
  unchanged: it never shows prices.
- **Limits per network address**, counted in PostgreSQL under a hash: 240 calls a minute and 10,000 a day. At most 10
  pages of 24 products per search, so copying a catalog is slow.
- **Asking for a quote needs a buyer account.** The button leads through the sign-in to the same product for buyers.
- **Rendered in the browser.** The home page is still built ahead as HTML. Product pages change all the time and are drawn by
  JavaScript, which Google runs. They have their own titles and descriptions, and a sitemap made by the backend.

## Options considered
- **A Node server that renders product pages:** better for link previews and for crawlers without JavaScript, but one more
  service to run and secure. Reconsider it when search traffic matters.
- **Showing prices of everyone who shows them to buyers:** they agreed to show them to signed-in buyers only.
- **One combined list for buyers and visitors:** buyers see more suppliers than visitors do.

## Consequences
- What visitors look at is not counted in suppliers' insights yet: search engines would inflate the numbers.
- A crawler that hides behind many addresses can still copy what suppliers made public.
- Links shared in chat apps show the general AgentShelf preview, not the product.
