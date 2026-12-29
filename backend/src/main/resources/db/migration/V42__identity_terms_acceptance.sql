-- Who accepted which version of the terms, and when (M10 slice 10c, ADR 0033). Rows are only added.
CREATE TABLE identity.terms_acceptance (
    account_kind VARCHAR(10)  NOT NULL CHECK (account_kind IN ('SUPPLIER', 'BUYER')),
    account_id   UUID         NOT NULL,
    version      VARCHAR(40)  NOT NULL,
    accepted_at  TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (account_kind, account_id, version)
);
