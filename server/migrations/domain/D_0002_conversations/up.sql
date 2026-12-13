CREATE TABLE domain.conversations (
  id uuid PRIMARY KEY,
  type text NOT NULL CHECK (type IN ('DIRECT','GROUP')),
  direct_pair_key text UNIQUE,
  name text,
  avatar_attachment_id uuid,
  creator_id uuid NOT NULL REFERENCES domain.users(id),
  client_request_id uuid,
  payload_fingerprint text,
  created_at timestamptz NOT NULL DEFAULT now(),
  archived_at timestamptz,
  UNIQUE (creator_id,client_request_id),
  CHECK ((type='DIRECT' AND direct_pair_key IS NOT NULL AND name IS NULL)
    OR (type='GROUP' AND direct_pair_key IS NULL AND name IS NOT NULL AND char_length(btrim(name)) > 0
      AND client_request_id IS NOT NULL AND payload_fingerprint IS NOT NULL))
);
CREATE TABLE domain.memberships (
  conversation_id uuid NOT NULL REFERENCES domain.conversations(id),
  user_id uuid NOT NULL REFERENCES domain.users(id),
  role text CHECK (role IN ('OWNER','ADMIN','MEMBER')),
  joined_at timestamptz NOT NULL DEFAULT now(),
  left_at timestamptz,
  PRIMARY KEY (conversation_id,user_id),
  CHECK (left_at IS NULL OR left_at >= joined_at)
);
CREATE UNIQUE INDEX one_current_owner ON domain.memberships(conversation_id)
  WHERE role='OWNER' AND left_at IS NULL;
CREATE INDEX memberships_current_user ON domain.memberships(user_id,conversation_id) WHERE left_at IS NULL;
CREATE TABLE domain.conversation_preferences (
  conversation_id uuid NOT NULL,
  user_id uuid NOT NULL,
  pinned boolean NOT NULL DEFAULT false,
  hidden boolean NOT NULL DEFAULT false,
  muted boolean NOT NULL DEFAULT false,
  PRIMARY KEY (conversation_id,user_id),
  FOREIGN KEY (conversation_id,user_id) REFERENCES domain.memberships(conversation_id,user_id)
);
-- Chính sách liên bảng (đủ 2 thành viên DIRECT, đúng 1 OWNER, tối đa 100) do service
-- khóa conversation và kiểm tra trong transaction trước commit ở Mốc 1/2.
