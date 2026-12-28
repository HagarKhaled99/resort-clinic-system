-- V48 - refined suggestion rules after the manual test of 28 Dec 2026. No patient data is touched and every rule stays PENDING.
-- SUG-42: frequent urination with belly pain was shown as a ketoacidosis emergency. Now it only asks for blood sugar and ketones;
--         an emergency needs stronger signs. Criteria: ADA/EASD consensus report 2024 (read on 28 Dec 2026).
-- SUG-32: the four red flags and the rash of NICE NG240; now for every age, as in the guideline.
-- SUG-28: when to refer, NICE NG111. The emergency rules get a sentence that says what to do now ("action").
-- New in parameters: "levels" = stronger combinations of findings; every one that fits adds its "note". "emergency" = the diagnosis,
-- the tests and the action that apply as soon as one level fits. "@labGlucose" (mg/dL), "@labKetones" (mmol/L), "@labUrineKetones" (+),
-- "@labPh" and "@labBicarbonate" (mmol/L) are read from the text of the visit; a value that is not written is missing, never normal.
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, source_accessed = DATE '2026-12-28',
    severity = 'INFO',
    evidence_type = 'E+X',
    title = 'Signs of high blood sugar: measure sugar and ketones; emergency when ketoacidosis is likely',
    condition_text = 'To check: (strong thirst, frequent urination, deep fast or fruity breath, high sugar, ketones OR an SGLT2 medicine) AND (vomiting, abdominal pain, fast breathing, weight loss, poor vision, confusion, known diabetes OR a laboratory criterion). Emergency only with: diabetes or high sugar AND ketones; OR acid blood; OR deep fast or fruity breath; OR known diabetes with thirst or frequent urination and vomiting, abdominal pain, fast breathing or confusion.',
    recommendation = 'To consider, the doctor decides: high blood sugar, DKA not ruled out - Blood glucose; Ketones. With stronger signs: suspected DKA, urgent transfer; also blood gas, electrolytes, kidney function, CBC, ECG.',
    source_title = 'ADA/EASD: Hyperglycaemic crises in adults with diabetes - a consensus report (PMC11343900); MedlinePlus 000320',
    source_section = 'Section 3: diagnostic criteria, clinical presentation, initial samples',
    source_url = 'https://pmc.ncbi.nlm.nih.gov/articles/PMC11343900/',
    source_version = '2024',
    parameters = '{"kind": "SUGGESTION", "all": [["thirst", "frequent urination", "kussmaul", "fruity breath", "high blood sugar", "@labGlucose>=200", "@labKetones>=3", "@labUrineKetones>=2", "positive ketones", "@medicine:sglt2 inhibitor", "sglt2 inhibitor"], ["vomiting", "abdominal pain", "fast breathing", "kussmaul", "fruity breath", "weight loss", "decreased vision", "confus", "drowsy", "@consciousness!=A", "@condition:diabet", "diabet", "high blood sugar", "@labGlucose>=200", "@labKetones>=3", "@labUrineKetones>=2", "positive ketones", "@labPh<7.3", "@labBicarbonate<18"]], "levels": [{"all": [["@condition:diabet", "diabet", "high blood sugar", "@labGlucose>=200"], ["@labKetones>=3", "@labUrineKetones>=2", "positive ketones"]], "note": "Raised blood sugar or known diabetes together with ketones: two of the three criteria of the 2024 report. The third is acid blood (pH below 7.3 or bicarbonate below 18)."}, {"all": [["@condition:diabet", "diabet", "high blood sugar", "@labGlucose>=200", "thirst", "frequent urination"], ["@labPh<7.3", "@labBicarbonate<18"]], "note": "Acid blood together with diabetes, high blood sugar or its symptoms."}, {"all": [["@condition:diabet", "diabet", "high blood sugar", "@labGlucose>=200", "thirst", "frequent urination"], ["kussmaul", "fruity breath"]], "none": ["@labKetones<3"], "note": "Deep fast breathing or fruity breath is the sign the report describes for ketoacidosis."}, {"all": [["@condition:diabet", "diabet", "high blood sugar", "@labGlucose>=200"], ["thirst", "frequent urination", "weight loss"], ["vomiting", "abdominal pain", "fast breathing", "confus", "drowsy", "@consciousness!=A"]], "none": ["@labKetones<3"], "note": "Known diabetes or high blood sugar with typical symptoms. An infection is the most frequent trigger."}], "emergency": {"diagnoses": ["Diabetic ketoacidosis (DKA)"], "investigations": [["Blood glucose", "LAB_BLOOD"], ["Ketones (urine or blood)", "LAB_OTHER"], ["Venous blood gas (hospital)", "LAB_BLOOD"], ["Electrolytes", "LAB_BLOOD"], ["Kidney function (urea, creatinine)", "LAB_BLOOD"], ["Complete blood count (CBC)", "LAB_BLOOD"], ["ECG", "OTHER"]], "action": "Possible emergency: measure blood sugar and ketones now and arrange urgent transfer to a hospital. Do not wait for laboratory results if the patient looks ill."}, "diagnoses": ["High blood sugar (DKA not ruled out)"], "investigations": [["Blood glucose", "LAB_BLOOD"], ["Ketones (urine or blood)", "LAB_OTHER"]], "ask": ["Known diabetes, insulin missed, or an SGLT2 medicine (name ending in -gliflozin)?", "If blood sugar or ketones are high: is the blood acid (blood gas in hospital)?"], "limitations": "These signs are not specific: a urinary infection, heat or stomach illness can cause them. DKA needs raised blood sugar or known diabetes, ketones and acid blood together; it is not ruled out while these are not measured. With an SGLT2 medicine the blood sugar can be nearly normal. The report is about adults and names no number of signs: which signs together count as an emergency here was chosen by the team and must be reviewed by a physician.", "context": [["@medicine:sglt2 inhibitor", "An SGLT2 medicine is recorded: ketoacidosis is possible with a nearly normal blood sugar."], ["sglt2 inhibitor", "An SGLT2 medicine is recorded: ketoacidosis is possible with a nearly normal blood sugar."], ["@medicine:insulin", "Insulin is among the current medicines."]]}'
WHERE code = 'SUG-42' AND approval_status = 'PENDING';
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, source_accessed = DATE '2026-12-28',
    title = 'Stiff neck, confusion or non-blanching rash with fever or headache: possible meningitis',
    population = 'Everybody.',
    condition_text = '(Stiff neck, non-blanching rash, confusion OR altered level of consciousness) AND (temperature 38 °C or more, fever OR headache). Strongly suspected: all four of fever, headache, stiff neck and altered consciousness, OR a non-blanching rash.',
    recommendation = 'To consider, the doctor decides: suspected Bacterial meningitis; emergency transfer to a hospital; Blood culture; Lumbar puncture (hospital).',
    source_title = 'NICE NG240 Meningitis (bacterial) and meningococcal disease; tests: WHO AWaRe antibiotic book 2022, chapter 26',
    source_section = 'Recommendations 1.1.4 to 1.1.9 and 1.2.1; tables 1 and 2',
    source_url = 'https://www.nice.org.uk/guidance/ng240/chapter/Recommendations',
    source_version = 'NG240, 2024; WHO 2022',
    parameters = '{"kind": "SUGGESTION", "all": [["stiff neck", "non-blanching rash", "confus", "drowsy", "@consciousness!=A"], ["@temperature>=38", "fever", "headache"]], "supports": ["sensitive to light", "convulsion", "vomiting"], "levels": [{"all": [["non-blanching rash"]], "note": "Non-blanching rash with a sign of meningitis: NICE says strongly suspect meningococcal disease (1.1.9)."}, {"all": [["@temperature>=38", "fever"], ["headache"], ["stiff neck"], ["confus", "drowsy", "@consciousness!=A"]], "note": "All four red flags are present (fever, headache, stiff neck, altered consciousness): NICE says strongly suspect bacterial meningitis (1.1.4)."}], "action": "Emergency: transfer to a hospital now. No test may delay it.", "diagnoses": ["Bacterial meningitis"], "investigations": [["Blood culture", "LAB_BLOOD"], ["Lumbar puncture (hospital)", "OTHER"]], "ask": ["Rash that does not fade when pressed? Look at the whole body.", "Started within the last 48 hours?", "Sepsis, heat stroke, low blood sugar or a stroke instead?"], "limitations": "Meningitis can also be strongly suspected without all four red flags (NICE 1.1.5). The signs are harder to see in babies, young children and older adults. The other causes in the list can look the same."}'
WHERE code = 'SUG-32' AND approval_status = 'PENDING';
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, parameters = REPLACE(parameters, '"Pregnancy possible?", "Can the patient keep tablets down? If not: hospital."]',
    '"Signs of a more serious illness, such as sepsis? NICE NG111 (1.1.9): refer to a hospital.", "Dehydrated, unable to drink or keep tablets down, pregnant, or diabetes? NICE NG111 (1.1.10): consider referral."]')
WHERE code = 'SUG-28' AND approval_status = 'PENDING';
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, parameters = REPLACE(parameters, '"diagnoses": ["',
    '"action": "Refer to a hospital for a CT now; the clinic has no CT.", "diagnoses": ["')
WHERE code = 'SUG-05' AND approval_status = 'PENDING';
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, parameters = REPLACE(parameters, '"diagnoses": ["',
    '"action": "Possible heart attack: call the ambulance now. Record an ECG while you wait, if possible.", "diagnoses": ["')
WHERE code = 'SUG-10' AND approval_status = 'PENDING';
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, parameters = REPLACE(parameters, '"diagnoses": ["',
    '"action": "Emergency: call the ambulance and start cooling now.", "diagnoses": ["')
WHERE code = 'SUG-12' AND approval_status = 'PENDING';
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, parameters = REPLACE(parameters, '"diagnoses": ["',
    '"action": "Emergency: treat now and call the ambulance. Do not wait for tests.", "diagnoses": ["')
WHERE code = 'SUG-13' AND approval_status = 'PENDING';
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, parameters = REPLACE(parameters, '"diagnoses": ["',
    '"action": "Refer urgently to an eye specialist.", "diagnoses": ["')
WHERE code = 'SUG-21' AND approval_status = 'PENDING';
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, parameters = REPLACE(parameters, '"diagnoses": ["',
    '"action": "Emergency: call the ambulance now.", "diagnoses": ["')
WHERE code = 'SUG-34' AND approval_status = 'PENDING';
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, parameters = REPLACE(parameters, '"diagnoses": ["',
    '"action": "Emergency: call the ambulance now and write down when the patient was last well.", "diagnoses": ["')
WHERE code = 'SUG-35' AND approval_status = 'PENDING';
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, parameters = REPLACE(parameters, '"diagnoses": ["',
    '"action": "Do a pregnancy test now. Severe pain, fainting, low blood pressure or a fast pulse: call the ambulance.", "diagnoses": ["')
WHERE code = 'SUG-36' AND approval_status = 'PENDING';
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, parameters = REPLACE(parameters, '"diagnoses": ["',
    '"action": "Measure the blood sugar now. Unconscious or having a convulsion: call the ambulance.", "diagnoses": ["')
WHERE code = 'SUG-41' AND approval_status = 'PENDING';
INSERT INTO dss_rule_history (rule_id, rule_version, action, comment)
SELECT id, version, 'CHANGED', 'Refined after the manual test of 28 Dec 2026 (V48). Pending physician approval.' FROM dss_rules
WHERE code IN ('SUG-28', 'SUG-32', 'SUG-42', 'SUG-05', 'SUG-10', 'SUG-12', 'SUG-13', 'SUG-21', 'SUG-34', 'SUG-35', 'SUG-36', 'SUG-41') AND approval_status = 'PENDING';
