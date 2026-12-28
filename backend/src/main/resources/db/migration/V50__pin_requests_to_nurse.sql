-- A patient who forgot the PIN and has no e-mail waits for the nurse, who gives a one-time code after seeing the passport / ID
ALTER TABLE patients ADD COLUMN pin_help_requested_at TIMESTAMP;
