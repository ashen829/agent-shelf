# 0034: A chat on the website, for buyers and visitors

- Status: Accepted
- Date: 2026-12-29

## Context
Many buyers won't connect an assistant to Claude or ChatGPT. The website already has a search page for signed-in
buyers (ADR 0032), but not one that understands "200 bags of rice near Colombo". The owner wants a chat that
everyone can use, with a few free questions for visitors without an account.

This is the first feature where strangers make us call an AI model while they wait. We pay for every question,
visitors can't be identified reliably, and product texts from suppliers go into the prompt.

## Decision
**Where it lives**
- New module `chat`: conversations, limits, spending, and the port `ChatModel`. It reaches the marketplace through a
  small public API of `agentgateway`, on the same services as the MCP tools and the search page, so hidden
  prices, stock, locations and fields stay hidden. MCP tools still never call an AI model.
- Off by default: `AGENTSHELF_CHAT_ENABLED`, and `AGENTSHELF_CHAT_VISITORS_ENABLED` for visitors.

**The model**
- Claude Haiku 5.5 at low effort, through the Messages API and the Java SDK we already use. Our server runs the
  loop: at most 5 model calls and 60 seconds per question. Model and prices are settings.
- Tools: list categories, search products, get a product, get a price, and *suggest a request*. None of them
  changes anything.
- The answer is streamed (server-sent events), so people see at once that something happens.
- When Claude declines, fails or is too slow, the page says so and links to the search page.

**What people see**
- Product cards are built by the server from the tool results, never from the model's text. Only products found in
  this conversation can appear, and every price comes from `PriceCalculator`.
- The model's text is shown as text: no HTML, links or images.
- **The chat never sends a quote request.** It suggests products and quantities. The buyer adds them to the request
  of ADR 0032, checks it and sends it. The supplier still approves every quote.
- The page says that it is an AI and can be wrong.

**Visitors and buyers**

| | Visitor | Signed-in buyer |
|---|---|---|
| Questions a day | 5 per browser, 20 per network address | 50 |
| Suppliers | only those who allow it | all listed |
| Products per search | first 5, no further pages | as on the search page |
| Prices and stock | "sign in to see" | as the supplier chose |
| Request a quote | after signing up | yes |

- **Suppliers choose** whether visitors without an account may find their products. Off by default, like the
  other choices in ADR 0027. This changes ADR 0032, where only signed-in buyers search.
- An IPv6 network counts as one address (its first 64 bits).
- A visitor is known by a random value in a cookie of its own, set with the first question and kept for 400 days, the
  longest browsers allow. We store only its hash. After logging in within the same browser, the visitor's chats move
  to the buyer's account. On a shared computer that can be somebody else, so the page tells visitors to delete their
  chats when they leave.

**Money**
- A monthly limit for the whole chat (default $20), of which visitors can use half. In one day buyers together can
  use $2 and visitors $1, so that one bad day can't use up the month.
- Before each question the server reserves its highest possible cost in PostgreSQL, then replaces it with the
  real cost from the token counts. So many questions at once can't pass the limit. When it is reached, the chat
  pauses and the search page goes on working.
- A question is limited to 1,000 characters and a conversation to 20 questions, because history is sent again
  each time. The model reads about 15,000 tokens of it and 20,000 tokens of product data for one answer at most, and
  never goes on after a call of 70,000: over 100,000 tokens the price is five times as high.
- A question is given back only if the provider never answered. Otherwise people could ask without end by making
  answers fail.
- The owner also sets a spending limit in the Claude Console, in case ours has a bug.

**Data**
- Conversations are stored on the server, never taken from the browser: a browser could invent earlier answers.
  Only their owner can read them.
- **Past chats are kept** (owner's decision). A buyer opens them on any device until deleting them. A visitor
  opens them in the same browser; once the cookie is over nobody can, and a job deletes them.
- We store which products an answer showed, not their prices. A past chat shows today's products and prices, and
  nothing a supplier has hidden or taken down since. **The sentences of an old answer stay as they were written**, like
  an email already received; they can name a price that is hidden today.
- We don't add the buyer's name, email or company to the prompt. We never log the text of messages.
- Tokens and cost are stored per question, without the text.

## Risks and answers
- **Instructions hidden in product texts or questions:** the model has no tool that changes anything and no
  access to private data, so a trick can at worst give a wrong text. Tests include such attempts.
- **Used as a free chatbot:** the prompt keeps it to products and quotes. The limits stop what gets through.
- **Many addresses, one abuser:** limits per browser and address can be avoided. The daily limit for
  visitors is what holds. An abuser can use it up and pause the chat for other visitors, not for buyers.
- **Copying catalogs:** 5 products per search, no prices, and the supplier's choice.
- **Slow answers filling the server:** a time limit, and a maximum number of answers at once per instance: 40, of
  them 20 for visitors, 3 for one person and 5 for one network address.

## Cost (estimate, to be measured)
At $0.10 per million input and $0.50 per million output tokens, a usual question (3 model calls, about 20,000 input
and 800 output tokens) costs about $0.0024. $20 pays for about 8,000 questions a month. The highest possible cost of
one question is $0.045; that much is set aside while it is answered.

## Options considered
- **Only signed-in buyers:** safer and cheaper, but visitors can't try it. The owner chose visitors with limits;
  the two switches allow starting with buyers.
- **Claude Managed Agents:** Anthropic runs the loop. It is in beta, adds a charge for running time and keeps
  the history until we delete it. Our tools are few and the loop is short.
- **Calling our own `/mcp` from the model:** needs a public address and a token per visitor, and we could not
  build the cards ourselves.
- **A larger model:** better answers, at 20 times the price or more. Only if the tests show that Haiku isn't enough.
- **A CAPTCHA:** an outside service and one more hurdle. Added only if abuse shows up.
- **Deleting chats after 24 hours:** less personal data, but people expect to find past chats, as in ChatGPT and Claude.

## Consequences
- The first feature with a running cost per visitor. The search page and the assistants still cost us nothing.
- Conversations go to Anthropic. The privacy notice, the buyer terms and the supplier agreement must say so
  before the chat is switched on, and a lawyer checks them.
- Until suppliers allow visitors, visitors find little. The listing page has to explain the choice well.
