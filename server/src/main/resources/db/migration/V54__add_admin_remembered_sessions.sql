CREATE TABLE admin_remembered_sessions (
    id UUID PRIMARY KEY,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX admin_remembered_sessions_expires_at_idx ON admin_remembered_sessions (expires_at);
