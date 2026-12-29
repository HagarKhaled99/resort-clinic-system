# REST API – Resort Clinic System

Base URL: `http://localhost:8080` (local) or the Render address (deployed).
Every endpoint except the **public** ones needs the header `Authorization: Bearer <token>` from `POST /api/auth/login`.
Errors come back as JSON with a readable `message`, e.g. `{"status":409,"message":"The time 2026-12-01 10:00 is already booked. …"}`.

**Hotel and clinic are separate (26 Dec 2026).** `/api/hotel/**` and `/api/stays` belong to the hotel, everything else to the clinic. A hotel login gets 403 on every clinic address and a clinic login gets 403 on every hotel address. The clinic receives only the **name** and the **room number** of a guest, plus `ref`, a random reference that contains nothing personal. See [CLINICAL-FEEDBACK-2026-12-26.md](CLINICAL-FEEDBACK-2026-12-26.md).

**Shared room logins.** Everybody in a room uses one login. A person becomes a clinic patient only when they register for care themselves (portal) or at the clinic desk. To act for one person the portal sends `X-Patient-Id`; to read or change an adult's data it also sends `X-Identity-Token`, which the server gives for that person's own PIN and which lasts 30 minutes. An emergency report needs neither.

**Passport / ID number.** `/api/hotel/check-in` and `/api/hotel/employees` need it for the hotel's own file. The clinic asks the patient again; the two numbers are never exchanged. The exception (no document) needs a reason and a phone number.

| Method | Path | Who | What | Owner |
|---|---|---|---|---|
| GET | `/api/health` | public | server + database up? | Hagar |
| POST | `/api/auth/login` | public | `{username, password, role}` → `{token, user}` | Hagar |
| GET | `/api/auth/me` | any | the logged-in user | Hagar |
| POST | `/api/auth/forgot-password` | **public** | `{roomId, dateOfBirth, document}` → 202, always the same message. When the details match a guest with an e-mail address in the hotel's file, a 6-digit code goes to that address (10 minutes, single use). **503** when the mail service refuses the e-mail; the refused try does not count | Hagar |
| POST | `/api/auth/forgot-password/confirm` | **public** | `{roomId, code, newPassword}` → new room password | Hagar |
| GET | `/api/rooms/{roomId}/guests` | doctor, nurse | walk-in: who is in this room → `[{ref, name, room, patientId}]`. Name and room only; `patientId` is the clinic's own link (null = not registered) | Hagar |
| POST | `/api/patients/{id}/room-link` | doctor, nurse | `{ref}` – this patient is that guest, so their portal opens this record. Done by staff after checking the document, never by name and room | Hagar |
| GET | `/api/patients/{id}/portal-access` | doctor, nurse | can the patient open the portal now? | Hagar |
| POST | `/api/patients/{id}/pin-code` | nurse | one-time code for a new PIN, shown once. Only for a patient without e-mail, after checking the document | Hagar |
| GET | `/api/pin-requests` | nurse | who forgot the PIN and has no e-mail: `[{patientId, name, room, requestedAt}]`; answered by `pin-code` | Hagar |
| GET | `/api/room/guests` | patient | the people behind this login: reference, name, room, and whether they are registered and have a PIN. No date of birth, no passport | Hagar |
| POST | `/api/room/guests/{ref}/register` | patient | the person registers for care with their own details → `{patientId, identity, codeSent}`. With an e-mail address a verification code is sent there (`codeSent: true`); without one, `pin` is chosen at once. 503 when the e-mail cannot be sent: nothing is saved. A child is registered by a parent who has entered their PIN | Hagar |
| POST | `/api/room/guests/{ref}/identity` | patient | `{pin}` → identity token: 30 minutes in a shared room; for somebody alone behind the login (`alone: true`) as long as the login, until a second person checks in. 5 wrong PINs lock the person for 15 minutes | Hagar |
| POST | `/api/room/guests/{ref}/identity/setup` | patient | `{code, dateOfBirth, pin}` – first or new PIN with the verification code (single use, 24 hours) | Hagar |
| POST | `/api/room/guests/{ref}/identity/forgot` | patient | `{dateOfBirth}` → 202; sends a new code to the e-mail address **the clinic** has. Nobody has to approve it. 503 when the e-mail cannot be sent | Hagar |
| GET | `/api/hotel/rooms` | hotel | the same list for the hotel's system (+ `checkInDate`). Nothing in the answer says whether a guest uses the clinic. A hotel reception (`sunrise`, `coralbay`, `desertrose`) only gets its own hotel's rooms; every `/api/hotel/rooms/…` call on another hotel's room → 403 (V14) | Hagar |
| POST | `/api/hotel/check-in` | hotel | `{roomId, guest:{fullName, dateOfBirth, sex, nationality, phone, email?, passportNumber or noPassportReason, address?, language?}, companions:[…], arrivalDate, departureDate, password?}` → one stay per person and one shared room login. **The clinic is not involved and learns nothing.** Result: room, hotel, names, departure and the temporary room password. 409 if the room or a person is already checked in | Hagar |
| POST | `/api/hotel/rooms/{roomId}/check-out` | hotel | room login off at once, every stay in the room closed, password cleared (also automatic the night after the departure day) | Hagar |
| POST | `/api/hotel/rooms/{roomId}/departure` | hotel | `{departureDate}` – stay extended or shortened | Hagar |
| POST | `/api/hotel/rooms/{roomId}/password` | hotel | new temporary room password, shown once (new guest / forgotten at the desk); the guest chooses an own one at the next sign-in | Hagar |
| – | follow-ups: `POST /api/follow-ups`, a follow-up planned in a visit, and `…/reschedule` | doctor, nurse | **only a 30-minute slot inside the clinic hours** (clinic_settings, e.g. 09:00–11:00 and 18:00–20:00) – one doctor; otherwise 400 (Dec 2026). Patient bookings had this rule already | Hagar |
| GET | `/api/hotel/statistics?month=2026-12` | hotel | the hotel's own figures from its check-in data: `guests, arrivals, departures, roomsUsed, roomNights, byNationality, guestsPerDay, rooms[{room, hotel, guests, nights}]`. The clinic figures come from `/api/statistics/…`. A reception sees only its own hotel | Hagar |
| GET / POST | `/api/hotel/employees` · `/{id}/deactivate` · `/{id}/reactivate` | hotel | the hotel's staff file and the employees' portal logins (`{person, housing?, room?}` → `{username, temporaryPassword}`). No clinic record is made | Hagar |
| POST | `/api/auth/change-password` | any logged-in user | `{currentPassword, newPassword}` (min. 4 characters) → user with `mustChangePassword: false` | Hagar |
| POST | `/api/auth/password-reset-requests` | **public** | `{username, phone, checkInDate}` ("Forgot password?") → 202, always the same message (does not reveal if the user exists or the details were wrong). A room guest must give the phone number they gave the hotel (compared by its last 9 digits, so +49…, 0049… and 0151… all work) and the check-in date (±1 day); otherwise no request is made. A waiting request is closed when the hotel checks the room out or in | Hagar |
| GET | `/api/auth/password-reset-requests` | doctor | waiting requests of **clinic staff** (doctor / nurse) only. The clinic does not handle guest or employee accounts (user decision, Dec 2026); the nurse resets nothing (403) | Hagar |
| POST | `/api/auth/password-reset-requests/{id}/reset` | doctor | temporary 6-digit password for a staff account, shown once; a new one must be chosen at the next sign-in. A guest / employee request → 403 | Hagar |
| GET | `/api/hotel/password-requests` | hotel | waiting requests of **guests and resort employees**. A reception sees only its own hotel's rooms (SR-… for `sunrise`), the central `hotel` account every room; employees: every hotel account. Each has `phone` = the number on record: the reception calls THAT number | Hagar |
| POST | `/api/hotel/password-requests/{id}/reset` | hotel | temporary 6-digit password, shown once. Another hotel's room or a staff account → 403; 409 if the guest has checked out in the meantime | Hagar |
| GET | `/api/stays?status=checked-out` · `?status=current` | hotel | the hotel's stays (`hotel.guest_stays`), kept after check-out. Clinic roles → 403 | Hagar |
| GET | `/api/dashboard` | doctor, nurse | today's encounters, follow-ups today/overdue, pending requests, medication alerts, active emergencies | Hagar |
| GET | `/api/patients?q=` | doctor, nurse | search by name, room, nationality | Menna |
| GET | `/api/patients/{id}` | doctor, nurse | one patient (with calculated `age`) | Menna |
| POST / PUT | `/api/patients`, `/api/patients/{id}` | doctor, nurse | register / edit (no age field; DOB not in the future; phone `+code number`; `language` en/ar/de/it/ru/pl, `arrivalDate`, `departureDate` – departure not before arrival) | Menna |
| POST | `/api/patients/{id}/hide` | doctor, nurse | `{reason}` – a record added by mistake leaves the lists, nothing is deleted. 409 when it is in use (e.g. it has a visit) | Menna |
| POST / GET | `/api/patients/{id}/restore` · `/api/patients/hidden` | doctor, nurse | bring a hidden record back · list of hidden records | Menna |
| GET | `/api/patients/{id}/medical-report/html` · `/pdf` | doctor | report with every visit from arrival to departure, made from the saved visits each time | Menna |
| GET | `/api/patients/me` | patient | own record (the person in `X-Patient-Id`, with the identity token) | Menna |
| GET | `/api/patients/mine` | patient | the records of everybody in my room who uses the clinic (an employee: one) | Hagar |
| GET | `/api/classifications` | doctor, nurse | dropdown values | Menna |
| POST | `/api/encounters` | doctor | save a visit: lists of main complaints, diagnoses, suspected diagnoses, treatments, further instructions and investigations, vital signs, prescription lines (stock ↓ only for dispensed clinic medicines), follow-up. See the example below | Menna |
| PUT | `/api/encounters/{id}` | doctor | correct a saved visit. `revision` = the version that was opened (409 if somebody saved in between). The old version is kept in `encounter_history`; stock changes only by the difference | Menna |
| GET / POST / DELETE | `/api/clinical-options` | doctor | values typed under "Other": `{category: [labels]}` / `{category, label}` → the stored label. "Ear  Ache" and "ear ache" are one value. Text that looks like personal data is refused (400). Never a DSS rule | Menna |
| GET | `/api/drug-catalog?q=amox` | doctor | medicines outside the stock (RxNav / RxNorm). Only the medicine name leaves the server. Says when the catalogue does not answer | Salma |
| GET | `/api/encounters/{id}/prescription` | doctor | preview (`html`), last safety check (`openAlerts`, `incomplete`), `problems` that block issuing, versions issued so far | Menna |
| POST | `/api/encounters/{id}/prescription` | doctor | `{visitRevision, confirmed, acknowledgedAlerts, reason}` → issues the document after a fresh safety check. Issuing the same visit version again returns the same document; a corrected visit gives a new revision (`reason` needed) and the old one becomes SUPERSEDED | Menna |
| POST | `/api/issued-prescriptions/{id}/send` | doctor | puts it into this patient's portal. Sending twice makes no second copy (`timesSent`). No e-mail, no stock change | Menna |
| GET | `/api/issued-prescriptions/{id}/html` · `/pdf` · `/api/patients/{id}/issued-prescriptions` | doctor | read, print or download again; every version of a patient | Menna |
| GET / PUT | `/api/doctor/profile` | doctor | what is printed about the doctor and the clinic. Empty until the doctor fills it in | Menna |
| GET | `/api/patients/me/prescriptions` · `/{id}/html` · `/{id}/pdf` | patient + own PIN (or the parent's for a child) | only documents the doctor **sent** to this patient; another patient's id → 404. No suspected diagnoses, warnings, scores, notes or reasons | Menna |
| GET | `/api/encounters?date=` or `?from=&to=` | doctor, nurse | encounters of a day, or of a date range (`to` defaults to today; at most one year) – the app loads the last 30 days | Menna |
| GET | `/api/encounters/{id}` | doctor, nurse | one encounter | Menna |
| PUT | `/api/encounters/{id}/vital-signs` | doctor | correct the vital signs of a saved visit | Menna |
| POST | `/api/patients/{id}/vital-signs` | nurse | pre-visit vital signs (objective values only, no score or advice) – V34 | – |
| GET | `/api/patients/{id}/vital-signs/open` | doctor, nurse | pre-visit recordings not yet confirmed in a visit (last 12 h), newest first | – |
| GET | `/api/patients/{id}/encounters` | doctor, nurse | visit history | Menna |
| GET | `/api/medications` | doctor, nurse | medicines + batches + status | Salma |
| GET | `/api/medications/available` | doctor, nurse | prescription box: not expired, quantity > 0 | Salma |
| GET | `/api/medications/alerts` | doctor, nurse | expired / expiring soon / low stock | Salma |
| GET | `/api/medications/movements` | doctor, nurse | stock history | Salma |
| POST | `/api/medications` | nurse | receive stock (new medicine / new batch / more units) | Salma |
| POST | `/api/medications/batches/{id}/adjust` | nurse | `{quantityChange, reason}` (never below 0) | Salma |
| POST | `/api/emergencies` | nurse, patient | report `{type, location, description, phone, photo, latitude, longitude, accuracy, address, locationSource, guestRef}` – straight to the doctor (SENT), for everyone | Salma |
| POST | `/api/emergencies/public` | **public** | report without login → SENT, straight to the doctor; the answer has a random `trackingKey` | Salma |
| GET | `/api/emergencies/public/{trackingKey}` | **public** | progress of that one report and the doctor's answer, no names | Salma |
| PATCH | `/api/emergencies/{id}/decline` | doctor | `{advice}` (free text, ≤ 500) – "not an emergency" + what the patient should do: SENT → DECLINED. Only before he acknowledged it (else 409). The nurse gets 403 – she does not triage (clinical feedback, Dec 2026; V19) | Salma |
| GET | `/api/emergencies/mine` | patient | the patient's own reports with status and the doctor's answer (`doctorAdvice`, renamed in V905.1) | Salma |

**Location (26 Dec 2026).** `location` (room or place as text) stays the only mandatory place. The position is optional and sent only after the reporter confirmed it on the map: `latitude` −90…90, `longitude` −180…180, `accuracy` in metres, `locationSource` DEVICE, MAP or MANUAL.

Every emergency in the answers has `reportedBy` (the reporter's name, "Guest" without an account) and `reporterPatientId`.
| GET | `/api/emergencies`, `/api/emergencies/active` | doctor, nurse | all / active for the doctor (SENT, ACKNOWLEDGED, ON_THE_WAY) | Salma |
| PATCH | `/api/emergencies/{id}/advance` | doctor | Sent → Acknowledged → On the way → Completed (the doctor cannot report, only receive) | Salma |
| POST | `/api/patients/{id}/intake-forms` | doctor, nurse | the 31 answers (all mandatory) → updates the patient record | Marvey |
| GET | `/api/patients/{id}/intake-forms` | doctor, nurse | earlier forms (`submittedByPatient`, `verified`) | Marvey |
| POST | `/api/patients/me/intake-forms` | patient | the patient fills in the form in the app `{language, sex, answers}` – waits for review, the record is **not** changed yet (V17). What the patient typed (allergies, medicines, illnesses) is translated into English for the doctor when the AI translator is set up: each answer keeps `details` (English) and `original` (the patient's words); `notTranslated: true` when it could not be translated (the form is still saved). The whole form is in `GET /api/patients/{id}/intake-forms` | Hagar |
| GET | `/api/intake-forms/to-review` | doctor, nurse | forms filled in by patients, not reviewed yet | Hagar |
| PATCH | `/api/intake-forms/{id}/verify` | doctor, nurse | reviewed with the patient → allergies, illnesses, medicines go to the record (409 if already reviewed) | Hagar |
| GET | `/api/statistics/monthly?month=2026-11` | doctor, hotel | monthly report of the whole clinic, calculated in the database. Counts only | Marvey |
| GET | `/api/statistics/rooms?month=2026-12` | doctor, hotel (a reception: its own rooms) | per-room figures for the clinic: ONLY rooms whose guests used the clinic (visit, emergency, appointment), and `guests` is always 0 – the clinic does not see hotel guests who never used it (`RoomStatistics`) | Hagar |
| GET | `/api/follow-ups?status=` | doctor, nurse | all follow-ups (status incl. calculated `OVERDUE` / `TODAY`) | Ahmed |
| POST | `/api/follow-ups` | doctor, nurse | new follow-up (409 if the slot is taken) | Ahmed |
| PATCH | `/api/follow-ups/{id}/confirm` · `/decline` · `/missed` · `/reschedule` | doctor, nurse | status changes; `reschedule` also moves a MISSED one back to UPCOMING | Ahmed |
| PATCH | `/api/follow-ups/{id}/undo-missed` | doctor, nurse | MISSED → UPCOMING (409 if not missed or already booked again) | Ahmed |
| PATCH | `/api/follow-ups/{id}/cancel` | doctor, nurse | REQUESTED or UPCOMING → CANCELLED, the slot is free again (409 otherwise) | Ahmed |
| POST | `/api/appointments/{id}/cancel` | patient | cancel an own appointment before it starts (404 not own, 409 too late) | Ahmed |
| GET | `/api/patients/{id}/follow-ups` | doctor, nurse | one patient's follow-ups | Ahmed |
| GET | `/api/appointments/free-slots?date=` | any logged-in | free clinic slots inside the working hours, every 30 min – without the slots of **every** patient's active booking and of walk-in visits (a visit not started from a booking blocks the slot it started in), and without past times today. The patient portal always asks this (a patient's browser only knows her/his own bookings); `POST /api/appointments` refuses such a slot with 409 | Ahmed |
| GET | `/api/clinic/settings` | **public** | working hours (1 or 2 periods), the doctor's name + phone (emergency "Call the doctor"), `slots` (V15) | Hagar |
| PUT | `/api/clinic/settings` | doctor | `{doctorName, doctorPhone, morningStart, morningEnd, eveningStart?, eveningEnd?}` – full/half hours, periods must not overlap | Hagar |
| POST | `/api/appointments` | patient | book → status REQUESTED | Ahmed |
| GET | `/api/appointments/mine` | patient | own appointments (each has `rebookedAs`) | Ahmed |
| POST | `/api/appointments/{id}/rebook` | patient | book one of the own MISSED appointments again `{date, time}` → new REQUESTED (404 not own, 409 not missed / already booked again) | Ahmed |
| GET | `/api/health-chat` | patient | `{ready, sources:[{name, publisher, url, licence}]}` – is the guest health chat set up, and its trusted sources | Hagar |
| POST | `/api/health-chat` | patient | `{question (≤ 500), language: en, ar, de, it, ru or pl, history?: [{role: user or assistant, text}] (≤ 8)}` → `{status: answered / not_found / needs_doctor, answer, urgency: none / clinic / emergency, sources:[{title, publisher, section, url}]}`. Answers only from the trusted texts (docs/AI-FEATURES.md §6); nothing stored; 429 after 15 questions in 10 min | Hagar |

Emergency report body: `{ type*, location*, description, phone, photo }`. **photo** is an image data URL (`data:image/jpeg;base64,...`, at most about 1 MB) and is **optional** for everyone, so a report is never held up (the form asks for it prominently only for Fall / injury, Allergic reaction and Other). The photo is returned in every alert (`photo`).
## Example: save an encounter with a prescription and a follow-up

```http
POST /api/encounters
Authorization: Bearer eyJ…
Content-Type: application/json

{
  "patientId": 1,
  "mainComplaints": ["Fever", "Sore throat"],
  "classification": "Respiratory",
  "diagnoses": ["Pharyngitis"],
  "suspectedDiagnoses": ["Streptococcal pharyngitis"],
  "treatments": ["Fluids and rest"],
  "furtherInstructions": ["Come back if the fever lasts more than 3 days"],
  "investigations": [ { "label": "Rapid strep A test", "category": "LAB_OTHER" } ],
  "vitalSigns": { "temperature": 38.6, "spo2": 97, "pulse": 92 },
  "prescriptions": [
    { "medicationId": 1, "quantity": 10, "dose": "500 mg", "frequency": "3x daily", "durationDays": 3, "route": "Oral", "dispensed": true },
    { "name": "Cefuroxime", "rxcui": "2194", "dose": "1 tablet", "frequency": "2x daily", "durationDays": 5, "dispensed": false }
  ],
  "followUp": { "date": "2026-12-03", "time": "09:30", "reason": "Re-check throat" }
}
```

The whole request is **one transaction**: if the stock is not enough (409) or the follow-up time is taken (409), nothing is saved. An open critical warning without the doctor's acknowledgement and reason is also refused with 409.

### December 2026 additions (feedback round 2)
The SMS parts of this round were replaced by verification codes by e-mail (24 December 2026).
- **No-passport exception:** a person in a check-in (`/api/hotel/check-in`) or a patient (`/api/patients`) may have an empty `passportNumber` when `noPassportReason` (max 200 characters) is given **and** the person has a phone number; otherwise 400 "Enter the passport / ID number – or tick \"No passport / ID\" and give the reason and a phone number." `PatientDto` and the room-guest list return `noPassportReason`.
- **Health chat answers** come as `summary`, `steps[]` and `warnings[]` (plus the old `answer` text, built from them).

### Decision support and medical updates (26 December 2026)

| Method | Path | Who | What |
|---|---|---|---|
| POST | `/api/dss/medication` | doctor | `{patientId, medicines:[{key, medicationId \| rxcui \| name, activeIngredient, route}], pregnancyStatus, gestationWeeks}` → for each line `result` (ISSUES_FOUND, CHECK_INCOMPLETE, CHECKED_NO_ISSUES), `alerts`, `identification` (INVENTORY, CATALOG, DOCTOR_ENTERED, NOT_IDENTIFIED, UNAVAILABLE) and `safetyNotice` = "Medication safety check incomplete – doctor review required." whenever something could not be checked |
| POST | `/api/dss/suggestions` | doctor | `{patientId, findings:[…], vitalSigns}` → suspected diagnoses and investigations to consider, each with the findings that triggered it, what is missing, limitations, source and approval status. Nothing is stored or ordered `urgent` = emergency, listed first; `noRoutineTests` = the source says tests are usually not needed; `understood` = words that were read as another word. |
| GET | `/api/dss/encounters/{id}/acknowledgements` | doctor | warnings the doctor confirmed for this visit, with the reasons |
| GET | `/api/medical-updates?q=&specialty=&type=&from=&to=` | doctor | stored headlines with date, source and link, and the state of each source (OK, UNAVAILABLE, NEVER) |
| POST | `/api/medical-updates/refresh` | doctor | asks the sources again (each at most every 15 minutes) |

### December 2026 additions (instructor feedback: nurse and doctor roles)
- **Nurse – optional pre-visit step:** `POST /api/patients/{id}/vital-signs` stores objective measurements only (`systolic`, `diastolic`, `pulse`, `temperature`, `respiratoryRate`, `spo2`, `onOxygen`, `consciousness` A/C/V/P/U, `weight`); no NEWS2, severity or advice is returned. The doctor's visit form loads the open recording; `POST /api/encounters` with `nurseVitalSignsId` links it and records the doctor's confirmation (`confirmed_by`, `confirmed_at`). Another patient's recording → 400; already confirmed → 409. A visit without a nurse recording works as before.
- **Doctor only:** visits (`POST /api/encounters`), correcting a saved visit's vital signs, all decision support (`/api/dss/clinical`, `/api/dss/medication`, `/api/dss/patients/{id}/alerts`), the rule catalogue and its approval (`/api/dss/rules…`), warning overrides, and emergency decisions (`/api/emergencies/{id}/advance`, `/decline`). Emergency reports go straight to the doctor; the nurse can still report one but never approves, rejects or triages it.
