-- G2 hardening (Dec 2026): the first personal PIN can only be set with a ONE-TIME setup code that the reception gives
-- each guest at check-in, after seeing their passport / ID in person. Only a BCrypt hash is kept; it is cleared once
-- used. A lost code / forgotten PIN: the nurse or the doctor checks the ID in person and issues a new code.
-- (Before, the date of birth and passport number – which the whole room could see – were enough.)
ALTER TABLE guest_stays ADD COLUMN pin_setup_code_hash VARCHAR(100);
