-- Security (Dec 2026): the accounts seeded by V2 / V10 / V12 / V14 share a well-known starting password. Outside the
-- synthetic demo they must choose their own password at the first sign-in. The demo data (db/demo V910) lifts this
-- again for its own demo logins. Only accounts that still have the seeded password hash are affected.
UPDATE users SET must_change_password = TRUE
WHERE password_hash = '$2a$10$0smkXhpMtYReG3TrBI/FNe.VDZSQat4B6NEiW5hJiFHxRMNsMtQHu';
