-- V952 – visits saved before V40 (and the demo visits, which still write the old columns) get their list entries.
-- The text is taken over as it is: one entry per old field, nothing is split or guessed.
INSERT INTO encounter_items (encounter_id, kind, label, position)
SELECT e.id, 'MAIN_COMPLAINT', SUBSTRING(e.complaint FROM 1 FOR 300), 0 FROM encounters e
WHERE NOT EXISTS (SELECT 1 FROM encounter_items i WHERE i.encounter_id = e.id AND i.kind = 'MAIN_COMPLAINT');
INSERT INTO encounter_items (encounter_id, kind, label, position)
SELECT e.id, CASE WHEN e.diagnosis_status = 'CONFIRMED' THEN 'DIAGNOSIS' ELSE 'SUSPECTED_DIAGNOSIS' END,
       SUBSTRING(e.diagnosis FROM 1 FOR 300), 100 FROM encounters e
WHERE NOT EXISTS (SELECT 1 FROM encounter_items i WHERE i.encounter_id = e.id AND i.kind IN ('DIAGNOSIS', 'SUSPECTED_DIAGNOSIS'));
INSERT INTO encounter_items (encounter_id, kind, label, position)
SELECT e.id, 'TREATMENT', SUBSTRING(e.treatment FROM 1 FOR 300), 200 FROM encounters e
WHERE TRIM(COALESCE(e.treatment, '')) <> ''
  AND NOT EXISTS (SELECT 1 FROM encounter_items i WHERE i.encounter_id = e.id AND i.kind = 'TREATMENT');
