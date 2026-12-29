# 0037: Minimum order quantity, and suggestions while searching

- Status: Accepted
- Date: 2026-12-29

## Context
Wholesalers sell many products only from a certain quantity on. The rules knew a minimum order *value* for the whole
order, so buyers learned about quantities only from a rejected quote. And a search ran only once it was sent, so buyers
had to guess which words suppliers use.

## Decision
- **A product can have a minimum order quantity,** from 2 to 10,000,000. Empty means none; 0 and 1 are stored as none. It is
  set on the product form or by a column of the price list. An import without that column keeps what is there.
- **The server enforces it with the other rules.** A quote with less is refused, for the website, the chat and assistants
  alike, and the reason names the SKU and the minimum. The pages start at the minimum and refuse less, but only to help.
- **Everyone who sees the product sees the minimum,** also visitors who don't see its price. It isn't a secret: a
  buyer needs it to ask at all.
- **Suggestions are names, not products.** After two letters the search box offers up to 3 categories and 7 product names
  from the suppliers the reader could search anyway. Every typed word must be in the name, and the last one may be
  unfinished. A category opens its products; a name searches for it. While only one supplier is searched, only its names
  are offered. No supplier is named, so none is favoured.
- **They have their own limits,** 300 a minute and 10,000 a day per buyer or network address, so typing never uses up
  searches. The page waits 200 ms after the last letter. Without an answer the box works as before.
- **At most 500 matching products are read** per suggestion, which keeps two letters as fast as ten.

## Options considered
- **The minimum in the business rules, per category or supplier:** fewer clicks for some, but price lists have it per product.
- **Order multiples (only whole boxes of 12):** useful, but a second rule. Later, if suppliers ask.
- **Suggesting what others searched for:** better with many users, but it stores searches and can show private ones.
- **A search engine such as Elasticsearch:** corrects typing errors, but one more service. PostgreSQL is fast enough.

## Consequences
- With very common letters the 500 products read are not all there are, so a good name can be missing until more is typed.
- Typing errors get no suggestion.
