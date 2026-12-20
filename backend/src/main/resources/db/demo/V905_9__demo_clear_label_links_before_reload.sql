-- Synthetic demo data only. V906 (realistic demo data) deletes every medication and inserts the demo list again.
-- The label data of V24 points at the medication rows, so it is cleared first; V908 adds it again (by name) after V906.
-- A real database never runs db/demo, so its label data is never touched.
DELETE FROM drug_label_facts;
DELETE FROM medication_ingredients;
