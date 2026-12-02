-- AI-assisted.
-- Stores valid completed service durations and cumulative per-waitlist statistics.
ALTER TABLE entries
    ADD COLUMN service_duration_millis BIGINT CHECK (service_duration_millis >= 0);

ALTER TABLE waitlists
    ADD COLUMN total_served_duration_millis BIGINT NOT NULL DEFAULT 0
        CHECK (total_served_duration_millis >= 0),
    ADD COLUMN served_sample_count BIGINT NOT NULL DEFAULT 0 CHECK (served_sample_count >= 0);
