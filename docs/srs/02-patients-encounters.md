# 3.2 Patient Records, Clinical Encounter and Prescriptions

Owner: Menna

## Functional requirements

| ID | Requirement | Priority |
|---|---|---|
| FR-PAT-1 | Doctor and nurse shall register and edit patients: name, date of birth, sex, nationality (dropdown), phone with country code, address, guest/staff, place of stay and room, allergies, chronic diseases. | High |
| FR-PAT-2 | The age shall never be typed or stored; it is calculated from the date of birth everywhere (one helper `ageFromDob`). | High |
| FR-PAT-3 | Impossible values are refused with a message that says what to correct: a date of birth in the future or more than 120 years ago, a name without letters, a phone number without country code, a departure before the arrival. All limits: [INPUT-CHECKS.md](../INPUT-CHECKS.md). | High |
| FR-PAT-4 | Patients shall be searchable by name, room or nationality. | High |
| FR-PAT-5 | The patient profile shall show details, an allergy banner, the visit history (all encounters with diagnosis and prescriptions) and the follow-ups. | High |
| FR-PAT-6 | After a new patient is saved, the page offers the next step: **Print intake form** (filled in with the new patient's details) or **Fill in intake form** on screen. Every patient record has an "Intake form" button. | High |
| FR-PAT-7 | The doctor or nurse can hide a patient who was added by mistake (with a reason) and restore them. Nothing is deleted. It is refused when the record is in use, for example with a visit. | High |
| FR-ENC-1 | The doctor shall record a visit: vital signs (optional, with warnings), one or more **main complaints**, history, examination, classification, one or more **diagnoses** and **treatments**, and "Further Treatment and Instructions". There is no "Diagnosis Status" field: confirmed and suspected diagnoses have separate sections. | High |
| FR-ENC-2 | A visit cannot be saved without the patient, a main complaint and the management. Everything else is optional; without a classification it is saved as "Other". Only the doctor can save. | High |
| FR-ENC-3 | When a clinic medicine is chosen, the box lists only medicines in stock and not expired, with the quantity left. Other medicines: FR-RX-1. | High |
| FR-ENC-4 | Saving takes each quantity **dispensed by the clinic** out of stock (earliest-expiring batch first) and records a stock movement. | High |
| FR-ENC-5 | A prescription larger than the stock shall be blocked. | High |
| FR-ENC-6 | The doctor shall be warned about a medicine the patient is allergic to, by ingredient and medicine group, for every way of entering it (FR-DSS-1). | High |
| FR-ENC-7 | "Follow-up: Yes" shall create one entry in the shared follow-up list, linked to the encounter. An encounter opened with "Start visit" completes its follow-up. | High |
| FR-ENC-8 | The encounter, its prescriptions, stock changes and follow-up are saved in one transaction (all or nothing). | High |
| FR-ENC-9 | Each encounter section can be closed and opened with an arrow next to its title ("Open all" / "Close all"); a section with an error opens again when saving fails. The prescription row never overflows (medicine and quantity on one line, dose, frequency and days on the next, the Add button below). | Medium |
| FR-ENC-10 | A value typed under "Other" is saved for its field and offered in later visits. Capital letters and extra spaces make no duplicate; text that looks like personal data is refused. It never becomes a decision-support rule. | High |
| FR-ENC-11 | The abdomen examination has the option "Lax abdomen with exaggerated intestinal sounds". | High |
| FR-ENC-12 | "Suspected Diagnosis & Further Investigations": several suspected diagnoses, and requests for blood, urine and other laboratory tests, X-ray, ultrasound, CT, MRI and other imaging, with search and own entries. | High |
| FR-ENC-13 | The doctor can correct a saved visit. The earlier version is kept; two people cannot overwrite each other. | High |
| FR-ENC-14 | All values of a visit are shown again in the history, when correcting and in the reports. | High |
| FR-RX-1 | A prescription line is a clinic medicine, a medicine from the external catalogue, or a typed name. | High |
| FR-RX-2 | Fields: name, active ingredient (when known), strength, dosage, frequency, duration, route, quantity, instructions. | High |
| FR-RX-3 | Each line is "given by the clinic" or "to be bought in a pharmacy". Only the first kind changes the stock. | High |
| FR-RX-4 | Correcting, printing, issuing or sending never takes stock twice. | High |
| FR-RX-5 | Before issuing, the doctor sees a preview and a fresh safety check. Open warnings and incomplete checks must be confirmed. | High |
| FR-RX-6 | The document is an A4 page (more pages when needed) with logo, clinic, doctor, patient, date, confirmed diagnoses, medicines and an empty signature line. It ends with the medicines: tests and general instructions are only in the medical report. It can be printed and downloaded as PDF. | High |
| FR-RX-7 | "Send to Patient" is a separate action of the doctor. It publishes only to this patient's portal, never by e-mail, and never twice. | High |
| FR-RX-8 | A correction makes a new revision with a reason; older revisions stay readable for the doctor. | High |
| FR-REP-1 | **Medical report:** the doctor opens, prints or downloads one report with every visit from the day of arrival to the day of departure. Only the doctor can see it; nurse, patient and hotel get 403. | High |
| FR-REP-2 | **Refusal form:** the doctor prints a form with the patient's name for a patient who refuses treatment; the patient signs on paper. | High |
| FR-DSS-1 | The medication check runs for stock, catalogue and typed medicines when one is chosen, added, changed or removed. It covers every ingredient of a combination. | High |
| FR-DSS-2 | Warnings appear beside the medicine and in the decision-support panel; critical ones are always open. | High |
| FR-DSS-3 | If something could not be checked: "Medication safety check incomplete – doctor review required." "No clinical warnings" never appears then. | High |
| FR-DSS-4 | An override needs the doctor's confirmation, for critical warnings also a written reason. It is recorded. | High |
| FR-DSS-5 | The system suggests suspected diagnoses and investigations, each with the findings behind it, what is missing, its limits, the source and the approval status. | High |
| FR-DSS-6 | The doctor accepts, edits or rejects a suggestion. Nothing is confirmed or ordered automatically. | High |
| FR-DSS-7 | Rules without physician approval run only in the demo with synthetic data. | High |
| FR-DSS-8 | Each rule shows its source and which findings support it. Emergencies are listed first. | High |
| FR-UPD-1 | "Medical Updates" (doctor only) shows news, research and conferences (no industry meetings or workshops); outbreaks and medicine safety of the last 60 days come first. Each has a title, date, source and link to the original. | Medium |
| FR-UPD-2 | Search by word and filters by specialty, type and date. | Medium |
| FR-UPD-3 | When a source does not answer, the stored items stay with the time of the last update. The page never changes a rule. | Medium |

## Main scenario – encounter with prescription

1. Doctor selects the patient → allergy banner is shown.
2. Doctor enters vital signs, complaint, examination, classification and diagnosis.
3. Doctor adds Paracetamol × 10 → the list shows "200 left"; no allergy warning.
4. Doctor ticks Follow-up: Yes, 3 Dec 10:30.
5. Doctor types a medicine the clinic does not have → the check runs; if it cannot be completed, the line says so.
6. Save → stock 200 → 190 (batch PAR-001 first), movement DISPENSED −10, follow-up "Upcoming" in the shared list.
7. Doctor opens "Prescription" → preview and last check → Issue → Send to Patient → it appears in the patient's portal.
