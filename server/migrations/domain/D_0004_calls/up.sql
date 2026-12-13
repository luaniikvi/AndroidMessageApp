CREATE TABLE domain.calls (
  id uuid PRIMARY KEY,
  conversation_id uuid NOT NULL REFERENCES domain.conversations(id),
  caller_id uuid NOT NULL REFERENCES domain.users(id),
  callee_id uuid NOT NULL REFERENCES domain.users(id),
  caller_session_id uuid NOT NULL,
  callee_session_id uuid,
  mode text NOT NULL CHECK (mode IN ('AUDIO','VIDEO')),
  state text NOT NULL CHECK (state IN ('RINGING','CONNECTING','ACTIVE','ENDED')),
  version integer NOT NULL DEFAULT 1 CHECK (version >= 1),
  client_request_id uuid NOT NULL,
  payload_fingerprint text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  answered_at timestamptz,
  connected_at timestamptz,
  ended_at timestamptz,
  expires_at timestamptz,
  end_reason text CHECK (end_reason IN ('DECLINED','MISSED','CANCELLED','HANGUP','CONNECTION_FAILED',
    'DISCONNECTED','SESSION_REVOKED','ACCESS_REVOKED','PERMISSION_DENIED')),
  ended_by uuid REFERENCES domain.users(id),
  caller_media_connected boolean NOT NULL DEFAULT false,
  callee_media_connected boolean NOT NULL DEFAULT false,
  caller_signaling_seen_at timestamptz,
  callee_signaling_seen_at timestamptz,
  FOREIGN KEY (caller_session_id,caller_id) REFERENCES domain.sessions(id,user_id),
  FOREIGN KEY (callee_session_id,callee_id) REFERENCES domain.sessions(id,user_id),
  UNIQUE (caller_id,client_request_id),
  CHECK (caller_id <> callee_id),
  CHECK (ended_by IS NULL OR ended_by IN (caller_id,callee_id)),
  CHECK ((state='ENDED' AND ended_at IS NOT NULL AND end_reason IS NOT NULL AND expires_at IS NULL)
    OR (state<>'ENDED' AND ended_at IS NULL AND end_reason IS NULL AND ended_by IS NULL)),
  CHECK (state NOT IN ('RINGING','CONNECTING') OR expires_at IS NOT NULL),
  CHECK (state <> 'RINGING' OR (callee_session_id IS NULL AND answered_at IS NULL AND connected_at IS NULL)),
  CHECK (state NOT IN ('CONNECTING','ACTIVE') OR (callee_session_id IS NOT NULL AND answered_at IS NOT NULL)),
  CHECK (state <> 'ACTIVE' OR (connected_at IS NOT NULL AND expires_at IS NULL AND caller_media_connected AND callee_media_connected)),
  CHECK (answered_at IS NULL OR answered_at >= created_at),
  CHECK (connected_at IS NULL OR (answered_at IS NOT NULL AND connected_at >= answered_at)),
  CHECK (ended_at IS NULL OR ended_at >= COALESCE(connected_at,answered_at,created_at))
);
CREATE INDEX calls_caller_history ON domain.calls(caller_id,created_at DESC,id);
CREATE INDEX calls_callee_history ON domain.calls(callee_id,created_at DESC,id);
CREATE INDEX calls_deadline ON domain.calls(expires_at) WHERE state IN ('RINGING','CONNECTING');
CREATE TABLE domain.call_user_locks (
  user_id uuid PRIMARY KEY REFERENCES domain.users(id),
  call_id uuid NOT NULL REFERENCES domain.calls(id)
);
CREATE INDEX call_locks_call ON domain.call_user_locks(call_id);
