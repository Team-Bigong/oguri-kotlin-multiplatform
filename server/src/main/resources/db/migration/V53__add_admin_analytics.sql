CREATE TABLE analytics_campaigns (
    code VARCHAR(64) PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    source VARCHAR(64) NOT NULL,
    medium VARCHAR(64) NOT NULL,
    android_store_url VARCHAR(1024),
    ios_store_url VARCHAR(1024)
);

CREATE TABLE analytics_events (
    event_id UUID PRIMARY KEY,
    event_name VARCHAR(64) NOT NULL,
    schema_version SMALLINT NOT NULL DEFAULT 1,
    origin VARCHAR(8) NOT NULL CHECK (origin IN ('APP', 'WEB', 'SERVER')),
    occurred_at TIMESTAMPTZ NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT statement_timestamp(),
    member_id VARCHAR(100) REFERENCES members(id) ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED,
    installation_hash VARCHAR(64),
    session_id UUID,
    session_sequence BIGINT,
    platform VARCHAR(7),
    app_version VARCHAR(32),
    os_version VARCHAR(32),
    device_manufacturer VARCHAR(64),
    device_model VARCHAR(64),
    campaign_code VARCHAR(64) REFERENCES analytics_campaigns(code),
    properties JSONB NOT NULL DEFAULT '{}',
    CHECK (member_id IS NULL OR installation_hash IS NULL)
);

CREATE INDEX analytics_event_time_idx ON analytics_events (event_name, occurred_at);
CREATE INDEX analytics_time_idx ON analytics_events (occurred_at);
CREATE INDEX analytics_member_time_idx ON analytics_events (member_id, occurred_at) WHERE member_id IS NOT NULL;
CREATE INDEX analytics_session_time_idx ON analytics_events (session_id, occurred_at) WHERE session_id IS NOT NULL;
CREATE UNIQUE INDEX analytics_first_member_event_idx ON analytics_events (member_id, event_name)
    WHERE event_name IN ('member_registered', 'onboarding_completed');
CREATE UNIQUE INDEX analytics_first_installation_idx ON analytics_events (installation_hash)
    WHERE event_name = 'app_installation_observed';

CREATE TABLE analytics_reception_minutes (
    minute TIMESTAMPTZ PRIMARY KEY,
    accepted BIGINT NOT NULL,
    duplicate BIGINT NOT NULL,
    rejected BIGINT NOT NULL
);

CREATE TABLE analytics_definitions (
    id UUID PRIMARY KEY,
    kind VARCHAR(8) NOT NULL CHECK (kind IN ('REPORT', 'SEGMENT')),
    title VARCHAR(120) NOT NULL,
    definition JSONB NOT NULL,
    definition_version INTEGER NOT NULL,
    pinned BOOLEAN NOT NULL DEFAULT FALSE,
    recent_days SMALLINT CHECK (recent_days BETWEEN 1 AND 90),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT statement_timestamp()
);

CREATE TABLE analytics_store_reports (
    store VARCHAR(8) NOT NULL CHECK (store IN ('PLAY', 'APPSTORE')),
    report_date DATE NOT NULL,
    campaign_code VARCHAR(64) NOT NULL REFERENCES analytics_campaigns(code),
    first_downloads BIGINT NOT NULL CHECK (first_downloads >= 0),
    PRIMARY KEY (store, report_date, campaign_code)
);

CREATE VIEW analytics_exploration_events AS
SELECT event_name, origin, occurred_at, member_id, installation_hash, session_id, session_sequence,
       platform, app_version, os_version, device_manufacturer, device_model, campaign_code, properties,
       NULL::uuid AS plan_key
FROM analytics_events
UNION ALL
SELECT CASE c.entry_kind WHEN 'CREATED' THEN 'travel_created' ELSE 'travel_joined' END, 'SERVER', c.started_at,
       c.member_id, NULL, c.start_session_id, NULL, NULL, NULL, NULL, NULL, NULL, NULL,
       jsonb_strip_nulls(jsonb_build_object('entry_source', c.entry_source, 'recommendation_source', c.recommendation_source)), c.plan_key
FROM travel_usage_cohorts c WHERE entry_kind IN ('CREATED', 'JOINED')
UNION ALL
SELECT 'travel_first_dated_visit', 'SERVER', first_edit.occurred_at, c.member_id, NULL, first_edit.session_id,
       NULL, NULL, NULL, NULL, NULL, NULL, NULL, '{}', c.plan_key
FROM travel_usage_cohorts c
JOIN LATERAL (
    SELECT e.occurred_at, e.session_id FROM travel_usage_edits e WHERE e.plan_key = c.plan_key AND e.has_dated_visit
    AND e.occurred_at >= c.started_at ORDER BY e.occurred_at, e.revision LIMIT 1
) first_edit ON true
WHERE c.entry_kind = 'CREATED'
UNION ALL
SELECT 'travel_displayed', 'SERVER', a.occurred_at, c.member_id, NULL, a.session_id,
       NULL, NULL, NULL, NULL, NULL, NULL, NULL, '{}', c.plan_key
FROM travel_usage_activity a JOIN travel_usage_cohorts c ON c.id = a.cohort_id
WHERE a.kind = 'PLAN_DISPLAYED';

CREATE TABLE analytics_recommendation_flow_steps (
    flow_id UUID NOT NULL,
    source VARCHAR(6) NOT NULL CHECK (source IN ('CITY', 'PERIOD')),
    kind VARCHAR(15) NOT NULL CHECK (kind IN ('EXPOSED', 'CLICKED', 'LOGIN_RESUMED')),
    occurred_at TIMESTAMPTZ NOT NULL,
    member_id VARCHAR(100) REFERENCES members(id) ON DELETE CASCADE,
    PRIMARY KEY (flow_id, source, kind),
    CHECK (kind <> 'LOGIN_RESUMED' OR member_id IS NOT NULL)
);
CREATE INDEX analytics_recommendation_flow_time_idx ON analytics_recommendation_flow_steps (kind, occurred_at);

ALTER TABLE travel_usage_cohorts ADD COLUMN recommendation_flow_id UUID;
CREATE INDEX analytics_recommendation_created_idx ON travel_usage_cohorts (recommendation_flow_id)
    WHERE recommendation_flow_id IS NOT NULL;

CREATE TABLE analytics_verification_events (
    run_code VARCHAR(64) NOT NULL,
    event_id UUID NOT NULL,
    event_name VARCHAR(64) NOT NULL,
    status VARCHAR(9) NOT NULL CHECK (status IN ('accepted', 'rejected')),
    properties JSONB NOT NULL DEFAULT '{}',
    received_at TIMESTAMPTZ NOT NULL DEFAULT statement_timestamp(),
    PRIMARY KEY (run_code, event_id, status)
);

CREATE INDEX analytics_verification_time_idx ON analytics_verification_events (run_code, received_at DESC);
