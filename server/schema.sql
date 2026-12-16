CREATE SCHEMA domain;
CREATE SCHEMA messaging;

-- Tài khoản và phiên đăng nhập

CREATE TABLE domain.users (
  id uuid PRIMARY KEY,
  email text NOT NULL UNIQUE CHECK (email = lower(btrim(email))),
  display_name text NOT NULL CHECK (char_length(btrim(display_name)) BETWEEN 1 AND 50),
  avatar_attachment_id uuid,
  bio text CHECK (char_length(bio) <= 200),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE domain.credentials (
  user_id uuid PRIMARY KEY REFERENCES domain.users(id),
  password_hash text NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE domain.sessions (
  id uuid PRIMARY KEY,
  user_id uuid NOT NULL REFERENCES domain.users(id),
  refresh_token_hash text NOT NULL UNIQUE,
  refresh_expires_at timestamptz NOT NULL,
  revoked_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (id, user_id)
);
CREATE INDEX sessions_user_active ON domain.sessions(user_id) WHERE revoked_at IS NULL;

CREATE TABLE domain.password_resets (
  id uuid PRIMARY KEY,
  user_id uuid NOT NULL REFERENCES domain.users(id),
  token_hash text NOT NULL UNIQUE,
  expires_at timestamptz NOT NULL,
  used_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE domain.user_privacy (
  user_id uuid PRIMARY KEY REFERENCES domain.users(id),
  profile_visibility text NOT NULL DEFAULT 'EVERYONE' CHECK (profile_visibility IN ('EVERYONE', 'FRIENDS')),
  activity_visible boolean NOT NULL DEFAULT true
);

-- Quan hệ bạn bè và chặn người dùng

CREATE TABLE domain.friend_requests (
  id uuid PRIMARY KEY,
  from_user_id uuid NOT NULL REFERENCES domain.users(id),
  to_user_id uuid NOT NULL REFERENCES domain.users(id),
  status text NOT NULL CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED')),
  created_at timestamptz NOT NULL DEFAULT now(),
  CHECK (from_user_id <> to_user_id)
);
CREATE UNIQUE INDEX one_pending_request_per_pair ON domain.friend_requests
  (LEAST(from_user_id, to_user_id), GREATEST(from_user_id, to_user_id)) WHERE status = 'PENDING';

CREATE TABLE domain.friendships (
  user_low uuid NOT NULL REFERENCES domain.users(id),
  user_high uuid NOT NULL REFERENCES domain.users(id),
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_low, user_high),
  CHECK (user_low < user_high)
);

CREATE TABLE domain.blocks (
  actor_id uuid NOT NULL REFERENCES domain.users(id),
  target_id uuid NOT NULL REFERENCES domain.users(id),
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (actor_id, target_id),
  CHECK (actor_id <> target_id)
);

-- Cuộc trò chuyện và thành viên

CREATE TABLE domain.conversations (
  id uuid PRIMARY KEY,
  type text NOT NULL CHECK (type IN ('DIRECT', 'GROUP')),
  direct_pair_key text UNIQUE,
  name text,
  avatar_attachment_id uuid,
  creator_id uuid NOT NULL REFERENCES domain.users(id),
  client_request_id uuid,
  payload_fingerprint text,
  created_at timestamptz NOT NULL DEFAULT now(),
  archived_at timestamptz,
  UNIQUE (creator_id, client_request_id),
  CHECK ((type = 'DIRECT' AND direct_pair_key IS NOT NULL AND name IS NULL)
    OR (type = 'GROUP' AND direct_pair_key IS NULL AND name IS NOT NULL AND char_length(btrim(name)) > 0
      AND client_request_id IS NOT NULL AND payload_fingerprint IS NOT NULL))
);

-- Service khóa cuộc trò chuyện để kiểm tra số thành viên và quyền chủ nhóm.
CREATE TABLE domain.memberships (
  conversation_id uuid NOT NULL REFERENCES domain.conversations(id),
  user_id uuid NOT NULL REFERENCES domain.users(id),
  role text CHECK (role IN ('OWNER', 'ADMIN', 'MEMBER')),
  joined_at timestamptz NOT NULL DEFAULT now(),
  left_at timestamptz,
  PRIMARY KEY (conversation_id, user_id),
  CHECK (left_at IS NULL OR left_at >= joined_at)
);
CREATE UNIQUE INDEX one_current_owner ON domain.memberships(conversation_id)
  WHERE role = 'OWNER' AND left_at IS NULL;
CREATE INDEX memberships_current_user ON domain.memberships(user_id, conversation_id) WHERE left_at IS NULL;

CREATE TABLE domain.conversation_preferences (
  conversation_id uuid NOT NULL,
  user_id uuid NOT NULL,
  pinned boolean NOT NULL DEFAULT false,
  hidden boolean NOT NULL DEFAULT false,
  muted boolean NOT NULL DEFAULT false,
  PRIMARY KEY (conversation_id, user_id),
  FOREIGN KEY (conversation_id, user_id) REFERENCES domain.memberships(conversation_id, user_id)
);

-- Bình chọn

CREATE TABLE domain.polls (
  id uuid PRIMARY KEY,
  conversation_id uuid NOT NULL REFERENCES domain.conversations(id),
  creator_id uuid NOT NULL REFERENCES domain.users(id),
  client_message_id uuid NOT NULL,
  payload_fingerprint text NOT NULL,
  question text NOT NULL CHECK (char_length(btrim(question)) BETWEEN 1 AND 200),
  closed boolean NOT NULL DEFAULT false,
  version integer NOT NULL DEFAULT 1 CHECK (version >= 1),
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (creator_id, client_message_id)
);

CREATE TABLE domain.poll_options (
  id uuid PRIMARY KEY,
  poll_id uuid NOT NULL REFERENCES domain.polls(id),
  text text NOT NULL CHECK (char_length(btrim(text)) BETWEEN 1 AND 100),
  position integer NOT NULL CHECK (position BETWEEN 0 AND 9),
  UNIQUE (poll_id, position),
  UNIQUE (poll_id, id)
);

CREATE TABLE domain.poll_votes (
  poll_id uuid NOT NULL REFERENCES domain.polls(id),
  user_id uuid NOT NULL REFERENCES domain.users(id),
  option_id uuid NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (poll_id, user_id),
  FOREIGN KEY (poll_id, option_id) REFERENCES domain.poll_options(poll_id, id)
);

-- Cuộc gọi

CREATE TABLE domain.calls (
  id uuid PRIMARY KEY,
  conversation_id uuid NOT NULL REFERENCES domain.conversations(id),
  caller_id uuid NOT NULL REFERENCES domain.users(id),
  callee_id uuid NOT NULL REFERENCES domain.users(id),
  caller_session_id uuid NOT NULL,
  callee_session_id uuid,
  mode text NOT NULL CHECK (mode IN ('AUDIO', 'VIDEO')),
  state text NOT NULL CHECK (state IN ('RINGING', 'CONNECTING', 'ACTIVE', 'ENDED')),
  version integer NOT NULL DEFAULT 1 CHECK (version >= 1),
  client_request_id uuid NOT NULL,
  payload_fingerprint text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  answered_at timestamptz,
  connected_at timestamptz,
  ended_at timestamptz,
  expires_at timestamptz,
  end_reason text CHECK (end_reason IN ('DECLINED', 'MISSED', 'CANCELLED', 'HANGUP', 'CONNECTION_FAILED',
    'DISCONNECTED', 'SESSION_REVOKED', 'ACCESS_REVOKED', 'PERMISSION_DENIED')),
  ended_by uuid REFERENCES domain.users(id),
  caller_media_connected boolean NOT NULL DEFAULT false,
  callee_media_connected boolean NOT NULL DEFAULT false,
  caller_signaling_seen_at timestamptz,
  callee_signaling_seen_at timestamptz,
  FOREIGN KEY (caller_session_id, caller_id) REFERENCES domain.sessions(id, user_id),
  FOREIGN KEY (callee_session_id, callee_id) REFERENCES domain.sessions(id, user_id),
  UNIQUE (caller_id, client_request_id),
  CHECK (caller_id <> callee_id),
  CHECK (ended_by IS NULL OR ended_by IN (caller_id, callee_id)),
  CHECK ((state = 'ENDED' AND ended_at IS NOT NULL AND end_reason IS NOT NULL AND expires_at IS NULL)
    OR (state <> 'ENDED' AND ended_at IS NULL AND end_reason IS NULL AND ended_by IS NULL)),
  CHECK (state NOT IN ('RINGING', 'CONNECTING') OR expires_at IS NOT NULL),
  CHECK (state <> 'RINGING' OR (callee_session_id IS NULL AND answered_at IS NULL AND connected_at IS NULL)),
  CHECK (state NOT IN ('CONNECTING', 'ACTIVE') OR (callee_session_id IS NOT NULL AND answered_at IS NOT NULL)),
  CHECK (state <> 'ACTIVE' OR (connected_at IS NOT NULL AND expires_at IS NULL AND caller_media_connected AND callee_media_connected)),
  CHECK (answered_at IS NULL OR answered_at >= created_at),
  CHECK (connected_at IS NULL OR (answered_at IS NOT NULL AND connected_at >= answered_at)),
  CHECK (ended_at IS NULL OR ended_at >= COALESCE(connected_at, answered_at, created_at))
);
CREATE INDEX calls_caller_history ON domain.calls(caller_id, created_at DESC, id);
CREATE INDEX calls_callee_history ON domain.calls(callee_id, created_at DESC, id);
CREATE INDEX calls_deadline ON domain.calls(expires_at) WHERE state IN ('RINGING', 'CONNECTING');

CREATE TABLE domain.call_user_locks (
  user_id uuid PRIMARY KEY REFERENCES domain.users(id),
  call_id uuid NOT NULL REFERENCES domain.calls(id)
);
CREATE INDEX call_locks_call ON domain.call_user_locks(call_id);

-- Chỉ lưu metadata và mã băm để loại tín hiệu trùng. Không lưu SDP, ICE hay media.
CREATE TABLE domain.call_signaling_state (
  call_id uuid PRIMARY KEY REFERENCES domain.calls(id),
  negotiation_id uuid,
  retired_negotiation_ids uuid[] NOT NULL DEFAULT '{}',
  signal_fingerprints jsonb NOT NULL DEFAULT '{}',
  answered boolean NOT NULL DEFAULT false,
  rate_window_at timestamptz NOT NULL DEFAULT now(),
  rate_count integer NOT NULL DEFAULT 0 CHECK (rate_count >= 0)
);

-- Phân trang

CREATE TABLE domain.list_snapshots (
  id uuid PRIMARY KEY,
  actor_id uuid NOT NULL REFERENCES domain.users(id),
  scope text NOT NULL,
  ordered_ids uuid[] NOT NULL,
  expires_at timestamptz NOT NULL
);
CREATE INDEX list_snapshots_expiry ON domain.list_snapshots(expires_at);

-- Tin nhắn

CREATE TABLE messaging.conversation_sequences (
  conversation_id uuid PRIMARY KEY REFERENCES domain.conversations(id),
  last_seq bigint NOT NULL CHECK (last_seq BETWEEN 1 AND 9007199254740991)
);

CREATE TABLE messaging.messages (
  id uuid PRIMARY KEY,
  conversation_id uuid NOT NULL REFERENCES domain.conversations(id),
  sender_id uuid NOT NULL REFERENCES domain.users(id),
  client_id uuid NOT NULL,
  fingerprint text NOT NULL,
  seq bigint NOT NULL,
  type text NOT NULL CHECK (type IN ('TEXT', 'FILE', 'POLL')),
  body text,
  poll_id uuid REFERENCES domain.polls(id),
  reply_id uuid REFERENCES messaging.messages(id),
  forwarded boolean NOT NULL,
  recalled boolean NOT NULL DEFAULT false,
  recipients uuid[] NOT NULL,
  revision integer NOT NULL DEFAULT 1,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (sender_id, client_id),
  UNIQUE (conversation_id, seq)
);

CREATE TABLE messaging.conversation_summaries (
  conversation_id uuid PRIMARY KEY REFERENCES domain.conversations(id),
  last_message_id uuid NOT NULL REFERENCES messaging.messages(id)
);

-- Tệp đính kèm, cảm xúc và tin ghim

CREATE TABLE messaging.attachments (
  id uuid PRIMARY KEY,
  owner_id uuid NOT NULL REFERENCES domain.users(id),
  conversation_id uuid REFERENCES domain.conversations(id),
  purpose text NOT NULL CHECK (purpose IN ('CHAT', 'AVATAR', 'GROUP_AVATAR')),
  name text NOT NULL,
  mime text NOT NULL,
  bytes bytea NOT NULL CHECK (octet_length(bytes) <= 10485760),
  used boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE messaging.message_attachments (
  message_id uuid REFERENCES messaging.messages(id),
  attachment_id uuid REFERENCES messaging.attachments(id),
  position integer NOT NULL,
  PRIMARY KEY (message_id, attachment_id)
);

CREATE TABLE messaging.reactions (
  message_id uuid REFERENCES messaging.messages(id),
  user_id uuid REFERENCES domain.users(id),
  emoji text NOT NULL,
  PRIMARY KEY (message_id, user_id)
);

CREATE TABLE messaging.message_pins (
  conversation_id uuid REFERENCES domain.conversations(id),
  message_id uuid REFERENCES messaging.messages(id),
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (conversation_id, message_id)
);

-- Trạng thái nhận và đọc tin

CREATE TABLE messaging.delivery_cursors (
  conversation_id uuid REFERENCES domain.conversations(id),
  user_id uuid REFERENCES domain.users(id),
  seq bigint NOT NULL CHECK (seq >= 0),
  PRIMARY KEY (conversation_id, user_id)
);

CREATE TABLE messaging.read_cursors (
  conversation_id uuid REFERENCES domain.conversations(id),
  user_id uuid REFERENCES domain.users(id),
  seq bigint NOT NULL CONSTRAINT delivery_cursors_seq_check CHECK (seq >= 0),
  PRIMARY KEY (conversation_id, user_id)
);

-- Thông báo đẩy

CREATE TABLE messaging.device_tokens (
  installation_id uuid PRIMARY KEY,
  user_id uuid NOT NULL REFERENCES domain.users(id),
  session_id uuid NOT NULL,
  token text UNIQUE NOT NULL,
  enabled boolean NOT NULL
);

CREATE TABLE messaging.push_outbox (
  id uuid PRIMARY KEY,
  event_id uuid NOT NULL,
  conversation_id uuid NOT NULL REFERENCES domain.conversations(id),
  message_id uuid NOT NULL REFERENCES messaging.messages(id),
  recipient_id uuid NOT NULL REFERENCES domain.users(id),
  payload jsonb NOT NULL,
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'delivered', 'dead')),
  attempt integer NOT NULL DEFAULT 0,
  max_attempts integer NOT NULL DEFAULT 5 CHECK (max_attempts >= 1),
  delivered_targets uuid[] NOT NULL DEFAULT '{}',
  next_attempt_at timestamptz NOT NULL DEFAULT now(),
  lease_until timestamptz,
  last_error text,
  expires_at timestamptz NOT NULL DEFAULT now() + interval '1 hour',
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (message_id, recipient_id)
);
CREATE INDEX push_outbox_due ON messaging.push_outbox(next_attempt_at) WHERE status = 'pending';

-- Public usernames
ALTER TABLE domain.users ADD COLUMN username text NOT NULL UNIQUE
  DEFAULT ('user_' || left(replace(gen_random_uuid()::text, '-', ''), 16))
  CHECK (username ~ '^[a-z0-9_][a-z0-9_.]{2,29}$');

-- Stranger privacy
ALTER TABLE domain.user_privacy
  ADD COLUMN allow_stranger_messages boolean NOT NULL DEFAULT true,
  ADD COLUMN allow_stranger_calls boolean NOT NULL DEFAULT true;
