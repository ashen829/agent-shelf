# 0008: Supplier order rules and the order check

- Status: Accepted
- Date: 2026-12-05

## Context
M3's second slice adds the rules that apply to a whole order, not to one product: a minimum order
value, a maximum discount, how long a quote stays valid and where the supplier delivers. Agents
(M4) and quotes (M5) need one place that says whether an order is acceptable and what it costs,
and the supplier needs to try an order in the dashboard and see what an agent would get.

## Decision
One `supplier_rules` row per supplier, edited on a new Rules page, and an order check in the public
`PriceCalculator`.

The rules (`SettingsRules`, checked on every save):
- **Minimum order value**: a price in the supplier's currency, more than 0, or none.
- **Maximum discount**: more than 0% and at most 90%, with at most two decimals, or none. No
  price an agent sees goes further below the product's base price. The lowest allowed price is
  rounded up to four decimals, so it never ends up below the limit.
- **Quote validity**: 1 to 90 days, 7 by default. A quote made now expires that many days later.
- **Delivery areas**: up to 200 free-text names of 1 to 60 characters, such as "Colombo" or
  "Western Province". No areas means the supplier delivers anywhere.

**Delivery areas are names, matched without letter case or extra spaces.** "  colombo " matches
"Colombo", and the check returns the supplier's own spelling. Each name is stored with a key
(trimmed, inner spaces collapsed, lower case) and the same area can't be added twice. Postcodes,
maps and distances are not used: the suppliers we target deliver to a handful of named towns and
districts, and an agent passes on the buyer's words.

**A quantity price deeper than the maximum discount is held at the limit, not refused.** Tiers saved
before the limit existed keep working and simply sell at the lowest allowed price; the order check
and the price preview mark such prices (`limitedByMaxDiscount`) and the Rules page counts the
products affected. New or changed tiers that go deeper than the limit can't be saved
(`TierRules`), with a message that says the lowest allowed price. The price preview doesn't refuse
them: while the supplier edits, it shows such a price held at the limit, which is what buyers
would pay.

**The order check** (`PriceCalculator.quoteOrder`, and `POST /api/v1/rules/order-preview` for the
dashboard): 1 to 50 lines, each product once, quantities 1 to 10,000,000, active products of the
supplier only. It returns each line's price (through the same tier calculation), the subtotal,
whether it meets the minimum, whether the supplier delivers to the area, when a quote would expire,
and `acceptable` (minimum met and area served). It never creates an order or a quote: M5's
`request_quote` will call it and save a `PENDING` quote that the supplier approves.

API: `GET` and `PUT /api/v1/rules/settings` (saved as a whole with the version the supplier loaded;
a stale version is a 409) and `POST /api/v1/rules/order-preview`. A supplier who never saved rules
gets the defaults with version `null`. All tables have `supplier_id` and every query is scoped by
it, with a tenant isolation test.

## Options considered
- **Refuse tiers deeper than the maximum discount**: simpler, but setting a limit would break
  saved price lists, or force the supplier to fix every product before the limit could be saved.
- **Delivery areas from a fixed list or postcodes**: exact, but needs a list per country and buyers
  rarely say a postcode. Can be added later as another kind of area.
- **Minimum order quantity per product**: common too, but not asked for in M3; the line shape
  leaves room for it.
- **Check orders in the browser**: no request per check, but a second copy of the rules. The page
  asks the server, so it shows exactly what an agent will get.

## Consequences
- Easier: M4's `get_price` and M5's `request_quote` call one method and inherit every rule.
- Harder: a quote's prices depend on the rules at the time it is made; M5 must store the prices it
  quoted, not work them out again later.
- Watch: free-text areas depend on the buyer's spelling; agents should be told the supplier's area
  names (M4 can list them).
