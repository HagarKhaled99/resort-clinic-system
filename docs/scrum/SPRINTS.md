# GuestCare – Sprint records

Team: Hagar (Scrum lead, board owner), Menna, Salma, Marvey, Ahmed.
Board: GitHub Projects "Resort Clinic System" · milestones = sprints · every task is a GitHub issue · every change is a
pull request that closes its issue, passes CI and is approved by a teammate before it is merged.

The dates below come from the GitHub history (issues, pull requests and milestones).

| Sprint | Milestone | Dates | Issues | Pull requests |
|---|---|---|---|---|
| 0 | – (first prototype) | 22 – 23 Oct 2026 | – | #1 – #5 |
| 1 | Phase 1 – Working demo & GitHub workflow | 27 Nov – 30 Nov 2026 (evaluation 28 Nov – 3 Dec) | #7 – #45 | #6, #26 – #43 |
| 2 | Phase 2 – Full system, backend & TA feedback | 1 Dec – 11 Dec 2026 planned, merged 18 – 20 Dec | #46 – #59 | #77 – #94 |
| 3 | Phase 2b – New features after Phase 2 | 17 Dec 2026 – (open) | #60 – #76 | #95 – … |

---

## Sprint 0 – First prototype (22–23 October 2026)

**Goal.** One screen per member, so that the whole clinic workflow can be shown once.

| Member | Planned | Done |
|---|---|---|
| Hagar | Login and dashboard | #1 |
| Menna | Patients and clinical encounter | #2, #3 (specialty-based classification) |
| Salma | Medications and emergency pages | #4 |
| Marvey | Statistics and patient form | #5 |
| Ahmed | – (no pull request in this sprint; CI and follow-ups in Sprint 1) | – |

**Difficulties.** No shared plan yet: each page kept its own mock data, and there were no issues, board or tests.
**What changed after it.** We set up the board, labels, milestones and a pull-request rule before Sprint 1 (#7).

---

## Sprint 1 – Phase 1: working demo and GitHub workflow (27–30 November 2026)

**Goal.** A working React demo of every module, the GitHub workflow (board, issues, reviews, CI), and a first backend.

| Member | Planned (issues) | Done (pull requests) |
|---|---|---|
| Hagar | Board, milestone, labels #7 · role-based access #11 · dashboard expiry warning 6 months #13 · login tests #14 · backend setup #30 · backend login with JWT #32 · clean-up #35 · log out when the browser closes #37 · overdue follow-ups on the dashboard #12 | #27, #28, #29, #31, #34, #36, #38 |
| Menna | Classification bug #15 · vital signs #16 · dropdowns #17 · edit patients #18 | #40, #42 |
| Salma | Expiry bug #19 · minimum stock and batch #20 · RxNav search #21 · emergency statuses #22 | #6, #26, #33, #39 |
| Marvey | Printable intake form in 6 languages #23 · enter paper answers #24 · statistics by nationality #25 | #41 |
| Ahmed | App.test.js bug #8 · GitHub Actions #9 · Follow-Ups page #10 | #43 |

**Done.** 27 issues closed; all pull requests merged by 28 November except #12, #24, #25 (finished in Sprint 2).
A Spring Boot 4 backend with a PostgreSQL database (Neon), Flyway and a JWT login was added (#31, #34).

**Difficulties and how we solved them.**
- The default CRA test failed with React Router v7 under Jest (#8) → fixed by Ahmed together with the CI workflow.
- Several screens did not follow the specification (expiry warning 30 days or 2 months instead of 6 months, a
  separate classification list in the encounter) → logged as bug issues (#13, #15, #19) and fixed with tests.
- start.spring.io no longer offers Spring Boot 3 → we used Spring Boot 4 with Java 21.
- Follow-ups were kept twice (in the encounter and on the Follow-Ups page) → issues #44, #45 for one shared store.

**Changes for the next sprint.** The TA's Phase 1 feedback (9 comments, see [SRS §5](../SRS.md)) became part of the
Sprint 2 plan; the data had to come from the backend instead of each page.

---

## Sprint 2 – Phase 2: full system, backend and TA feedback (1–20 December 2026)

**Planning meeting.** 1 December 2026, minutes in [2026-12-01.md](2026-12-01.md).

**Goal.** Security and the backend first (patient role, login through the API, role checks), then the TA feedback,
the shared data stores, CI for the backend, deployment, and each member's SRS section and UML diagrams.

| Member | Planned (issues) | Done (pull requests) |
|---|---|---|
| Hagar | Patient role + login through the API #46 · room-based guest login #59 · SRS + UML #54 | #77, #78, #91 |
| Menna | Age from date of birth + shared stores #50 · room check-in/out on the record #52 · prescriptions linked to stock and follow-ups #45 · SRS + UML #55 | #87, #90, #93, #94 |
| Salma | Medication inventory with FEFO and stock movements #48 · emergency reports from patients and guests #49 · SRS #56 | #82, #84, #85 |
| Marvey | Mandatory intake answers and print #24 · monthly report and charts #25 · SRS + UML #57 | #83, #89, #92 |
| Ahmed | Backend tests in CI #47 · shared follow-up store #44 · booking requests and Start visit #51 · deployment #53 · SRS + UML #58 | #79, #80, #81, #86, #88 |

**Done.** All 16 Phase 2 issues closed; 18 pull requests merged (#77 – #94). The milestone was closed on
20 December 2026.

**Difficulties and how we solved them.**
- The planned end date (11 December) was too early: the backend, the shared stores and the TA feedback depended on
  each other. We built and tested the whole feature set first, then split it into one package per member and
  merged it in a fixed order (MERGE-ORDER.md) so that each pull request still built and passed CI.
- Shared files (API client, stores, menu) were touched by several members → one owner per shared file and a merge order.
- WhatsApp removed the underscores from Flyway file names such as `V21__…sql` when commands were sent → commands
  are sent as a code block or a .txt file, and files are added with a wildcard.
- Merges were blocked by unresolved review conversations → the reviewer clicks "Resolve conversation" after the fix.

**Changes for the next sprint.** Clinical feedback from the clinic (December 2026) added a hotel front desk role, a
personal PIN inside the shared room login, emergencies straight to the doctor, and clinic hours for one doctor
(see [CLINICAL-FEEDBACK-2026-12.md](../CLINICAL-FEEDBACK-2026-12.md)). These became Sprint 3.

---

## Sprint 3 – Phase 2b: new features after Phase 2 (17 December 2026 – open)

**Coordination meeting.** 20 December 2026 (online, team group chat), minutes in [2026-12-20.md](2026-12-20.md).

**Goal.** The features from the clinical feedback, then the final documentation and deployment.

| Order | Member | Planned (issue) | Status (21 Dec 2026) |
|---|---|---|---|
| 1 | Hagar | Sila, the medical interpreter #60 | merged #95 |
| 2 | Menna | Hotel front desk, guest stays, families, passports #61 | merged #96 |
| 3 | Hagar | Personal PIN in the room login, lockout #62 | merged #97 |
| 4 | Marvey | Statistics per room and hotel, outbreak signals #63 | merged #98 |
| 5 | Marvey | Guests fill in the health form, scan, translation #64 | merged #99 |
| 6 | Ahmed | Clinic hours and 30-minute slots #65 | merged #100 |
| 7 | Salma | Emergencies straight to the doctor #66 | merged #102 |
| 8 | Salma | Medicine label facts, nurse vital signs #67 | merged #103 |
| 9 | Menna | Rule-based decision support (doctor only) #68 | to do |
| 10 | Ahmed | Health-questions chat with sources #69 | to do |
| 11 | Ahmed | Demo data, safe database errors #70 | to do |
| 12 | Hagar | Final login, dashboard schedule and menu #71 | to do |
| 13 | all | Documentation: README, API, SRS sections, diagrams, QA report, deployment guide #72 – #76 | to do |

**Difficulties so far and how we solved them.**
- The TA asked for one idea per commit; some early pull requests (#84, #85, #99) had one or a few large commits →
  every remaining pull request comes with a list of small commits, one feature step each.
- Some members started Phase 2b tasks while Phase 2 was still open → a warning was added to issues #60 – #76:
  Phase 2b starts only after every Phase 2 pull request is merged.
- The deploy workflow skips because the deployment secrets are not set yet → the owner adds them in GitHub
  Secrets, Render and Vercel at the end of the sprint (never in the code).

**Next.** Finish #68 – #76 in the order above, check that `main` contains the complete project, deploy, close the
milestone.
