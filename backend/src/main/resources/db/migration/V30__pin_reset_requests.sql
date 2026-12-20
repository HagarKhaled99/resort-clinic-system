-- Personal PIN recovery through the existing "Forgot password" workflow (Dec 2026). Only the hotel reception handles it.
--   request_type   ROOM_PASSWORD_RESET (every request so far; unchanged) or PERSONAL_PIN_RESET (one guest's PIN)
--   guest_stay_id  PERSONAL_PIN_RESET: the guest (in the room of user_id) whose PIN is reset
--   outcome        APPROVED / REJECTED when the reception decided; NULL = closed by check-in / check-out
-- On approval the guest's old PIN is cleared and a single-use activation code is sent by SMS to THEIR phone number
-- (only a hash is stored, guest_stays.pin_setup_code_hash). The room password and the other guests are not touched.
ALTER TABLE password_reset_requests ADD COLUMN request_type VARCHAR(30) DEFAULT 'ROOM_PASSWORD_RESET' NOT NULL;
ALTER TABLE password_reset_requests ADD CONSTRAINT ck_reset_request_type
    CHECK (request_type IN ('ROOM_PASSWORD_RESET', 'PERSONAL_PIN_RESET'));
ALTER TABLE password_reset_requests ADD COLUMN guest_stay_id BIGINT REFERENCES guest_stays (id);
ALTER TABLE password_reset_requests ADD COLUMN outcome VARCHAR(10);
ALTER TABLE password_reset_requests ADD CONSTRAINT ck_reset_outcome CHECK (outcome IS NULL OR outcome IN ('APPROVED', 'REJECTED'));

-- The PIN lock (5 wrong tries -> 15 minutes) is kept in the database, so a server restart does not lift it.
ALTER TABLE guest_stays ADD COLUMN pin_failed_tries INTEGER DEFAULT 0 NOT NULL;
ALTER TABLE guest_stays ADD COLUMN pin_locked_until TIMESTAMP;
