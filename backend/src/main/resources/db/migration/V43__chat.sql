-- The chat on the website (M11, ADR 0034).
CREATE SCHEMA chat;

CREATE TABLE chat.conversation (
    id            UUID         PRIMARY KEY,
    buyer_id      UUID         NOT NULL,
    title         VARCHAR(80)  NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    last_asked_at TIMESTAMPTZ  NOT NULL
);

CREATE INDEX conversation_buyer_idx ON chat.conversation (buyer_id, last_asked_at DESC, id);

-- One question and its answer. "found" holds the products the tools found for it that were new in
-- this conversation: product number n of the conversation is the n-th over all its questions.
-- "shown" holds the numbers of the products the answer mentions. Prices are never stored.
CREATE TABLE chat.question (
    id                 UUID           PRIMARY KEY,
    conversation_id    UUID           NOT NULL REFERENCES chat.conversation (id) ON DELETE CASCADE,
    place              INTEGER        NOT NULL CHECK (place >= 0),
    text               TEXT           NOT NULL,
    status             VARCHAR(10)    NOT NULL
        CHECK (status IN ('ANSWERING', 'ANSWERED', 'DECLINED', 'FAILED')),
    answer             TEXT           NOT NULL DEFAULT '',
    found              UUID[]         NOT NULL DEFAULT '{}',
    shown              INTEGER[]      NOT NULL DEFAULT '{}',
    model              VARCHAR(60)    NOT NULL,
    input_tokens       BIGINT         NOT NULL DEFAULT 0,
    output_tokens      BIGINT         NOT NULL DEFAULT 0,
    cache_read_tokens  BIGINT         NOT NULL DEFAULT 0,
    cache_write_tokens BIGINT         NOT NULL DEFAULT 0,
    cost_usd           NUMERIC(12, 6) NOT NULL DEFAULT 0,
    asked_at           TIMESTAMPTZ    NOT NULL,
    finished_at        TIMESTAMPTZ,
    UNIQUE (conversation_id, place)
);

-- One answer at a time in a conversation.
CREATE UNIQUE INDEX question_answering_idx ON chat.question (conversation_id)
    WHERE status = 'ANSWERING';

-- Questions asked per day, by whom.
CREATE TABLE chat.daily_questions (
    kind  VARCHAR(10) NOT NULL CHECK (kind IN ('BUYER')),
    key   VARCHAR(64) NOT NULL,
    day   DATE        NOT NULL,
    count INTEGER     NOT NULL,
    PRIMARY KEY (kind, key, day)
);

-- What the AI cost in a window, with the highest possible cost of answers still being written.
CREATE TABLE chat.spending (
    kind         VARCHAR(10)    NOT NULL CHECK (kind IN ('MONTH')),
    window_start DATE           NOT NULL,
    amount_usd   NUMERIC(14, 6) NOT NULL,
    PRIMARY KEY (kind, window_start)
);
