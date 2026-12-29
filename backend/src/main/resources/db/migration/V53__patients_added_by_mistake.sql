-- A record added by mistake (doctor's feedback, Dec 29, 2026) leaves the lists. Nothing is deleted: who hid it, when and
-- why is kept, and staff can bring it back. The application refuses it for a record that is in use (e.g. with a visit).
ALTER TABLE patients ADD COLUMN hidden_at TIMESTAMP;
ALTER TABLE patients ADD COLUMN hidden_by BIGINT REFERENCES users (id);
ALTER TABLE patients ADD COLUMN hidden_reason VARCHAR(200);
ALTER TABLE patients ADD CONSTRAINT patients_hidden_check CHECK (hidden_at IS NULL OR hidden_reason IS NOT NULL);
