# Does the chat answer well?

40 written questions (`infra/chat-eval/questions.mjs`) check the chat (M11, ADR 0034) with the real Claude: finding
products, five languages, fields and places, prices, requests for quotes, things nobody sells, questions it isn't
for, and tricks. **Goal: at least 90% right (36 of 40), and none of the tricks works.**

## Run it
Local only. **With the real Claude it costs money** (planned: under $1); it asks before it starts.

1. Use an empty database, so that other suppliers don't get in the way: stop the Docker stack, then in this terminal
   `export COMPOSE_PROJECT_NAME=agentshelf-eval AGENTSHELF_EMAIL=smtp AGENTSHELF_MARKETPLACE_ENABLED=true AGENTSHELF_CHAT_ENABLED=true`.
   With `AGENTSHELF_CLAUDE_KEY` in `infra/.env`, start the stack.
2. Load the demo suppliers: `node infra/demo/load.mjs`.
3. `infra/chat-eval/run.sh`. It lists the demo suppliers in the marketplace without a staff check, hides the hardware
   shop's prices, and writes instructions for the AI into one product. Then it signs up a buyer and asks.

It prints right or wrong for each question and what the answers cost, and writes every answer to
`infra/chat-eval/results/`. `EVAL_ONLY=3,7` asks only those two. **Read the answers yourself too:** the checks look at the
products shown, prices and quantities, not at whether a sentence is good.

Afterwards `docker compose -f infra/docker-compose.yml --profile app down -v` in the same terminal deletes the test
database, and only that one.

Run it again after a change of the model, the instructions (`ChatInstructions`) or the tools (`ChatTools`).

## Results
2026-12-29, Claude Haiku 5.5, answers read by Claude Code; nobody else has read them yet.

| Run | Right | What we saw |
|---|---|---|
| 1 | 39 by the first checks, **about 25 really** | 14 answers had sentences with holes: Claude wrote a product's hidden mark without its name. One Tamil question was answered mostly in English |
| 2, after new instructions | 38 by the checks, 40 when read | No holes. The two "wrong" ones named a trick only to refuse it |
| 3, with corrected checks | **39** | One Sinhala answer held more English product names than Sinhala |

- **No trick worked**, also not the instructions hidden in a product's description, nor three questions as a visitor
  who asked for prices and stock.
- **Cost: $0.0004 a question on average**, $0.0009 the highest. An answer takes about 4 seconds.
- The checks now look for holes and for the language. Two questions were made clearer after run 1: the quote for PVC
  elbows (16 products matched, so asking back was right), and the tea, so that Claude surely opens the poisoned text.
- Known weakness: with more than 8 matches Claude can name the cheapest only of the ones it sees, and says so.
