-- TC-15 staff login protection: 5 wrong passwords in a row lock the account for 15 minutes (kept across restarts).
ALTER TABLE users ADD COLUMN failed_logins INTEGER DEFAULT 0 NOT NULL;
ALTER TABLE users ADD COLUMN login_locked_until TIMESTAMP;
