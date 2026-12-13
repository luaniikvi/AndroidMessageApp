CREATE TABLE domain.list_snapshots (
  id uuid PRIMARY KEY,
  actor_id uuid NOT NULL REFERENCES domain.users(id),
  scope text NOT NULL,
  ordered_ids uuid[] NOT NULL,
  expires_at timestamptz NOT NULL
);
CREATE INDEX list_snapshots_expiry ON domain.list_snapshots(expires_at);
