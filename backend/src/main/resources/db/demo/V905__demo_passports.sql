-- Demo only: made-up passport numbers (two letters of the nationality + 7 digits) for the demo people (V21).
UPDATE patients
SET passport_number = UPPER(SUBSTRING(nationality, 1, 2)) || LPAD(CAST(MOD(id * 7919 + 1234567, 10000000) AS VARCHAR(10)), 7, '0')
WHERE passport_number IS NULL;

-- a stay of a clinic patient has the patient's passport; the others get their own
UPDATE guest_stays
SET passport_number = (SELECT p.passport_number FROM patients p WHERE p.id = guest_stays.patient_id)
WHERE passport_number IS NULL AND patient_id IS NOT NULL;

UPDATE guest_stays
SET passport_number = UPPER(SUBSTRING(nationality, 1, 2)) || LPAD(CAST(MOD(id * 104729 + 7654321, 10000000) AS VARCHAR(10)), 7, '0')
WHERE passport_number IS NULL;
