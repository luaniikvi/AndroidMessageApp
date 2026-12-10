CREATE TABLE domain.friend_requests (
  id uuid PRIMARY KEY,
  from_user_id uuid NOT NULL REFERENCES domain.users(id),
  to_user_id uuid NOT NULL REFERENCES domain.users(id),
  status text NOT NULL CHECK (status IN ('PENDING','ACCEPTED','REJECTED','CANCELLED')),
  created_at timestamptz NOT NULL DEFAULT now(),
  CHECK (from_user_id <> to_user_id)
);
CREATE UNIQUE INDEX one_pending_request_per_pair ON domain.friend_requests
  (LEAST(from_user_id,to_user_id), GREATEST(from_user_id,to_user_id)) WHERE status='PENDING';
CREATE TABLE domain.friendships (
  user_low uuid NOT NULL REFERENCES domain.users(id),
  user_high uuid NOT NULL REFERENCES domain.users(id),
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_low,user_high), CHECK (user_low < user_high)
);
CREATE TABLE domain.blocks (
  actor_id uuid NOT NULL REFERENCES domain.users(id),
  target_id uuid NOT NULL REFERENCES domain.users(id),
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (actor_id,target_id), CHECK (actor_id <> target_id)
);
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
  UNIQUE (creator_id,client_message_id)
);
CREATE TABLE domain.poll_options (
  id uuid PRIMARY KEY,
  poll_id uuid NOT NULL REFERENCES domain.polls(id),
  text text NOT NULL CHECK (char_length(btrim(text)) BETWEEN 1 AND 100),
  position integer NOT NULL CHECK (position BETWEEN 0 AND 9),
  UNIQUE (poll_id,position), UNIQUE (poll_id,id)
);
CREATE TABLE domain.poll_votes (
  poll_id uuid NOT NULL REFERENCES domain.polls(id),
  user_id uuid NOT NULL REFERENCES domain.users(id),
  option_id uuid NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (poll_id,user_id),
  FOREIGN KEY (poll_id,option_id) REFERENCES domain.poll_options(poll_id,id)
);
