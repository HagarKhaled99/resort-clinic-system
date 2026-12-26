-- Three rules fire on one sign only. "supports" names more signs of the same problem: they are shown as reasons when the
-- doctor wrote them, and never needed for the suggestion. All of them were already in the rule's own questions ("ask").
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, parameters = REPLACE(parameters, '"diagnoses": ["Acute appendicitis"]',
    '"supports": ["loss of appetite", "vomit", "moved from the navel"], "diagnoses": ["Acute appendicitis"]')
WHERE code = 'SUG-07' AND approval_status = 'PENDING';
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, parameters = REPLACE(parameters, '"diagnoses": ["Acute coronary syndrome"]',
    '"supports": ["sweat", "nausea", "shortness of breath", "spreading to", "radiating to"], "diagnoses": ["Acute coronary syndrome"]')
WHERE code = 'SUG-10' AND approval_status = 'PENDING';
UPDATE dss_rules SET version = version + 1, updated_at = CURRENT_TIMESTAMP, parameters = REPLACE(parameters, '"diagnoses": ["Gallstones / gallbladder inflammation"]',
    '"supports": ["yellow skin", "yellow eyes", "jaundice", "fever", "@temperature>=38", "fatty meal"], "diagnoses": ["Gallstones / gallbladder inflammation"]')
WHERE code = 'SUG-37' AND approval_status = 'PENDING';
INSERT INTO dss_rule_history (rule_id, rule_version, action, comment)
SELECT id, version, 'CHANGED', 'More signs are shown as reasons; when the rule applies has not changed.' FROM dss_rules
WHERE code IN ('SUG-07', 'SUG-10', 'SUG-37') AND approval_status = 'PENDING';
