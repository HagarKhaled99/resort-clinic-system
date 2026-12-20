# 3.3 Medication Inventory and Emergency Alerts

Owner: Salma

## Functional requirements

| ID | Requirement | Priority |
|---|---|---|
| FR-MED-1 | The nurse shall add stock: medicine name (with RxNav suggestions), quantity, expiry month, minimum stock. The doctor can view the inventory. | High |
| FR-MED-2 | The type shall be chosen with check boxes (Tablet, Capsule, Syrup, Injection, Cream/Ointment, Inhaler, Drops – exactly one); the batch with check boxes of the existing batches of that medicine plus "New batch" (shows the batch-number field). | High |
| FR-MED-3 | Each batch shall have a status: Valid, Expiring Soon (within 6 months), Expired, Low Stock (total below the minimum). | High |
| FR-MED-4 | Dispensing (from prescriptions) shall take the earliest-expiring, non-expired batch first; stock never goes below zero. | High |
| FR-MED-5 | Every stock change shall be recorded as a stock movement (received / dispensed / adjusted) with date and user. | High |
| FR-MED-6 | Medicines can be filtered by status and searched by name, type or batch. | Medium |
| FR-MED-7 | The Medications page, the Dashboard and the Encounter page shall use the same inventory. | High |
| FR-EM-1 | Nurse and patient shall report an emergency (the doctor only receives them): type and location mandatory, description and phone optional. | High |
| FR-EM-2 | A guest without account shall report from the login page; patient/guest reports are marked "reported by patient". | High |
| FR-EM-6 | **Nurse review:** a patient's or guest's report first goes to the nurse on duty ("Waiting for nurse"). The nurse approves it – then it is sent to the doctor – or declines it with **mandatory advice** for the patient (what to do). A nurse's own report goes straight to the doctor. | High |
| FR-EM-8 | **Photo of the incident:** a patient's or guest's report must include a photo (taken with the phone camera or uploaded; JPEG/PNG/WebP/GIF, made smaller to at most 1024 px). The report cannot be sent without it. The nurse and the doctor see the photo with the report (click to enlarge). Staff reports need no photo. | High |
| FR-EM-7 | The patient sees each of her/his reports with its status; for a declined report the nurse's advice is shown ("What to do – from Nurse …"). The nurse sees a banner on every page while reports wait for review. | High |
| FR-EM-3 | Status flow for the doctor: Sent → Acknowledged → On the way → Completed; only the doctor moves it forward; each change stores time and user. The doctor never sees reports that wait for the nurse or were declined. | High |
| FR-EM-4 | Active emergencies appear on the doctor's dashboard and as a banner on every page. | High |
| FR-EM-5 | Reports cannot be deleted, only completed. A patient sees only her/his own reports. | High |

## Main scenario – emergency (see `docs/diagrams/sequence-emergency-alert.md`)

Nurse at the pool reports "Near drowning – Main pool" → the doctor's banner appears within 5 seconds on any page →
doctor clicks Acknowledged → On the way → Completed; the times of every step are shown under the report.

**Patient report (nurse review):** a guest in room SR-214 reports "Breathing difficulty" → status *Waiting for nurse*, the
nurse's yellow banner appears → the nurse calls the room and either
- **approves** → status *Sent*, the doctor's red banner appears (continue as above), or
- **declines** with advice, e.g. "Cool shower, after-sun cream, come to the clinic at 11:00" → status *Declined*;
  the patient's portal shows the advice under the report. The doctor is not disturbed.
