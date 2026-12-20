-- Several guests per room (user feedback, Dec 2026). Owner: Hagar.
-- A room is often shared: a mother with her children, or two parents with a child. The hotel registers EVERY person
-- in the room at check-in, and each person gets their own row in guest_stays (same room login, same dates).
--
-- The clinic does not see hotel guests until they use the clinic: a guest_stays row starts WITHOUT a patient record
-- (patient_id NULL). The patient record is made (or an existing one is linked: same name and date of birth) only when
-- the guest books an appointment, sends the intake form or reports an emergency in the room portal, or when the
-- nurse registers the guest as a walk-in. So Patient Records lists only people who really came to the clinic.
--
-- Children (under 18 on the arrival day) have a guardian: the adult who checked in with them (guardian_stay_id).
-- The parent uses the room login for the child: books, fills in the intake form, reports an emergency.

ALTER TABLE guest_stays ADD COLUMN full_name VARCHAR(100);
ALTER TABLE guest_stays ADD COLUMN date_of_birth DATE;
ALTER TABLE guest_stays ADD COLUMN sex VARCHAR(10);
ALTER TABLE guest_stays ADD COLUMN nationality VARCHAR(60);
ALTER TABLE guest_stays ADD COLUMN phone VARCHAR(30);
ALTER TABLE guest_stays ADD COLUMN address VARCHAR(200);
ALTER TABLE guest_stays ADD COLUMN language VARCHAR(2);
-- the guest the room is booked for (phone needed, signs for the room); the others are companions
ALTER TABLE guest_stays ADD COLUMN main_guest BOOLEAN DEFAULT TRUE NOT NULL;
ALTER TABLE guest_stays ADD COLUMN guardian_stay_id BIGINT REFERENCES guest_stays (id);

-- Stays made before this version belong to a patient record: copy the person's details from it
UPDATE guest_stays SET
    full_name     = (SELECT p.full_name     FROM patients p WHERE p.id = guest_stays.patient_id),
    date_of_birth = (SELECT p.date_of_birth FROM patients p WHERE p.id = guest_stays.patient_id),
    sex           = (SELECT p.sex           FROM patients p WHERE p.id = guest_stays.patient_id),
    nationality   = (SELECT p.nationality   FROM patients p WHERE p.id = guest_stays.patient_id),
    phone         = (SELECT p.phone         FROM patients p WHERE p.id = guest_stays.patient_id),
    address       = (SELECT p.address       FROM patients p WHERE p.id = guest_stays.patient_id),
    language      = (SELECT p.language      FROM patients p WHERE p.id = guest_stays.patient_id)
WHERE full_name IS NULL;

-- A guest may be in a room without being a clinic patient
ALTER TABLE guest_stays ALTER COLUMN patient_id DROP NOT NULL;

-- The room login no longer points to one patient: the people in the room are the open guest_stays rows
UPDATE users SET patient_id = NULL WHERE role = 'PATIENT' AND phone_number IS NULL;

CREATE INDEX idx_stays_room_open ON guest_stays (room_account_id, checked_out_at);
