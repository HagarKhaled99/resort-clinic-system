# REST API – Resort Clinic System

Base URL: `http://localhost:8080` (local) or the Render address (deployed).
Every endpoint except the three **public** ones needs the header `Authorization: Bearer <token>` from `POST /api/auth/login`.
Errors come back as JSON with a readable `message`, e.g. `{"status":409,"message":"The time 2026-12-01 10:00 is already booked. …"}`.

| Method | Path | Who | What | Owner |
|---|---|---|---|---|
| GET | `/api/health` | public | server + database up? | Hagar |
| POST | `/api/auth/login` | public | `{username, password, role}` → `{token, user}` | Hagar |
| GET | `/api/auth/me` | any | the logged-in user | Hagar |
| GET | `/api/auth/room-accounts` | doctor, nurse | every room account: occupied?, guest, check-out date | Hagar |
| POST | `/api/auth/room-accounts/{roomId}/check-in` | doctor, nurse | `{patientId, password?, checkOutDate}` → links the guest to the room (no password = temporary one) | Hagar |
| POST | `/api/auth/room-accounts/{roomId}/check-out` | doctor, nurse | account off, guest link → NULL, password cleared (also automatic after the check-out date) | Hagar |
| POST | `/api/auth/change-password` | any logged-in user | `{currentPassword, newPassword}` (min. 4 characters) → user with `mustChangePassword: false` | Hagar |
| POST | `/api/auth/password-reset-requests` | **public** | `{username}` ("Forgot password?") → 202, always the same message (does not reveal if the user exists) | Hagar |
| GET | `/api/auth/password-reset-requests` | doctor, nurse | waiting requests – doctor: every account, nurse: guest / patient accounts only | Hagar |
| POST | `/api/auth/password-reset-requests/{id}/reset` | doctor, nurse | temporary 6-digit password, shown once; the user must choose a new one at the next sign-in | Hagar |
| POST | `/api/auth/patient-accounts` | doctor, nurse | staff patients only: `{patientId}` → `{username, temporaryPassword}` (username = phone) | Hagar |
| GET | `/api/dashboard` | doctor, nurse | today's encounters, follow-ups today/overdue, pending requests, medication alerts, active emergencies | Hagar |
| GET | `/api/patients?q=` | doctor, nurse | search by name, room, nationality | Menna |
| GET | `/api/patients/{id}` | doctor, nurse | one patient (with calculated `age`) | Menna |
| POST / PUT | `/api/patients`, `/api/patients/{id}` | doctor, nurse | register / edit (no age field; DOB not in the future; phone `+code number`; `language` en/ar/de/it/ru/pl, `arrivalDate`, `departureDate` – departure not before arrival) | Menna |
| GET | `/api/patients/me` | patient | own record | Menna |
| GET | `/api/classifications` | doctor, nurse | dropdown values | Menna |
| POST | `/api/encounters` | doctor | visit ("encounter" in the code) + vital signs + prescriptions (stock ↓) + follow-up | Menna |
| GET | `/api/encounters?date=` | doctor, nurse | encounters of a day | Menna |
| GET | `/api/encounters/{id}` | doctor, nurse | one encounter | Menna |
| PUT | `/api/encounters/{id}/vital-signs` | doctor, nurse | record / correct vital signs | Menna |
| GET | `/api/patients/{id}/encounters` | doctor, nurse | visit history | Menna |
| GET | `/api/medications` | doctor, nurse | medicines + batches + status | Salma |
| GET | `/api/medications/available` | doctor, nurse | prescription box: not expired, quantity > 0 | Salma |
| GET | `/api/medications/alerts` | doctor, nurse | expired / expiring soon / low stock | Salma |
| GET | `/api/medications/movements` | doctor, nurse | stock history | Salma |
| POST | `/api/medications` | nurse | receive stock (new medicine / new batch / more units) | Salma |
| POST | `/api/medications/batches/{id}/adjust` | nurse | `{quantityChange, reason}` (never below 0) | Salma |
| POST | `/api/emergencies` | nurse, patient | report `{type, location, description, phone}` – nurse: straight to the doctor (SENT); patient: PENDING_REVIEW | Salma |
| POST | `/api/emergencies/public` | **public** | report from the login page (guest) → PENDING_REVIEW | Salma |
| GET | `/api/emergencies/pending-review` | nurse | patient / guest reports waiting for the nurse (oldest first) | Salma |
| PATCH | `/api/emergencies/{id}/approve` | nurse | PENDING_REVIEW → SENT: the doctor now sees it | Salma |
| PATCH | `/api/emergencies/{id}/decline` | nurse | `{advice}` (required) → DECLINED: the patient reads what to do | Salma |
| GET | `/api/emergencies/mine` | patient | the patient's own reports with status and the nurse's advice | Salma |

Every emergency in the answers has `reportedBy` (the reporter's name, "Guest" without an account) and `reporterPatientId`.
| GET | `/api/emergencies`, `/api/emergencies/active` | doctor, nurse | all / active for the doctor (SENT, ACKNOWLEDGED, ON_THE_WAY) | Salma |
| PATCH | `/api/emergencies/{id}/advance` | doctor | Sent → Acknowledged → On the way → Completed (the doctor cannot report, only receive) | Salma |
| POST | `/api/patients/{id}/intake-forms` | doctor, nurse | the 31 answers (all mandatory) → updates the patient record | Marvey |
| GET | `/api/patients/{id}/intake-forms` | doctor, nurse | earlier forms | Marvey |
| GET | `/api/statistics/monthly?month=2026-11` | doctor | monthly report numbers | Marvey |
| GET | `/api/follow-ups?status=` | doctor, nurse | all follow-ups (status incl. calculated `OVERDUE` / `TODAY`) | Ahmed |
| POST | `/api/follow-ups` | doctor, nurse | new follow-up (409 if the slot is taken) | Ahmed |
| PATCH | `/api/follow-ups/{id}/confirm` · `/decline` · `/missed` · `/reschedule` | doctor, nurse | status changes; `reschedule` also moves a MISSED one back to UPCOMING | Ahmed |
| PATCH | `/api/follow-ups/{id}/undo-missed` | doctor, nurse | MISSED → UPCOMING (409 if not missed or already booked again) | Ahmed |
| GET | `/api/patients/{id}/follow-ups` | doctor, nurse | one patient's follow-ups | Ahmed |
| GET | `/api/appointments/free-slots?date=` | any logged-in | free clinic slots (09:00–16:30, every 30 min) | Ahmed |
| POST | `/api/appointments` | patient | book → status REQUESTED | Ahmed |
| GET | `/api/appointments/mine` | patient | own appointments (each has `rebookedAs`) | Ahmed |
| POST | `/api/appointments/{id}/rebook` | patient | book one of the own MISSED appointments again `{date, time}` → new REQUESTED (404 not own, 409 not missed / already booked again) | Ahmed |

Emergency report body: `{ type*, location*, description, phone, photo }`. **photo** is an image data URL (`data:image/jpeg;base64,...`, at most about 1 MB) and is **required for patients and guests** (400 "Please take or upload a photo of the incident."); staff reports need none. The photo is returned in every alert (`photo`).
## Example: save an encounter with a prescription and a follow-up

```http
POST /api/encounters
Authorization: Bearer eyJ…
Content-Type: application/json

{
  "patientId": 1,
  "complaint": "Fever, sore throat",
  "classification": "Respiratory",
  "diagnosis": "Pharyngitis",
  "diagnosisStatus": "PROVISIONAL",
  "vitalSigns": { "temperature": 38.6, "spo2": 97, "pulse": 92 },
  "prescriptions": [ { "medicationId": 1, "quantity": 10, "dose": "500 mg", "frequency": "3x daily", "durationDays": 3 } ],
  "followUp": { "date": "2026-12-03", "time": "10:30", "reason": "Re-check throat" }
}
```

The whole request is **one transaction**: if the stock is not enough (409) or the follow-up time is taken (409), nothing is saved.
