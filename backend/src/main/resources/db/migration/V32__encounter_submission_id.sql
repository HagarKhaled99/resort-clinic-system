-- One save per visit form: the form sends a one-time submission id; a second request with the same id (double click,
-- network retry) is refused, so no second visit, prescription or stock deduction. Older clients send none (NULL).
ALTER TABLE encounters ADD COLUMN submission_id VARCHAR(64);
CREATE UNIQUE INDEX uq_encounters_submission_id ON encounters (submission_id);
