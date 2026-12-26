-- Synthetic demo only (db/demo): every registered demo patient who can use the portal gets the one-time clinic code
-- DEMO2468 (BCrypt hash below), so the demo shows how a PIN is set. A real code comes from the clinic desk and lasts 24 h.
UPDATE patients SET pin_code_hash = '$2a$10$IcMG814r20Zu4R9q6ypMcuXzOs3sEdbGItcmUISSpl7ftF..k/W3i',
                    pin_code_expires_at = CURRENT_TIMESTAMP + INTERVAL '365' DAY
WHERE id IN (SELECT patient_id FROM patient_stays WHERE ended_at IS NULL);
