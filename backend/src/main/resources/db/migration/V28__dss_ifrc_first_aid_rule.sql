-- CDS-P04 completed from the IFRC International First Aid, Resuscitation and Education Guidelines 2025 (the PDF the
-- health assistant's knowledge base was built from: Hyperthermia p. 446, Allergic reaction and anaphylaxis p. 376).
-- Only what that text says is used: severe hyperthermia includes a body temperature above 40 °C; the first aid steps
-- below are quoted in short. The rule is a CHANGE (version 2) and stays PENDING until the doctor approves it.
-- CDS-P01 … P03 (NICE NG253/254/255) are unchanged: their text could not be retrieved, so they stay disabled (NONE).
UPDATE dss_rules SET
    version         = version + 1,
    evidence_type   = 'E',
    severity        = 'HIGH',
    population      = 'Everybody (first aid; no age limit in the source).',
    condition_text  = 'Temperature above 40 °C recorded (IFRC: a sign of severe hyperthermia; heatstroke = heat stress with altered mental status) – CRITICAL if consciousness is not Alert. Or the complaint names anaphylaxis / a severe allergic reaction (possible match).',
    recommendation  = 'Possible severe hyperthermia: access EMS, rapid cooling (cold-water immersion about 15 min or until below 39 °C). Possible anaphylaxis: access EMS, lie down (sit if breathing is difficult), help use the prescribed epinephrine autoinjector.',
    parameters      = '{"heatTempAboveC":40,"terms":["anaphyla","severe allergic reaction"],"heatAdvice":"Possible severe hyperthermia (IFRC 2025, Hyperthermia: body temperature above 40 °C). Heatstroke is life-threatening: access EMS immediately; stop activity, lie down in a cool place, remove excess clothing; start cooling immediately – immerse in cold water for about 15 minutes or until the temperature is below 39 °C, otherwise cool wet sheets or towels, ice packs on neck and groin, fanning. Rapid, effective cooling before transfer to a hospital.","anaphylaxisAdvice":"Possible anaphylaxis named in the complaint (IFRC 2025, Allergic reaction and anaphylaxis): access EMS; help the person lie down, or sit if breathing is difficult; help them use their epinephrine autoinjector (middle of the outer thigh, through thin clothing); if no response within five to ten minutes a second dose may be considered; keep monitoring responsiveness and breathing."}',
    source_title    = 'IFRC International First Aid, Resuscitation and Education Guidelines 2025',
    source_section  = 'Hyperthermia (p. 446); Allergic reaction and anaphylaxis (p. 376)',
    source_url      = 'https://www.ifrc.org/sites/default/files/2026-03/IFRC%20International%20First%20Aid,%20Resuscitation%20and%20Education%20Guidelines%202025.pdf',
    source_version  = '2025',
    source_accessed = DATE '2026-12-16',
    source_status   = 'RETRIEVED',
    approval_status = 'PENDING',
    updated_at      = CURRENT_TIMESTAMP
WHERE code = 'CDS-P04';

INSERT INTO dss_rule_history (rule_id, rule_version, action, comment)
SELECT id, version, 'CHANGED', 'Completed from the IFRC Guidelines 2025 PDF (pp. 376, 446). Pending physician approval.'
FROM dss_rules WHERE code = 'CDS-P04';
