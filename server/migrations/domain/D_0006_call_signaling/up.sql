-- Chỉ lưu metadata/hash dedup tạm; tuyệt đối không lưu SDP/ICE payload hoặc media.
CREATE TABLE domain.call_signaling_state (
  call_id uuid PRIMARY KEY REFERENCES domain.calls(id),
  negotiation_id uuid,
  retired_negotiation_ids uuid[] NOT NULL DEFAULT '{}',
  signal_fingerprints jsonb NOT NULL DEFAULT '{}',
  answered boolean NOT NULL DEFAULT false,
  rate_window_at timestamptz NOT NULL DEFAULT now(),
  rate_count integer NOT NULL DEFAULT 0 CHECK (rate_count >= 0)
);
