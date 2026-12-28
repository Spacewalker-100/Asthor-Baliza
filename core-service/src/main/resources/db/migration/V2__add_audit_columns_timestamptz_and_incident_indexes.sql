-- Fail fast instead of queueing behind another session that holds these tables.
SET LOCAL lock_timeout = '5s';

-- Existing TIMESTAMP values are UTC: AT TIME ZONE keeps them independent of the session time zone.
ALTER TABLE assets
    ALTER COLUMN created_at TYPE TIMESTAMPTZ(6) USING created_at AT TIME ZONE 'UTC',
    ADD COLUMN updated_at TIMESTAMPTZ(6);

UPDATE assets SET updated_at = created_at;

ALTER TABLE assets
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE incidents
    ALTER COLUMN created_at TYPE TIMESTAMPTZ(6) USING created_at AT TIME ZONE 'UTC',
    ALTER COLUMN sla_due_date TYPE TIMESTAMPTZ(6) USING sla_due_date AT TIME ZONE 'UTC',
    ADD COLUMN updated_at TIMESTAMPTZ(6),
    ADD COLUMN assignee VARCHAR(100),
    ADD COLUMN resolved_at TIMESTAMPTZ(6),
    ADD COLUMN closed_at TIMESTAMPTZ(6),
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

UPDATE incidents SET updated_at = created_at;

ALTER TABLE incidents
    ALTER COLUMN updated_at SET NOT NULL;

CREATE INDEX idx_incidents_created_at_id ON incidents (created_at DESC, id DESC);
CREATE INDEX idx_incidents_status_created_at ON incidents (status, created_at DESC);
CREATE INDEX idx_incidents_asset_id ON incidents (asset_id);
