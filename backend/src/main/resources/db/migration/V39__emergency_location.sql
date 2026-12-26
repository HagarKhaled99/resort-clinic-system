-- V39 – where the emergency is (doctor's feedback Dec 2026): the map position the reporter confirmed, in addition to the
-- written place (still mandatory – it works without GPS, map or internet tiles). Every column is optional: a report is
-- never held up because the position is unknown.
ALTER TABLE emergency_alerts ADD COLUMN latitude DOUBLE PRECISION;
ALTER TABLE emergency_alerts ADD COLUMN longitude DOUBLE PRECISION;
ALTER TABLE emergency_alerts ADD COLUMN location_accuracy DOUBLE PRECISION;
ALTER TABLE emergency_alerts ADD COLUMN location_address VARCHAR(300);
ALTER TABLE emergency_alerts ADD COLUMN location_source VARCHAR(10);
ALTER TABLE emergency_alerts ADD CONSTRAINT ck_emergency_position CHECK (
    (latitude IS NULL AND longitude IS NULL)
    OR (latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180));
ALTER TABLE emergency_alerts ADD CONSTRAINT ck_emergency_location_source CHECK (location_source IN ('DEVICE', 'MAP', 'MANUAL'));
-- A person without a clinic record (or without a login) can follow their own report with this random key.
ALTER TABLE emergency_alerts ADD COLUMN tracking_key VARCHAR(40) UNIQUE;
