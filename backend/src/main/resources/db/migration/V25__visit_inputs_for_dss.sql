-- Inputs the DSS needs on a visit (feature/rule-based-dss, Dec 2026). All optional: old visits keep NULL.
--  vital_signs.consciousness  A = alert, C = new confusion, V = voice, P = pain, U = unresponsive (NEWS2 "ACVPU")
--  vital_signs.on_oxygen      supplemental oxygen at the time of the SpO2 reading (NEWS2: oxygen scores 2)
--  vital_signs.spo2_scale     1 (default) or 2 – Scale 2 is ONLY chosen by the doctor (confirmed hypercapnic respiratory
--                             failure with a prescribed target of 88–92%), never from a diagnosis text
--  vital_signs.unobtainable   measures that could not be obtained despite the equipment being used (e.g. 'spo2,sbp');
--                             RCP: this should trigger an immediate response (DSS rule CDS-09)
--  encounters.pregnancy_status / gestation_weeks: pregnancy changes from visit to visit, so it is stored on the visit
ALTER TABLE vital_signs ADD COLUMN consciousness VARCHAR(1) CHECK (consciousness IN ('A', 'C', 'V', 'P', 'U'));
ALTER TABLE vital_signs ADD COLUMN on_oxygen BOOLEAN;
ALTER TABLE vital_signs ADD COLUMN spo2_scale INTEGER CHECK (spo2_scale IN (1, 2));
ALTER TABLE vital_signs ADD COLUMN unobtainable VARCHAR(100);

ALTER TABLE encounters ADD COLUMN pregnancy_status VARCHAR(20)
    CHECK (pregnancy_status IN ('NOT_PREGNANT', 'PREGNANT', 'RECENTLY_PREGNANT', 'UNKNOWN', 'NOT_APPLICABLE'));
ALTER TABLE encounters ADD COLUMN gestation_weeks INTEGER CHECK (gestation_weeks BETWEEN 1 AND 45);
