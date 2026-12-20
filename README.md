# Resort Clinic System

A clinical information and analytics system for the small medical clinic inside a hotel/resort
(one doctor and three nurses). It replaces paper-only workflows with electronic patient records, while the
signed paper intake form stays part of the process. Hotel guests can use a patient portal with their room login.

## What it does

| Module | Description |
|---|---|
| Login & roles | Doctor, nurse, hotel reception and hotel guest accounts, each with its own permissions. Five wrong passwords lock a staff account for 15 minutes; seeded accounts must choose their own password at the first sign-in |
| Hotel front desk | The hotel (not the clinic) checks guests in and out at `/hotel`. Every stay is saved, a family can share one room, and a passport number is required (with a reasoned exception) |
| Patient portal | Guests sign in with their room (e.g. `SR-214`), choose their name and enter their **personal PIN**, so family members sharing a room never see each other's data. They book appointments, report emergencies and read their own visit reports, in six languages |
| Dashboard | Today's visits and follow-ups, overdue follow-ups, medication alerts, active emergencies and password/PIN reset requests |
| Patient records | Register patients (age is calculated from the date of birth, passport, patient type), search, visit history, possible duplicate patients for review |
| Clinical encounter | Complaint, history, vital signs, examination, case classification, diagnosis, treatment; prescriptions come from the stock, with an allergy warning and a linked follow-up |
| Medications | One stock with batches and expiry dates (earliest expiry is used first), *Expiring Soon* (6 months) and *Low Stock* alerts, medicine name search (RxNav API) |
| Follow-ups | Today / upcoming / overdue / completed / missed, booking requests from guests (confirm or decline), no double booking, start a visit from a follow-up |
| Emergency alerts | Patients and guests report an emergency with type and location; the nurse reviews it, then the doctor follows it: Acknowledged → On the way → Completed |
| Statistics | Monthly report with printable charts; figures per room and per hotel, a hotel dashboard (counts only, no medical data) and outbreak signals (doctor only) |
| Patient intake form | Mandatory yes/no answers in the guest's language, printable for signing |
| Sila – medical interpreter (AI) | Doctor and guest each speak their own language: speech-to-text, translation with a meaning and number check, and read-aloud. Optional, uses free AI tiers – see [`docs/AI-FEATURES.md`](docs/AI-FEATURES.md) |

**Coming next (Phase 2b, in progress):** guests fill in the health form themselves and paper forms can be scanned,
clinic hours with 30-minute booking slots, emergencies straight to the doctor, medicine label facts and nurse vital
signs, rule-based clinical decision support in the visit, a health-questions chat for guests, and synthetic demo data.

## Team

| Member | Area |
|---|---|
| Hagar | Login & roles, backend setup & authentication, patient portal, dashboard, personal PIN, Sila interpreter, project board |
| Menna | Patients, clinical encounter, hotel front desk & guest stays, decision support |
| Salma | Medications & stock, emergency alerts, medicine labels & nurse vital signs |
| Marvey | Statistics & reports, patient intake form, form scan |
| Ahmed | Follow-ups & booking, clinic hours, GitHub Actions (CI), deployment, health-questions chat, demo data |

Tasks, priorities and deadlines are tracked on our GitHub Project board. Every change goes through
an issue → branch → small commits → pull request → review by a teammate → merge.

## Tech stack

- **Frontend:** React 19, React Router, CSS (in the repository root)
- **Backend:** Java 21, Spring Boot 4, Spring Security + JWT, Spring Data JPA, Flyway (in [`backend/`](backend/README.md))
- **Database:** PostgreSQL (Neon); H2 in-memory for backend tests
- **Tests:** Jest + React Testing Library (frontend), JUnit 5 + MockMvc (backend); both run on every pull request (GitHub Actions)
- **Deployment:** frontend on Vercel, backend on Render – see [`docs/DEPLOYMENT.md`](docs/DEPLOYMENT.md)

## Run the frontend

Requires Node.js 18+.

```bash
npm install
npm start          # http://localhost:3000
npm test           # run the tests
```

| Mode | How | Where the data is |
|---|---|---|
| Demo (default) | just `npm start` | in this browser (made-up demo data) – nothing else to install |
| Connected | create `.env.local` with `REACT_APP_API_URL=http://localhost:8080`, start the backend, then `npm start` | in the PostgreSQL database – every computer sees the same data |

Demo accounts (password `1234`): `doctor`, `nurse`, the hotel room `SR-214`, and the hotel reception `sunrise` at `/hotel`.

## Run the backend

See [`backend/README.md`](backend/README.md): Java 21+, a `backend/.env` file with the database settings, then
`.\mvnw spring-boot:run` (port 8080). For the optional AI features add `GEMINI_API_KEY` to `backend/.env` –
see [`docs/AI-FEATURES.md`](docs/AI-FEATURES.md).

## Documentation

- [`docs/SRS.md`](docs/SRS.md) – requirements (one section per team member in [`docs/srs/`](docs/srs/))
- [`docs/API.md`](docs/API.md) – REST endpoints
- [`docs/diagrams/`](docs/diagrams/) – UML diagrams (use case, sequence, activity, class, ERD, deployment)
- [`docs/AI-FEATURES.md`](docs/AI-FEATURES.md) – the AI features and their settings
- [`docs/DEPLOYMENT.md`](docs/DEPLOYMENT.md) – Vercel + Render

## Project structure

```
├── public/                 static files (index.html, icons, manifest)
├── src/
│   ├── components/         shared parts (Layout = sidebar + top bar, Icons, …)
│   ├── data/               demo data and fixed lists used by the pages
│   ├── pages/              one folder per page (Login, Dashboard, Patients, Hotel, PatientPortal, …)
│   └── utils/              stores, API helpers and their tests
├── backend/                Spring Boot REST API + Flyway migrations
└── docs/                   SRS, API, diagrams, deployment
```

## Privacy

Only made-up demo data is used. Never commit real patient data or secrets – `backend/.env` and `.env.local` are
ignored by git, and API keys are set only on the server (never in React).
