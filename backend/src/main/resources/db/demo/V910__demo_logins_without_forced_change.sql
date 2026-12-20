-- Synthetic demo only (db/demo): the demo logins keep their documented demo password (V31 forces a change elsewhere).
UPDATE users SET must_change_password = FALSE
WHERE password_hash = '$2a$10$0smkXhpMtYReG3TrBI/FNe.VDZSQat4B6NEiW5hJiFHxRMNsMtQHu';
