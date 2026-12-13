CREATE SCHEMA domain;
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
  UNIQUE (id,user_id)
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
  profile_visibility text NOT NULL DEFAULT 'EVERYONE' CHECK (profile_visibility IN ('EVERYONE','FRIENDS')),
  activity_visible boolean NOT NULL DEFAULT true
);
