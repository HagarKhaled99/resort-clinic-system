-- Cancelled appointments (doctor's feedback, Dec 29, 2026): the patient or the clinic cancels a planned visit.
-- The old CHECK has no fixed name (PostgreSQL and H2 name it differently), so the column is rebuilt as in V16:
-- new column -> copy -> drop the old column (its CHECK goes with it) -> rename -> new CHECK.
ALTER TABLE follow_ups ADD COLUMN new_status VARCHAR(10) DEFAULT 'UPCOMING' NOT NULL;
UPDATE follow_ups SET new_status = status;
ALTER TABLE follow_ups DROP COLUMN status;
ALTER TABLE follow_ups RENAME COLUMN new_status TO status;
ALTER TABLE follow_ups ALTER COLUMN status DROP DEFAULT;
ALTER TABLE follow_ups ADD CONSTRAINT follow_ups_status_check
    CHECK (status IN ('REQUESTED', 'UPCOMING', 'COMPLETED', 'MISSED', 'DECLINED', 'CANCELLED'));
ALTER TABLE follow_ups ADD COLUMN cancelled_by VARCHAR(10);
ALTER TABLE follow_ups ADD CONSTRAINT follow_ups_cancelled_by_check
    CHECK (cancelled_by IS NULL OR (status = 'CANCELLED' AND cancelled_by IN ('PATIENT', 'CLINIC')));
