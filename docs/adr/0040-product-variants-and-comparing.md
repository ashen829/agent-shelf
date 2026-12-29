# 0040: Product variants, and comparing products

- Status: Accepted
- Date: 2026-12-29

## Context
A pipe in twelve sizes filled a page of results, and a buyer on one size couldn't see the others. Buyers also had no
way to put products of different suppliers next to each other.

## Decision
- **Each variant stays a product** with its own SKU, price, stock, minimum, photos and field values. Quotes, prices, rules
  and imports work as before.
- **Products of one supplier with the same variant group in the same category are variants of each other.** The group is
  a text of up to 100 characters, compared ignoring case, on the product form or in a column of the price list. An import
  without that column keeps what is there. Buyers don't see it: it is only a key.
- **What differs comes from the category's fields:** up to 3 fields that buyers see and whose values are not all the same,
  such as size and colour. The product page offers them as choices. Without such fields it lists the variants by name.
- **The website shows a group as one card** with how many variants match. The best match of the chosen order stands for it.
  Assistants still get every variant, and `get_product` lists the others.
- **At most 50 variants** are listed for a product.
- **Comparing is done in the browser:** up to 4 products, on `/shop/compare` for visitors and `/buyer/compare` for buyers.
  The products are in the address, so a comparison can be shared. Each is read like its own page, so what is hidden stays hidden.
  The chosen products stay in the browser tab.

## Options considered
- **A parent product with options and variants under it:** the common model of shop systems, but it changes quotes, prices,
  imports and every agent tool, and price lists have one row per variant anyway.
- **Guessing variants from similar names:** wrong too often. AI could suggest groups later, for the supplier to approve.

## Consequences
- Suppliers with two different things to choose need a field for each in the category, visible in the marketplace.
- Opening a comparison counts as opening each product, in limits and in insights.
