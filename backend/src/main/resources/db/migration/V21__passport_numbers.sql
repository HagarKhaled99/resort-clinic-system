-- Passport / ID number (user feedback, 12 Dec 2026): required at hotel check-in and in the clinic's patient form.
-- Before, the clinic form had a "Passport / ID" field but the database had no column for it (it was lost on save).
-- Stored in capitals without spaces or dashes. Old rows stay empty (NULL) until somebody edits them.
ALTER TABLE patients ADD COLUMN passport_number VARCHAR(20);
ALTER TABLE guest_stays ADD COLUMN passport_number VARCHAR(20);

-- a returning guest is found by passport first; "is this person already in a room?" checks the open stays
CREATE INDEX idx_patients_passport ON patients (passport_number);
CREATE INDEX idx_stays_passport_open ON guest_stays (passport_number, checked_out_at);
