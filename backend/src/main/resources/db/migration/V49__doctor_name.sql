-- The doctor's name (only where it still is the old one; the username stays "doctor")
UPDATE users SET full_name = 'Dr. Mina' WHERE username = 'doctor' AND full_name = 'Dr. Mena';
UPDATE clinic_settings SET doctor_name = 'Dr. Mina' WHERE doctor_name = 'Dr. Mena';
