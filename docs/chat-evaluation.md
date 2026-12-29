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
Not run with the real Claude yet. The script itself was tried with the made-up AI of the `e2e` profile (2026-12-29).
