# Software Requirements Specification – Resort Clinic System

Version 3.0 · 26 December 2026 · collected by Hagar Khaled (each module section is written by its owner)

## 1. Introduction

**Purpose.** This document lists the functional and non-functional requirements of the Resort Clinic System,
a clinical information system for a general clinic in a resort area (one physician and three nurses) that serves
guests and staff of several hotels. The hotels' system and the clinic's system are separate (section 2).

**Scope.** In scope: patient records, clinical encounters with prescriptions linked to the medication stock,
prescription documents, rule-based decision support, follow-ups and patient bookings, medication inventory, emergency alerts with location, a multilingual printable intake form,
and automatic monthly statistics. Out of scope: billing and insurance claims, integration with hospital systems,
automatic reading of handwritten forms.

**Users.** Doctor, Nurse, Patient (limited account; a hotel room login with a personal PIN for each guest), Hotel reception
(check-in / check-out, room passwords, hotel statistics; of the clinic only the monthly statistics), Guest without account (emergency button only).

**Definitions.** *Encounter* = a visit that happened (medical record). *Follow-up / appointment* = a visit planned
for the future, with a status. In the app an encounter is shown as a **Visit** (the code keeps the word *encounter*).
*Room account* = permanent patient login per hotel room, used by the guest who is checked in. *FEFO* = first-expiry-first-out. *Overdue* = date passed and still Upcoming.

## 2. Overall description

- Frontend: React 19 single-page app (Vercel). Backend: Spring Boot 4 REST API, Java 21 (Render).
  Database: PostgreSQL 17 on Neon with Flyway migrations. External: RxNav (medicines), OpenStreetMap (emergency map), PubMed, WHO, ECDC, EMA and FDA (Medical Updates), Brevo (e-mail codes).
- Every request to the backend carries a signed JWT; passwords are stored as BCrypt hashes.
- **Hotel and clinic are two systems.** Only the name and the room number of a guest go from the hotel to the clinic, nothing goes back.
  Business rules, permissions, architecture and data flow: [CLINICAL-FEEDBACK-2026-12-26.md](CLINICAL-FEEDBACK-2026-12-26.md).
- The signed paper intake form stays part of the workflow (legal reasons); the system digitises the work around it.

## 3. Functional requirements

Each module owner keeps her/his section up to date:

| § | Module | Owner | File |
|---|---|---|---|
| 3.1 | Authentication, roles, dashboard, patient portal | Hagar | [srs/01-auth-dashboard-portal.md](srs/01-auth-dashboard-portal.md) |
| 3.2 | Patient records, clinical encounter and prescriptions | Menna | [srs/02-patients-encounters.md](srs/02-patients-encounters.md) |
| 3.3 | Medication inventory, emergency alerts | Salma | [srs/03-medications-emergency.md](srs/03-medications-emergency.md) |
| 3.4 | Multilingual intake form, statistics and monthly report | Marvey | [srs/04-intake-statistics.md](srs/04-intake-statistics.md) |
| 3.5 | Follow-ups and appointments, CI/CD, deployment | Ahmed | [srs/05-follow-ups-cicd.md](srs/05-follow-ups-cicd.md) |

## 4. Non-functional requirements

| ID | Requirement |
|---|---|
| NFR-1 Security | All endpoints except login, health and the public emergency report require a valid JWT. Role checks on every endpoint (`@PreAuthorize`). Passwords only as BCrypt hashes. Secrets only in environment variables, never in git. |
| NFR-2 Privacy | A patient sees only her/his own data, with a personal PIN; a parent sees a child's. The hotel never receives clinic data and the clinic receives only name and room number. Both rules are enforced in the backend and checked by automated tests. Outside services never receive patient data (exception: a position the reporter asks an address for). Demo data only in the repository. |
| NFR-3 Session | The login is kept in sessionStorage: closing the browser logs out (shared clinic computer). Tokens expire after 8 hours. |
| NFR-4 Data integrity | Stock never goes below zero and is never taken twice for the same prescription; no double booking of a slot; a visit with its prescriptions and follow-up is saved in one transaction; corrected visits and issued prescriptions keep their earlier versions. |
| NFR-5 Usability | Works on desktop and mobile widths; the intake form exists in 6 languages incl. right-to-left Arabic; printed pages show no menus or buttons. |
| NFR-6 Performance | Every page loads in under 2 seconds on the clinic network; the doctor's emergency banner refreshes at least every 5 seconds. |
| NFR-7 Maintainability | One folder per page, one backend package per module, one Flyway file per table change. Every module has automated tests; CI runs them on every pull request. |
| NFR-8 Availability | Deployed on Vercel + Render + Neon; health check `GET /api/health`. |
| NFR-10 Clinical safety | A check that could not be completed is always shown as incomplete, never as safe. Only physician-approved rules run on real data. Late answers never replace newer ones. The backend repeats the safety check before saving and before issuing a prescription. |
| NFR-11 External services | When an outside service does not answer, the page says so and the work goes on: typed medicines, a written emergency location, stored headlines. |
| NFR-9 One source of data | With `REACT_APP_API_URL` set, the database is the only source: every save goes through the API (new records get the database id) and the pages load fresh data after sign-in and every 10 seconds. If the database cannot be reached, a message is shown and nothing is kept only in the browser (an emergency report tells the reporter to call the clinic). Without it the app runs in demo mode in the browser. |

## 5. Traceability to the TA feedback

| TA comment | Requirement(s) |
|---|---|
| 1 Patient access for booking + emergencies | FR-AUTH-3, FR-AUTH-6, FR-PORTAL-1…4, FR-FU-6, FR-EM-2 |
| 2 Mandatory answers, professional print | FR-INT-2, FR-INT-3, FR-INT-4 |
| 3 Age from date of birth | FR-PAT-2 |
| 4 No hotel name on the form | FR-INT-5 |
| 5 Follow-ups vs encounters | FR-FU-1…5, FR-ENC-7 |
| 6 Type and batch check boxes | FR-MED-2 |
| 7 Prescribing decreases stock | FR-ENC-4, FR-MED-4 |
| 8 Charts disappear when printing | FR-STAT-4 |
| 9 Link everything that must be linked | FR-ENC-4…7, FR-DASH-2, FR-INT-6, FR-INT-8, FR-PAT-6 |
| Phase 2 additions (team) | Patient emergencies straight to the doctor, call first FR-EM-6, FR-EM-7 · photo of the incident FR-EM-8 · phone-style portal FR-PORTAL-5 · portal languages FR-PORTAL-6 · guest accounts page FR-PORTAL-7 · forgot-password steps FR-AUTH-10 · missed appointments undo / reschedule / book again FR-FU-7, FR-FU-8 · collapsible encounter sections FR-ENC-9 · clean printing FR-PRINT-1 · password change / reset FR-AUTH-7, FR-AUTH-8 · new login and languages FR-AUTH-9 · design-system theme FR-UI-1 |

### Doctor's feedback of 26 December 2026

| Feedback | Requirements |
|---|---|
| Visits, "Other" values, abdomen option, "Further Treatment and Instructions" | FR-ENC-1, 2, 10–14 |
| Prescriptions, catalogue, printing, portal | FR-RX-1…8, FR-PORTAL-9 |
| Decision support | FR-DSS-1…7 |
| Medical Updates | FR-UPD-1…3 |
| Separation of hotel and clinic, registration, PIN | FR-SEP-1…6, FR-PORTAL-8 |
| Emergency location | FR-EM-10, FR-EM-11 |
| Hotel account without follow-ups | FR-SEP-4 |

## 6. Traceability to features and tests, diagrams

- Every requirement is traced to the feature (pull request) that implements it and to its test cases in
  [TRACEABILITY.md](TRACEABILITY.md).
- UML diagrams (draw.io, with PNG previews) are in [diagrams/](diagrams/): use case, class, EER, the sequence diagrams
  *guest books an appointment*, *emergency report*, *visit with a prescription*, *prescription document* and *patient session*, the data flow and architecture diagram, and the activity diagram
  *check-in → intake → visit → check-out*.
- Sprint records and the Scrum meeting minutes are in [scrum/](scrum/).
