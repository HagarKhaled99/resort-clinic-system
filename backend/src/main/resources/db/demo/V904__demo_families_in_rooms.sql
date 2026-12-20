-- Demo: several guests per room (V20). Owner: Hagar. SYNTHETIC people only.
-- Runs after V900/V901, which still link each demo room to one patient: move to the V20 model.

-- 1) The demo stays get the person's details from the patient record (as V20 does for older stays)
UPDATE guest_stays SET
    full_name     = (SELECT p.full_name     FROM patients p WHERE p.id = guest_stays.patient_id),
    date_of_birth = (SELECT p.date_of_birth FROM patients p WHERE p.id = guest_stays.patient_id),
    sex           = (SELECT p.sex           FROM patients p WHERE p.id = guest_stays.patient_id),
    nationality   = (SELECT p.nationality   FROM patients p WHERE p.id = guest_stays.patient_id),
    phone         = (SELECT p.phone         FROM patients p WHERE p.id = guest_stays.patient_id),
    address       = (SELECT p.address       FROM patients p WHERE p.id = guest_stays.patient_id),
    language      = (SELECT p.language      FROM patients p WHERE p.id = guest_stays.patient_id)
WHERE full_name IS NULL AND patient_id IS NOT NULL;

-- 2) Room logins no longer point to one patient
UPDATE users SET patient_id = NULL WHERE role = 'PATIENT' AND phone_number IS NULL;

-- 3) Families. The companions have NOT been to the clinic (patient_id NULL): the clinic does not see them until
--    they book, send the intake form, report an emergency or come in as a walk-in.
-- SR-214: Anna Müller with her husband and their daughter (6) – sign in as SR-214 / 1234
INSERT INTO guest_stays (patient_id, room_account_id, room, hotel, arrival_date, planned_departure, checked_in_at,
                         full_name, date_of_birth, sex, nationality, phone, address, language, main_guest, guardian_stay_id)
SELECT NULL, s.room_account_id, s.room, s.hotel, s.arrival_date, s.planned_departure, s.checked_in_at,
       'Markus Müller', DATE '1989-06-02', 'MALE', 'German', '+49 15198765432', s.address, 'de', FALSE, NULL
FROM guest_stays s WHERE s.room = 'SR-214' AND s.checked_out_at IS NULL AND s.main_guest = TRUE;

INSERT INTO guest_stays (patient_id, room_account_id, room, hotel, arrival_date, planned_departure, checked_in_at,
                         full_name, date_of_birth, sex, nationality, phone, address, language, main_guest, guardian_stay_id)
SELECT NULL, s.room_account_id, s.room, s.hotel, s.arrival_date, s.planned_departure, s.checked_in_at,
       'Lena Müller', DATE '2020-04-18', 'FEMALE', 'German', NULL, s.address, 'de', FALSE, s.id
FROM guest_stays s WHERE s.room = 'SR-214' AND s.checked_out_at IS NULL AND s.main_guest = TRUE
  AND s.full_name = 'Anna Müller';

-- CB-108: Ivan Petrov with his wife and their son (11)
INSERT INTO guest_stays (patient_id, room_account_id, room, hotel, arrival_date, planned_departure, checked_in_at,
                         full_name, date_of_birth, sex, nationality, phone, address, language, main_guest, guardian_stay_id)
SELECT NULL, s.room_account_id, s.room, s.hotel, s.arrival_date, s.planned_departure, s.checked_in_at,
       'Elena Petrova', DATE '1978-02-11', 'FEMALE', 'Russian', NULL, s.address, 'ru', FALSE, NULL
FROM guest_stays s WHERE s.room = 'CB-108' AND s.checked_out_at IS NULL AND s.main_guest = TRUE;

INSERT INTO guest_stays (patient_id, room_account_id, room, hotel, arrival_date, planned_departure, checked_in_at,
                         full_name, date_of_birth, sex, nationality, phone, address, language, main_guest, guardian_stay_id)
SELECT NULL, s.room_account_id, s.room, s.hotel, s.arrival_date, s.planned_departure, s.checked_in_at,
       'Mikhail Petrov', DATE '2015-09-10', 'MALE', 'Russian', NULL, s.address, 'ru', FALSE, s.id
FROM guest_stays s WHERE s.room = 'CB-108' AND s.checked_out_at IS NULL AND s.main_guest = TRUE
  AND s.full_name = 'Ivan Petrov';
