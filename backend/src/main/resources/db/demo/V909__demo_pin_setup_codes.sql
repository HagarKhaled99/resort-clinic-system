-- Synthetic demo only (db/demo): every guest now checked in gets the setup code DEMO2468 (BCrypt hash below).
UPDATE guest_stays SET pin_setup_code_hash = '$2a$10$IcMG814r20Zu4R9q6ypMcuXzOs3sEdbGItcmUISSpl7ftF..k/W3i'
WHERE checked_out_at IS NULL;
