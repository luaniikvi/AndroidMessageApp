CREATE TABLE messaging.push_outbox(
  id uuid PRIMARY KEY,
  event_id uuid NOT NULL,
  conversation_id uuid NOT NULL REFERENCES domain.conversations(id),
  message_id uuid NOT NULL REFERENCES messaging.messages(id),
  recipient_id uuid NOT NULL REFERENCES domain.users(id),
  payload jsonb NOT NULL,
  status text NOT NULL DEFAULT 'pending' CHECK(status IN ('pending','delivered','dead')),
  attempt integer NOT NULL DEFAULT 0,
  max_attempts integer NOT NULL DEFAULT 5 CHECK(max_attempts >= 1),
  delivered_targets uuid[] NOT NULL DEFAULT '{}',
  next_attempt_at timestamptz NOT NULL DEFAULT now(),
  lease_until timestamptz,
  last_error text,
  expires_at timestamptz NOT NULL DEFAULT now() + interval '1 hour',
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE(message_id,recipient_id)
);
CREATE INDEX push_outbox_due ON messaging.push_outbox(next_attempt_at) WHERE status='pending';