-- Refresh-token rotation grace: a client that reloads while a rotation response is in flight (or two tabs refreshing together)
-- presents the previous token once more. Within a short window that is a race, not a replay.
alter table user_session add column rotated_at timestamptz;
