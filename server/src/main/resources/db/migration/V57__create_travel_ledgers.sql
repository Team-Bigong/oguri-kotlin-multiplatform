CREATE TABLE travel_ledgers (
    travel_plan_id UUID PRIMARY KEY REFERENCES travel_plans(id) ON DELETE CASCADE,
    revision BIGINT NOT NULL CHECK (revision > 0)
);

CREATE TABLE travel_ledger_expenses (
    id UUID PRIMARY KEY,
    travel_plan_id UUID NOT NULL REFERENCES travel_ledgers(travel_plan_id) ON DELETE CASCADE,
    revision BIGINT NOT NULL CHECK (revision > 0),
    description VARCHAR(150) NOT NULL CHECK (btrim(description) <> ''),
    category VARCHAR(20) NOT NULL CHECK (category IN ('RESTAURANT', 'CAFE', 'SIGHTSEEING', 'LODGING', 'TRANSPORT', 'SHOPPING', 'OTHER')),
    expense_date DATE,
    visit_id UUID,
    payer_id VARCHAR(100) NOT NULL,
    participant_ids VARCHAR(100)[] NOT NULL CHECK (cardinality(participant_ids) > 0),
    included_in_budget BOOLEAN NOT NULL,
    currency_code VARCHAR(3) NOT NULL,
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    krw_per_major_unit NUMERIC NOT NULL CHECK (krw_per_major_unit > 0),
    rate_as_of TIMESTAMPTZ,
    amount_krw BIGINT NOT NULL CHECK (amount_krw >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT statement_timestamp(),
    deleted_at TIMESTAMPTZ,
    delete_request_id UUID,
    deleted_by VARCHAR(100),
    CHECK ((deleted_at IS NULL) = (delete_request_id IS NULL)),
    CHECK ((deleted_at IS NULL) = (deleted_by IS NULL))
);

CREATE INDEX travel_ledger_active_expenses_idx
    ON travel_ledger_expenses (travel_plan_id, expense_date DESC NULLS LAST, created_at DESC, id)
    WHERE deleted_at IS NULL;

CREATE INDEX travel_ledger_deleted_expenses_idx
    ON travel_ledger_expenses (deleted_at) WHERE deleted_at IS NOT NULL;

CREATE TABLE travel_ledger_commands (
    travel_plan_id UUID NOT NULL REFERENCES travel_ledgers(travel_plan_id) ON DELETE CASCADE,
    member_id VARCHAR(100) NOT NULL,
    request_id UUID NOT NULL,
    fingerprint VARCHAR(64) NOT NULL,
    affected_id UUID,
    PRIMARY KEY (travel_plan_id, member_id, request_id)
);
