# 0039: Subcategories, and filters by product details

- Status: Accepted
- Date: 2026-12-29

## Context
The shop's categories were one flat list, of which only the first 20 by name appeared. And a buyer who wanted 25 mm PVC
could only type it: the fields suppliers describe products with (ADR 0020) were filters for assistants, not for people.

## Decision
- **A category can be under another one of the same supplier,** two levels in all. The database refuses a parent of
  another supplier. A category with subcategories can't be put under another one or be deleted.
- **Looking in a category includes its subcategories,** in the shop, for buyers, assistants and the supplier's dashboard.
  Each category keeps its own fields; nothing is inherited.
- **Across suppliers, names still match.** Only a supplier's own structure decides where its products are found, so nobody
  can move someone else's. The menu shows a name once: under the parent that most suppliers give it. If that parent is
  itself under another one, the name stands alone, so the menu never has three levels.
- **The menu has up to 200 categories,** those with the most products.
- **Filters come from public fields only,** in the chosen category and its subcategories, with how many products have each
  value. They count the category's products, not what other chosen filters leave over. At most 12 filters of 20 values
  each; only those that narrow something. Numbers with more different values, and dates, are a range. Long text is no filter.
- **Several values of one field mean any of them;** different fields must all match. Assistants can now send a list for
  text, numbers and dates too.
- **A number field whose suppliers use different units is not offered:** "1 to 5" would mix kg and g.
- **The address holds the filters** as `f=size:25`, `f=year.min:2018`. The server checks them against each supplier's
  fields as before, at most 10 fields and 50 values.

## Options considered
- **One fixed category tree for everyone, as Alibaba has:** comparable, but someone must maintain it and place every
  supplier's products. Worth it with many suppliers.
- **Any depth:** harder to show and to use; small suppliers have few categories.
- **Counts that follow the other filters:** nicer, but every click counts everything again.

## Consequences
- Two suppliers who name the same thing differently ("Size" and "Diameter") give two filters. Starter templates help.
- A parent's number can be lower than the sum of its subcategories, when some suppliers don't put them there.
