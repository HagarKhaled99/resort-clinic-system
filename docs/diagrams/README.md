# GuestCare diagrams – why we made them and what they show

Every diagram has a `.png` to look at and a `.drawio` to edit (open it on app.diagrams.net). They show the final system of
29 December 2026. All except the database diagram are drawn by `backend/tools/make_diagrams.py`.

## At a glance

| Diagram | File | Part of GuestCare | Presented by |
|---|---|---|---|
| Use case | `guestcare-use-case` | who may do what | Hagar |
| Class | `guestcare-class` | the objects in the backend | Menna |
| State: appointment | `guestcare-state-appointment` | life of a booking | Ahmed |
| State: emergency report | `guestcare-state-emergency` | life of an emergency | Salma |
| State: prescription document | `guestcare-state-prescription` | life of a prescription | Menna |
| Sequence: booking | `guestcare-sequence-booking` | a guest books a visit | Ahmed |
| Sequence: emergency | `guestcare-sequence-emergency` | report to the doctor | Salma |
| Sequence: patient session | `guestcare-sequence-patient-session` | login, PIN, logout | Hagar |
| Sequence: visit | `guestcare-sequence-visit-prescription` | saving a visit | Menna |
| Sequence: prescription | `guestcare-sequence-prescription` | issuing and sending | Menna |
| Decision support components | `guestcare-dss-components` | the parts of the decision support | Menna |
| Activity | `guestcare-activity-checkin-to-visit` | the whole stay of a guest | Menna |
| EER | `guestcare-eer` | the data and its relationships | Marvey |
| Database | `../database-diagram.drawio` | the main tables | Marvey |
| Data flow | `guestcare-data-flow` | hotel and clinic as two systems | Hagar |
| Pipeline | `guestcare-pipeline` | how we work, from requirement to deployment | Ahmed |

## Use case diagram

- **Why:** to agree on the actors and on what each one is allowed to do before building the pages.
- **What it models:** the whole system. Actors: visitor, patient, nurse, doctor, hotel reception, a nightly job, and the outside services.
- **How to explain it:** start with the actors. Green ovals are shared by the doctor and the nurse. Everything about diagnosis, decision support and the medical report belongs to the doctor only. The hotel reception sees no patient, only monthly counts.
- **In the code:** the roles are checked on every endpoint (`@PreAuthorize`).
- **Tables:** `USE-CASE-TABLES` describes every use case: actors, description, data, stimulus, response, comments.

## Class diagram

- **Why:** to plan the backend: which objects exist, what they know and what they can do.
- **What it models:** the entities in `backend/src/main/java`, with attributes, operations and relationships.
- **How to explain it:** start at `Patient`. A patient has many `Encounter` objects (visits) and many `FollowUp` objects (appointments). An `Encounter` **owns** its `VitalSigns`, `EncounterItem` and `Prescription` objects (filled diamond = composition). A `Prescription` may point to a `Medication`, or to none when the medicine is bought outside. `HotelGuestDirectory` is the only door between the hotel and the clinic.

## State diagrams

- **Why:** three things in GuestCare have a status that changes over time. A state diagram shows which changes are allowed; the backend refuses every other one with *409 Conflict*.

**Appointment** (`FollowUp`). A patient's booking starts as REQUESTED and becomes UPCOMING when the staff confirm it. An appointment planned by the clinic starts as UPCOMING. It ends as COMPLETED, DECLINED, CANCELLED or MISSED. "Today" and "Overdue" are only calculated from the date.

**Emergency report** (`EmergencyAlert`). SENT → ACKNOWLEDGED → ON_THE_WAY → COMPLETED. Only the doctor moves it. The doctor can also decline a new report, but must write advice for the patient.

**Prescription document** (`issued_prescriptions`). A preview is not stored. An issued document is FINAL and never changes. A correction makes a new revision and the old one becomes SUPERSEDED.

**Tables:** `STATE-TABLES` describes every state and every stimulus, as in the lecture.

## Sequence diagrams

- **Why:** to show the order of the messages between the person, the screen, the backend and the database, also when something goes wrong.
- **Booking:** free slots → request → checks (400 for a wrong date, 409 for a taken slot) → the nurse confirms. The last frame shows the cancellation.
- **Emergency:** the guest calls first; the written report goes straight to the doctor's phone and screen.
- **Patient session:** the room login is shared by a family, so each person also has a PIN. It ends with the logout.
- **Visit:** the visit, the stock and the follow-up are saved in one transaction: all or nothing.
- **Prescription:** issuing and sending are two separate steps of the doctor.

## Decision support components

- **Why:** the teaching team asked for the components of the decision support system.
- **What it models:** the visit form, the patient data, the inference engine, the knowledge base with 86 rules, the explanation and the log.
- **How to explain it:** follow one example. The patient takes warfarin and the doctor adds ibuprofen. The engine compares both with the label facts and finds an interaction (rule MED-09). The doctor sees the alert with its source beside the medicine.
- **Drug-drug interactions:** each medicine is compared with the other medicines of the prescription and with the patient's current medicines. It is part of the prescription; there is no separate search page.

## Activity diagram

- **Why:** to show the workflow across four roles, which no single page shows.
- **What it models:** hotel check-in → registration → health form → booking → visit → check-out.
- **How to explain it:** follow the arrows from lane to lane. Point out the four decisions: first time? confirmed? patient refuses? follow-up?

## EER and database diagrams

- **Why:** the EER explains the data without technology; the database diagram shows the real tables and keys that came from it.
- **How to explain the EER:** `USER` is specialised by role and `PATIENT` by type. A double line means "must take part". `VITAL SIGNS` is a weak entity: it cannot exist without a visit. A prescription is the many-to-many relationship between a visit and a medication.
- **Main tables only:** the full list with every column is in [DATABASE.md](../DATABASE.md).

## Data flow diagram

- **Why:** the doctor asked for the hotel's and the clinic's data to be separated.
- **What it models:** the two systems, the one connection between them (name and room number), the monthly counts that go back, and the outside services.

## Pipeline

- **Why:** to show our method: requirements, design, database, backend, frontend, tests, deployment, feedback.
- **What it models:** what repeats in every sprint, and what GitHub checks before a merge.
