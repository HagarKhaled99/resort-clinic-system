# Resort Clinic System

A clinical information and analytics system for the small medical clinic inside a hotel/resort
(1 doctor, 3 nurses). It replaces paper-only workflows with electronic patient records, while the
signed paper intake form stays part of the process.

## What it does

| Module | Description |
|---|---|
| Login & roles | Doctor and nurse accounts with different permissions; hotel guests sign in with their room (e.g. SR-214) |
| Hotel system | Separate from the clinic: check-in and check-out, room logins, hotel statistics. The clinic gets only the guest's name and room number; from the clinic the hotel sees only the monthly statistics (counts) |
| Patient portal | Guests register for care with their own details and a personal PIN (verification code by e-mail), read the prescriptions the doctor sent, see their next visit (e.g. the follow-up the doctor planned), book appointments and report emergencies, in six languages |
| Dashboard | Week/day schedule of visits and follow-ups coloured by status (Waiting, In visit, Late, Done, Requested, Missed) with a "Now" line; click a visit to see allergies, today's vitals and the last visit, then start/finish it or confirm a booking. Stat cards, active emergencies (acknowledge right there) and medication alerts |
| Patient records | Register patients (fields marked * are mandatory, the rest optional), search, view visit history |
| Clinical encounter | Main complaints, history, examination, case classification, suspected and confirmed diagnoses, investigations, treatment |
| Prescriptions | Clinic, catalogue or typed medicines; A4 document (PDF) that the doctor issues and sends to the patient's portal |
| Decision support | Rule-based (NEWS2, medication safety, suggestions, cluster signals), doctor only. No rule is approved by a physician yet, so the rules run only in the demo |
| Medical Updates | Headlines, events and publications from official sources and PubMed (doctor only) |
| Medications | Side-panel "Add medication" (name with RxNav suggestions, type, batch, quantity), stock, batch numbers, expiry dates, *Expiring Soon* (6 months) and *Low Stock* alerts, medicine name search (RxNav API) |
| Emergency alerts | Guests, patients and nurses report with type, place and, if they agree, the position on a map; the doctor receives it at once |
| Monthly statistics | Cases by classification, nationality and room, with percentages (doctor only) |
| Patient form | Printable patient intake form in the guest's language |
| Sila – medical interpreter (AI) | Doctor and patient speak their own language: speech-to-text, translation, back-translation and voice; **End conversation** clears everything (free tiers, optional) |
| Scan completed form (AI) | Reads the ticked answers of the signed paper intake form as suggestions; the nurse checks them before saving |

## Team

| Member | Area |
|---|---|
| Hagar | Login, Dashboard, roles, backend setup & authentication, project board |
| Menna | Patients, Clinical Encounter |
| Salma | Medications, Emergency alerts |
| Marvey | Statistics, Patient Form |
| Ahmed | Follow-ups, GitHub Actions (CI), tests |

Tasks, priorities and deadlines are tracked on our GitHub Project board; every change goes through
an issue → branch → pull request → review → merge.

## Tech stack

- **Frontend:** React 19, React Router, CSS (in the repository root)
- **Backend:** Java 21, Spring Boot 4, Spring Security + JWT, Spring Data JPA, Flyway (in [`backend/`](backend/README.md))
- **Database:** PostgreSQL (Neon); H2 in-memory for backend tests
- **Tests:** Jest + React Testing Library (frontend), JUnit 5 + MockMvc (backend)

## How to run (quick start)

You need **Node.js 18+** and **Java 21+**. Open **two terminals** and keep both open while you use the app.

**Terminal 1 – backend (port 8080)**

```powershell
cd backend
# synthetic demo only – a real database leaves both unset (then no demo data, no demo setup codes, no pending DSS rules)
$env:FLYWAY_LOCATIONS = "classpath:db/migration,classpath:db/demo"
$env:DSS_DEMO_MODE = "true"
.\mvnw spring-boot:run
```

Wait until it prints `Started BackendApplication` (15–20 seconds). The first run downloads the libraries and takes longer.

**Terminal 2 – frontend (port 3000)**

```powershell
npm install        # only the first time
npm start
```

The browser opens http://localhost:3000. Sign in with `doctor`, `nurse` or the room `SR-214` – the password is `1234`.

| Who | Where | Login |
|---|---|---|
| Doctor / nurse | http://localhost:3000 | `doctor` / `1234`, `nurse` / `1234` |
| Hotel guest | http://localhost:3000, Patient tab | any checked-in room, e.g. `SR-214`, `CB-108`, `SR-305` / `1234` |
| Hotel reception (checks guests in and out) | http://localhost:3000/hotel | `hotel` / `1234` |

With `FLYWAY_LOCATIONS` as above the backend fills the database with synthetic demo data (guests in three hotels,
visits, follow-ups, emergencies, stock) – see [`backend/README.md`](backend/README.md#demo-data). Without it (the
default, e.g. on Render) only the real migrations run, and the seeded accounts must change the starting password
at the first sign-in (V31).

**Try the newer features (demo):**

- *Personal PIN:* room `SR-214` → choose Anna Müller → "First time? Set your PIN" → code `DEMO2468` (demo only),
  date of birth `1992-03-14`, passport `C01X00T47`, any new PIN of 4–8 digits. New check-ins get real one-time
  codes on the reception's check-in result.
- *Forgot PIN:* in the PIN box "Forgot your PIN?" → the reception (`hotel` / `1234`, `/hotel`) approves it under
  password requests → the single-use code goes by SMS (or, without Twilio / without a guest phone, is shown to the
  desk for its SMS button / for handing over in person after an ID check).
- *Nurse vital signs:* nurse → Vital signs → choose a patient → enter the measurements → "Save vital signs". The
  nurse sees no scores or interpretation; the doctor finds the values in that patient's visit form for review, and
  saving the visit confirms them.
- *Decision support:* doctor → New visit → choose a patient, enter vital signs (e.g. temperature 40.6); the check
  runs automatically while typing ("Recheck" repeats it). All rules are pending physician approval; with `DSS_DEMO_MODE=true` they are shown labelled
  "demo – pending physician approval". The doctor approves rules on the Decision-support rules page.
- *Visit report:* after the doctor saves a visit, the guest (after their PIN) sees "Your visit reports": confirmed
  diagnosis, medicines, instructions, follow-up – or "Book a follow-up".

Before the first run, create two files. Neither is uploaded to GitHub:

- `.env.local` in the project folder, with the line `REACT_APP_API_URL=http://localhost:8080`
- `backend/.env` with the database settings, plus `GEMINI_API_KEY` if you want the AI features (see [`backend/README.md`](backend/README.md))

**If something goes wrong:**

| Message | Fix |
|---|---|
| "Cannot reach the server. Is the backend running?" | Terminal 1 is closed or not ready yet – start the backend and wait for `Started BackendApplication` |
| "Port 8080 (or 3000) is already in use" | The app is already running in another terminal – use that one, or close it first |
| New patients disappear after a restart | `backend/.env` uses the in-memory database – every restart starts again from the demo data. Put the Neon database settings in it to keep the data |

To stop the app, press `Ctrl + C` in each terminal.

## Run the frontend

Requires Node.js 18+.

```bash
npm install
npm start          # http://localhost:3000
npm test           # run the tests
```

Demo accounts: `doctor` / `1234`, `nurse` / `1234` and the hotel room `SR-214` / `1234` (patient Anna Müller).

**Two modes:**

| Mode | How | Where the data is |
|---|---|---|
| Demo (default) | just `npm start` | in this browser (demo data from `src/data/mockData.js`) – nothing to install |
| Connected | create `.env.local` with `REACT_APP_API_URL=http://localhost:8080`, start the backend, then `npm start` | in the PostgreSQL database (Neon) – every computer sees the same data |

When connected, every page reads and saves through the backend: patients, visits (one transaction with
the prescriptions, stock and follow-up), medication stock, intake forms, follow-ups and appointments,
emergencies, room accounts and passwords. After sign-in the app loads everything the user may see and
loads it again every 10 seconds (`src/utils/syncAll.js`); if the database cannot be reached a yellow line says so.

## Run the backend

See [`backend/README.md`](backend/README.md) (Java 21+, a `backend/.env` file with the database settings, then `.\mvnw spring-boot:run`).

Optional AI features: add `GEMINI_API_KEY` (free, no credit card) to `backend/.env` – see [`docs/AI-FEATURES.md`](docs/AI-FEATURES.md).

Database: every table and how they connect – [`docs/DATABASE.md`](docs/DATABASE.md) and the diagram [`docs/database-diagram.drawio`](docs/database-diagram.drawio) (open it in app.diagrams.net). A check-out never deletes anything: the stay is kept in `hotel.guest_stays`.

## Documentation

| Document | What is in it |
|---|---|
| [`docs/SRS.md`](docs/SRS.md) | Requirements (functional per module, non-functional) |
| [`docs/TRACEABILITY.md`](docs/TRACEABILITY.md) | Requirement → feature (pull request) → test case |
| [`docs/QA-REPORT.md`](docs/QA-REPORT.md) | Test cases TC-01 – TC-52 and their results |
| [`docs/INPUT-CHECKS.md`](docs/INPUT-CHECKS.md) | Wrong input: what is refused, the limits and the tests |
| [`docs/diagrams/`](docs/diagrams/) | draw.io diagrams with PNG previews: use case, class, EER, pipeline, data flow and architecture, sequence (booking, emergency, visit, prescription document, patient session), activity (check-in → visit), state (appointment, emergency report, prescription document). [Why each one was made](docs/diagrams/README.md) |
| [`docs/CLINICAL-FEEDBACK-2026-12-26.md`](docs/CLINICAL-FEEDBACK-2026-12-26.md) | Latest round of the doctor's feedback: rules, permissions, data flow, external services, open points |
| [`docs/scrum/`](docs/scrum/) | Sprint records (`SPRINTS.md`) and Scrum meeting minutes |
| [`docs/API.md`](docs/API.md), [`docs/DATABASE.md`](docs/DATABASE.md) | REST endpoints, tables and how they connect |

## Project structure

```
├── public/                 static files (index.html, icons, manifest)
├── src/
│   ├── components/         shared parts (Layout = sidebar + top bar, Icons)
│   ├── data/mockData.js    demo data used by the pages
│   ├── pages/              one folder per page (Login, Dashboard, Patients, …)
│   └── utils/              helpers (auth, medication status) + their tests
└── backend/                Spring Boot REST API
```

## Privacy

Only made-up demo data is used. Never commit real patient data or secrets (`backend/.env` is ignored by git).
