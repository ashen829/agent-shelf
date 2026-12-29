# 0038: Messages on a quote, and counter-offers

- Status: Accepted
- Date: 2026-12-29

## Context
A quote was one question and one answer. A buyer who wanted to know something had to wait for the approval to get an
email address, and a supplier who could only offer something else had to approve it, unasked, or reject it.

## Decision
**Messages**
- **Buyer and supplier write to each other on a marketplace quote,** as plain text of at most 1,000 characters. Agents
  with a supplier's own key have no inbox, so their quotes have no messages.
- **People write, assistants don't.** No MCP tool reads or sends messages. A supplier's text can't steer a buyer's
  assistant that way, and an assistant can't write in a buyer's name.
- **Writing is possible while the quote is waiting, offered or approved.** Afterwards the messages stay readable.
- **Limits:** 10 messages in a row without an answer, 100 per quote. A suspended buyer or supplier can't write.
- A message counts as read when the other side opens the conversation (its own call, reading alone changes nothing).

**Counter-offers**
- **The supplier can make an offer instead of approving:** other quantities or prices, or fewer products. The quote is
  then `OFFERED` and the buyer accepts it (`APPROVED`) or declines it (`DECLINED`, with an optional reason).
- **The golden rule holds:** nothing is approved that the supplier didn't agree to. The buyer can only accept the exact
  offer they saw (the version is checked), and accepting is no order and no payment.
- **Only the buyer accepts, on the website.** An assistant sees the offer in `get_quote_status` and is told so.
- An offer is valid for the supplier's quote days, and accepting starts them again. An offer not answered expires.
- The supplier can replace an open offer with another (at most 10 per quote) or withdraw it by rejecting the quote. The
  last offer is kept, earlier ones are not.
- An offer shows its prices, also when the supplier otherwise gives them by quote only. What was left out is named.

**Emails**
- Buyers now get emails too: when a supplier answers and when there is a new message. Suppliers hear about messages and
  answers to offers. At most one email per person in five minutes, sent by the digest job (ADR 0014).
- **No email repeats a message** or any text of the other side, except a supplier's name that staff checked.
- What is still to be told is in `quotes.quote_news`, one row per quote, side and topic, removed once told. This is the
  outbox table ADR 0014 expected. News read before the email goes out isn't sent.

## Options considered
- **Buyers offer a price too:** real bargaining, but more states. A message can say it today, and the supplier can offer it.
- **"Approve with changes" only as an offer:** cleaner, but agents with a key have nobody to accept. Both stay.
- **Live chat (WebSocket):** needs shared state between instances. The page checks again when the reader comes back to it.
- **Files in messages:** useful for drawings, but needs scanning and storage rules. Later.

## Consequences
- Messages can hold personal data. They live as long as the quote (privacy notice).
- Staff can't read messages; a buyer reports a supplier as before, and a supplier writes to support about a buyer.
