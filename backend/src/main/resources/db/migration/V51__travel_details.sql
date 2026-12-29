-- Travel company and tour guide telephone of the paper intake form: the guest fills them in when registering for care
ALTER TABLE patients ADD COLUMN travel_company VARCHAR(100);
ALTER TABLE patients ADD COLUMN tour_guide_phone VARCHAR(20);
