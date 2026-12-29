-- The request for quotes an answer suggests: product number suggested[i], quantity suggested_quantity[i].
ALTER TABLE chat.question
    ADD COLUMN suggested          INTEGER[] NOT NULL DEFAULT '{}',
    ADD COLUMN suggested_quantity INTEGER[] NOT NULL DEFAULT '{}',
    ADD CONSTRAINT question_suggested_check
        CHECK (cardinality(suggested) = cardinality(suggested_quantity));
