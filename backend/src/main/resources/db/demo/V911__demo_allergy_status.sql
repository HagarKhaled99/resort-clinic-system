-- Demo only: the demo patients (V906) were inserted after V27 without an allergy status, so a documented allergy such as
-- "Penicillin (rash)" counted as UNKNOWN and the medicine check could not match it. Same rule as V27 / Patient.allergyStatusOf;
-- only rows still UNKNOWN with an allergies text are changed.
UPDATE patients
   SET allergy_status = CASE
         WHEN LOWER(TRIM(allergies)) IN ('none', 'no', 'nil', 'nka', 'nkda', 'no known allergies', 'no known drug allergies',
                                         'no allergies') THEN 'NO_KNOWN_ALLERGIES'
         ELSE 'DOCUMENTED' END
 WHERE allergy_status = 'UNKNOWN' AND allergies IS NOT NULL AND TRIM(allergies) <> '';
