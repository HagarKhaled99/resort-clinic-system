-- V46 - warnings of the official U.S. product label for medicines OUTSIDE the clinic's stock.
-- Source: openFDA drug label API (https://open.fda.gov/apis/drug/label/, public domain CC0). Only the name of an active ingredient
-- is sent, never anything about a patient. The sections are stored exactly as returned and used again for 90 days.
-- openFDA says: "Do not rely on openFDA to make decisions regarding medical care" - so a match is only a hint for the doctor, and
-- the medicine stays "check incomplete" even when nothing is found.
CREATE TABLE drug_label_texts (
    label_key          VARCHAR(250)  PRIMARY KEY,   -- active ingredient | route (or ANY)
    status             VARCHAR(10)   NOT NULL CHECK (status IN ('FOUND', 'NOT_FOUND')),
    title              VARCHAR(500),
    setid              VARCHAR(60),
    label_date         VARCHAR(20),
    contraindications  TEXT,
    boxed_warning      TEXT,
    interactions       TEXT,
    retrieved_on       DATE          NOT NULL
);

INSERT INTO dss_rules (code, category, title, evidence_type, severity, population, condition_text, recommendation, parameters,
                       source_title, source_section, source_url, source_version, source_accessed, source_status, approval_status) VALUES
('MED-15', 'MEDICATION', 'Interaction named in the product label (medicine outside the stock)', 'E', 'WARNING', 'Everybody.',
 'The label of a medicine outside the stock names another medicine of this prescription, or of the current medicines, or its group (contraindications, boxed warning, drug interactions).',
 'Read the quoted sentence and the full label, then decide.', NULL,
 'openFDA drug label API (U.S. Food and Drug Administration)', 'Contraindications; Boxed warning; Drug interactions', 'https://open.fda.gov/apis/drug/label/', 'label date per medicine', DATE '2026-12-26', 'RETRIEVED', 'PENDING'),
('MED-16', 'MEDICATION', 'Contraindication named in the product label (medicine outside the stock)', 'E', 'HIGH', 'Everybody.',
 'The contraindications or the boxed warning of a medicine outside the stock name a recorded chronic disease, a documented allergy, or pregnancy when the patient is pregnant.',
 'Read the quoted sentence and the full label, then decide.', NULL,
 'openFDA drug label API (U.S. Food and Drug Administration)', 'Contraindications; Boxed warning', 'https://open.fda.gov/apis/drug/label/', 'label date per medicine', DATE '2026-12-26', 'RETRIEVED', 'PENDING');
INSERT INTO dss_rule_history (rule_id, rule_version, action, comment)
SELECT id, version, 'CREATED', 'Label search for medicines outside the stock. Pending physician approval.' FROM dss_rules WHERE code IN ('MED-15', 'MED-16');
