-- Version 905.1 (not 23): it must run AFTER the old demo files V900–V905, which still write the old column names,
-- and before V906 (new demo data) – on a new database and on one that already has V900–V905.
-- Clear names (Dec 2026). Since V19 the nurse no longer triages emergency reports: these three columns hold the
-- DOCTOR's answer when a report is "not an emergency" (status DECLINED) – the advice, who gave it and when.
ALTER TABLE emergency_alerts RENAME COLUMN nurse_advice TO doctor_advice;
ALTER TABLE emergency_alerts RENAME COLUMN reviewed_by TO declined_by;
ALTER TABLE emergency_alerts RENAME COLUMN reviewed_at TO declined_at;
