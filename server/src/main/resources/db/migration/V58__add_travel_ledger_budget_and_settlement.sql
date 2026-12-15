ALTER TABLE travel_ledgers
    ADD COLUMN budget_krw BIGINT CHECK (budget_krw > 0);

ALTER TABLE travel_ledger_commands
    ADD COLUMN budget_exceeded BOOLEAN NOT NULL DEFAULT false;

CREATE TABLE travel_ledger_settlements (
    id UUID PRIMARY KEY,
    travel_plan_id UUID NOT NULL REFERENCES travel_ledgers(travel_plan_id) ON DELETE CASCADE,
    payer_id VARCHAR(100) NOT NULL,
    recipient_id VARCHAR(100) NOT NULL,
    amount_krw BIGINT NOT NULL CHECK (amount_krw > 0),
    completed_at TIMESTAMPTZ NOT NULL DEFAULT statement_timestamp(),
    cancelled_at TIMESTAMPTZ,
    CHECK (payer_id <> recipient_id)
);

CREATE INDEX travel_ledger_active_settlements_idx ON travel_ledger_settlements (travel_plan_id, completed_at, id)
    WHERE cancelled_at IS NULL;
