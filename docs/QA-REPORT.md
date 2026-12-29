# GuestCare – QA Report

- [Round of 29 December 2026](#round-of-29-december-2026-wrong-input-and-last-feedback): the newest numbers
- [Round of 26 December 2026](#round-of-26-december-2026-doctors-feedback): the doctor's second feedback, branch `feature/doctor-feedback`
- [Round of 17 December 2026](#final-qa-report-17-december-2026): the earlier version. Where hotel, PIN or prescriptions differ, the newer round is right.

# Round of 29 December 2026 (wrong input and last feedback)

Made-up patients only. State of the code: `main` with pull requests #126 and #127.

## Automated tests

| Check | Result |
|---|---|
| Backend, full suite (JUnit, H2) | **448 of 448 passed** (58 classes) |
| Frontend, full suite (Jest) | **457 of 457 passed** (62 suites) |
| Strict production build (`CI=true`) | **compiles** |
| GitHub checks of #127 (frontend, backend, image builds and starts) | **all green** |

## What is new and how it was checked

| Feature | Automated | Browser |
|---|---|---|
| Wrong input refused: birth year 1700, departure 2199, follow-up 2199, temperature 386 | yes | yes, these four (demo mode) |
| Refusal form, cancel an appointment | yes | yes (demo mode) |
| Hotel statistics without appointments | yes | yes (demo mode) |
| New registration fields appear on the intake form | yes | yes (demo mode) |
| PIN help by the nurse | yes | yes, local copy |
| PIN once for a guest who is alone | yes | – |
| Medical report, doctor only | yes | – |
| Hide and restore a patient added by mistake | yes | – |

## Limits of this round

- Not tested on the live site, on real phones or with a screen reader.
- The medical report and hiding a record were not clicked through in a browser with a server.
- The limits for wrong input catch typing mistakes. They are not clinical thresholds.
- No decision-support rule is approved by a physician yet.

# Round of 26 December 2026 (doctor's feedback)

Made-up patients only. Nothing was committed, pushed or deployed, and the shared Neon database was not touched.

## Automated tests

| Check | Result |
|---|---|
| Backend, full suite (JUnit, H2) | **302 of 302 passed** (54 classes) |
| Frontend, full suite (Jest) | **361 of 361 passed** (56 suites) |
| Strict production build (`CI=true`) | **compiles** |

Before the change: backend 274, frontend 332. Twenty-four backend tests of the old room and hotel-statistics code were replaced, because that behaviour was removed on purpose.

## Database upgrade (PostgreSQL 17, local copy)

| Check | Result |
|---|---|
| Database built from `main` with demo data, then upgraded | The new migrations ran and the app started. Counts before and after are the same: 22 patients, 26 visits, 31 prescriptions, 13 follow-ups, 9 intake forms, 4 emergencies, 39 hotel stays, 35 users, stock 1210 |
| Empty database | All migrations ran and the app started |

## Checked by hand in the browser

Production build in headless Chrome against the local PostgreSQL backend.

| # | Area of the specification | Automated | Browser | Status |
|---|---|---|---|---|
| 1 | Several complaints, diagnoses, treatments | yes | saved and shown again | PASS |
| 2 | "Other" values, no duplicates | yes | other spelling gave no second entry | PASS |
| 3 | Clinic and outside medicines | yes | ibuprofen (outside) and paracetamol (clinic) in one visit | PASS |
| 4 | Typed medicine names | yes | "Amoxicillin 500 mg" typed | PASS |
| 5 | Allergy conflict with a typed medicine | yes | penicillin allergy: critical warning beside the medicine and in the panel | PASS |
| 6 | Unknown medicine, incomplete check | yes | – | PASS (automated) |
| 7 | Safety check updates by itself | yes | after adding and removing a medicine | PASS |
| 8 | Suspected diagnoses, approved investigations | yes | ankle injury: fracture and X-ray suggested with reason, marked "not approved" | PASS |
| 8a | New rules, doctor's own words (Arabic, spelling), emergencies first | yes | "صداع وتيبس في الرقبة، flank pain and vomitting" with fever: meningitis first, then kidney infection with urine culture; one test requested; 390 px without overflow | PASS |
| 8b | Product labels of outside medicines (openFDA) | yes, without internet | live request to the local app: sildenafil + nitroglycerin, sertraline + warfarin, isotretinoin in pregnancy; warnings with the quoted sentence | PASS (API, not clicked in the browser) |
| 9 | Prescription: issue, print, download, send, history | yes | issued, PDF viewed, sent twice = one document, opened in the portal. The printer dialog and a corrected revision were not clicked through | PARTIAL |
| 10 | Stock, no double deduction | yes | 230 → 224 for 6 tablets, unchanged after issuing and sending twice | PASS |
| 11 | Hotel and clinic separated | yes | hotel account: 8 clinic addresses gave 403 | PASS for pages, API and code; see limits for the database user |
| 12 | Only name and room number | yes | nurse's room search shows name and room only | PASS |
| 13 | Unauthorised access | yes | patient login without PIN refused; patient and nurse refused on doctor and hotel addresses | PASS |
| 14 | Portal identity and privacy | yes | verification code + new PIN, PIN login, registration | PASS, but no real e-mail was sent |
| 15 | Emergency position, written place | yes | position, map, address, confirm, send; doctor and nurse see it. Refused permission: automated only | PASS |
| 16 | Medical Updates | yes | real entries loaded from the sources; a source that fails: automated only | PASS |
| 17 | Layouts | – | 10 staff pages and the portal at 390 px: no sideways scrolling. No real phone, no tablet size | PARTIAL |

## Found and fixed in this round

- The prescription was cut off at the right edge on a phone. It now uses one column there; the A4 PDF is unchanged.
- "Forgot password" said that a code was sent even when the mail service had refused the e-mail. It now says that the e-mail could not be sent.
- PubMed articles with a future print date were shown first; the date of entry is used now.
- The medicine search listed packs before simple medicines.
- The login page still promised statistics about the clinic to the hotels.

## Limits

- **E-mail:** the test server has no Brevo key. Sending was tested with a stand-in, and the refused case also in the browser. A real e-mail must be tested on the live site after the Brevo setting is changed ([DEPLOYMENT.md](DEPLOYMENT.md)).
- **Database user:** one user for both schemas ([DATABASE.md](DATABASE.md)).
- **Clinical rules:** none is approved by a physician. They run only in the demo.
- **Medicines outside the stock** always need the doctor's own review.
- **Not checked:** real phones, screen readers, Arabic text in the PDF.

# Final QA Report (17 December 2026)

Environment: separate local backend (H2 file database, synthetic demo data, `DSS_DEMO_MODE=true`) on port 8081
and the production build of the frontend in headless Chrome 159. No real patient data, no real SMS, nothing
committed, pushed or published.

**How each test was run**
- **API**: end-to-end test script against the running backend.
- **Browser**: the real user interface, driven in headless Chrome through the DevTools protocol (screen sizes emulated).
- **Unit**: JUnit (backend) or Jest (frontend) tests.
- **Inspection**: reading the code and files.

## Totals

| Status | Count | Test cases |
|---|---|---|
| Passed | 47 | all others |
| Partially tested | 5 | TC-16, 21, 26, 27, 45 |
| Failed | 0 | – |
| Blocked | 0 | – |
| Not tested | 0 | – |

Automated suites (final run, 18 December): backend **254/254**, frontend **333/333** (51 suites), production build **compiles** (220 KB JS gzip).

## Results

| TC | Result | How tested | Evidence / note |
|---|---|---|---|
| 01–03, 05–09, 11–14, 17–20, 22–24 | PASS | API | Room login, profiles, check-in and check-out, PIN setup, privacy between guests, resets, bookings, emergencies, walk-ins (detailed in the earlier run) |
| 04 | PASS | API + unit | A returning guest is linked to the old record. **Fixed:** a namesake with a different passport can now check in while the other person is in the hotel (200); the same passport, or a namesake without a passport, is still refused (409) |
| 10 | PASS | API | 5 wrong PINs give 429; the lock is still active after a backend restart (re-checked within the 15-minute window) |
| 15 | PASS | API + unit | Staff lock after 5 wrong passwords; still active after a restart |
| 16 | PARTIAL | API + browser | Intake in 6 languages is saved to the right patient. The Arabic login and portal were checked in the browser (RTL, no overflow); the Arabic intake **form screen** was not viewed |
| 21 | PARTIAL | API | Answers from the local, sourced knowledge base in English and German; the Gemini path was not run (no key in this environment) |
| 25 | PASS | Browser + unit | The doctor's visit form opens with the right patient, room, language and allergy (Penicillin). The optional nurse vital-signs step was clicked through in the final smoke test (steps 5–6 below); also JUnit `NurseVitalSignsTests`, Jest `EncounterNurse.test.js` |
| 26 | PARTIAL | Browser + API | The visit opens with the correct patient, allergies and history; completing the appointment when a visit is saved was checked through the API. Starting a visit *from the appointment screen* was not clicked through |
| 27 | PARTIAL | Unit + browser | Classification → diagnosis options and conditional fields (pregnancy for women, ACVPU, oxygen) were used in the browser; required-field validation is covered by unit tests only |
| 28 | PASS | Browser + unit | The Sila side panel inside the visit was opened in the browser at 1366, 1024, 768 and 412 px: all controls visible, no horizontal scroll, only the conversation scrolls. Minimise and Close keep the form values; End conversation clears the messages. Also Jest |
| 29–31, 35, 36, 38–44 | PASS | API (+ unit) | Stock, first-expiry-first-out, visit reports, medicine alerts, acknowledgement before saving, rule approval |
| 32 | PASS | API | NEWS2 matches the RCP chart at 6 boundary sets |
| 33 | PASS | Browser | Checked automatically when the form opens (1 request, no click needed); 5 vital signs typed quickly gave **1** debounced request; no JavaScript errors |
| 34 | PASS | Browser | Pregnancy "not recorded" warning: entering "Not pregnant" clears the warning and its field highlight live. Missing oxygen and ACVPU are flagged, and NEWS2 shows "incomplete" until both are entered, then "Complete". Vital signs kept, no reload |
| 37 | PASS | Browser | Counts in the header (critical / warnings / info / NEWS2). With the panel collapsed, an edit still triggers a new check and "1 critical" stays visible. 6 expandable "Details" (rule ID, version, source). Recheck sends a request. Affected fields highlighted |
| 45 | PARTIAL | API + unit | Synthetic Gastrointestinal cases in 3 rooms of one hotel: **SUR-06** (possible common exposure, 3 rooms in 72 h) and **SUR-08** (household cluster) fired. 5 visits counted as 4 episodes (a repeat visit is one episode); a household is shown separately from a hotel-wide pattern; experimental threshold and checklist shown; signal not raised again (SUR-09). **SUR-05** (hotel cluster versus baseline) needs ≥ 4 weeks of history, which the demo data lacks; it is covered by unit tests only |
| 46 | PASS | API + unit | Insufficient history gives a note and no baseline comparison; never "confirmed outbreak"; zero baseline and occupancy changes are covered by unit tests |
| 47 | PASS | Browser | Statistics printed through Chrome's print engine (print CSS). Title and all 4 figures match the screen for this month and for the previous month after changing the filter; the controls are hidden in print |
| 48 | PASS (emulated) | Browser | 8 staff pages × 4 sizes (1366, 768, 412, 375 px): no horizontal overflow. The mobile menu opens and navigates. The decision-support dialog fits a 375 px screen. Arabic portal: no overflow at 375, 768 and 1366 px |
| 49–51 | PASS | API | Validation messages, persistence after a restart, 8 role restrictions |
| 52 | PASS | Inspection | No `console.log` or `debugger`, no TODO/FIXME, no `System.out`/`printStackTrace`; every non-test source file is used; secrets, `build/` and `.env.local` are git-ignored. Two findings are listed under limitations |

## Fixed in this round
- **Duplicate-guest check at check-in** (`RoomGuestService`, since replaced): same name and birth date now count as the same person only when at least one of them has no passport. Two different verified passports mean two people. Test: `PassportTests.namesakesWithDifferentPassportsCanStayAtTheSameTime`.

Fixed earlier (still verified): staff login lockout (V33), demo allergy status (V911), double-submit guard (V32),
the automatic decision-support check before saving, and the Sila side panel.

## Role separation (instructor feedback, 17 December)
- **Nurse:** may record objective vital signs before the visit (optional), report an emergency, manage appointments and stock, and verify intake forms. The nurse sees no decision support, scores or interpretation hints, and cannot save visits, correct a saved visit's vital signs, see or approve decision-support rules, or advance or decline emergencies.
- **Doctor:** sees the nurse's measurement in the visit form ("Measured by … – review and correct them"); saving the visit confirms it. The doctor can choose "Don't use" or start a visit without any nurse measurement.
- **Checked by:** backend `NurseVitalSignsTests` (3 tests: nurse-only recording, no interpretation in the answer, the link and confirmation, 403 for the nurse on 9 doctor-only actions) and frontend `EncounterNurse.test.js` (4 tests).

## Final end-to-end smoke test (17 December)
One guest's whole stay on a **new, empty** synthetic demo database (H2 file, `DSS_DEMO_MODE=true`, port 8081),
with the production build in headless Chrome. Script result: **11 of 11 steps passed**, no JavaScript errors.

| Step | How tested | Result |
|---|---|---|
| 1 Hotel check-in | API | 200; one-time PIN setup code returned; no clinic record until the guest uses the room login; no SMS sent (no Twilio) |
| 2 Guest login and PIN | API | Room login links the guest to one patient record; PIN set and used; visit reports without the PIN → 403 |
| 3 Intake form | API | Submitted (201) and verified by the nurse (200); allergy "Penicillin (rash)" stored as DOCUMENTED |
| 4 Appointment | API | Guest books a free clinic slot (201); nurse confirms (200); guest sees it as UPCOMING |
| 5 Nurse vital signs | Browser | Nurse saves the measurements; confirmation shown; no scores, hints, decision support or "Save visit" on the nurse screen; 0 decision-support requests |
| 6 Doctor reviews | Browser | Visit form shows "Measured by Nurse … before the visit" with all values filled in; decision support ran automatically (1 warning, 2 info, NEWS2 2) |
| 7a Decision support | API | Amoxicillin/clavulanic acid → MED-02 CRITICAL (penicillin allergy, pending approval); the nurse calling decision support → 403 |
| 7b Prescription and stock | API | Visit saved (201) with paracetamol × 6: stock 230 → 224, one stock movement |
| 7c Data links | API | Appointment → COMPLETED and linked to the visit; planned follow-up linked; nurse measurement confirmed (no open measurements left) |
| 8 Visit report and follow-up | API | Guest sees the confirmed diagnosis, 1 medicine and the planned follow-up; no internal notes, examination, vital signs or rule data; the follow-up is UPCOMING in the guest's bookings; hotel reading visits → 403 |
| 9 Check-out | API | 200; the old room login → 401; the visit and both follow-ups are kept for the clinic |

**Fixed during this test:** when a visit was started from an appointment, the guest's visit report could show that
appointment (already completed) as the follow-up instead of the follow-up the doctor planned
([EncounterController.java](../backend/src/main/java/com/resortclinic/backend/encounter/EncounterController.java)).
The report now uses only the follow-up planned in the visit. Regression check added to
`RoomIdentityTests.visitReportsShowTheConfirmedDiagnosisMedicinesInstructionsAndFollowUpOnlyWithThePin`.

## Decision-support presentation (17 December, after the smoke test)
Presentation only: the rules, severities, approval status and the acknowledgement check before saving are unchanged.
- Missing information (NEWS2 measurements, pregnancy or allergy status, incomplete medicine checks: CDS-08, CDS-11, CDS-13,
  MED-11 … MED-14) is shown once, in one neutral "Assessment incomplete – missing information" card. It is no longer
  counted or coloured as a clinical warning, and the header shows "N incomplete" instead (wording from the final refinement below).
- An incomplete NEWS2 is never shown as a plain number: the header says "NEWS2 incomplete", or "NEWS2 ≥ N (partial)"
  when the values entered already score points. The partial score and its parts are under "Partial score and details".
- Each warning card shows a severity label, the problem, the triggering patient data ("Based on"), the suggested review
  and an expandable reference (rule, source, evidence, approval status).
- Saving: when only missing information is open, the dialog reads "Save with an incomplete assessment?" and needs no reason.
  The items are still acknowledged and logged as before. Critical warnings still need a reason.
- Checked by: Jest (`DssPanel.test.js`, 2 new tests; `EncounterDss.test.js`; 29/29 visit tests). One look in the browser
  on the demo database (pulse 135, temperature 41.2: 3 warnings with their values, 2 missing items, "NEWS2 ≥ 5
  (partial)"). The dialog was checked by unit tests only.

## Final DSS and Sila refinement (17 December)
**Why "No clinical warnings" appeared with a penicillin allergy:** the medicine check ran only for medicines already
*added* to the prescription, not for the medicine chosen in the picker. The older name check under the picker cannot
link "amoxicillin" to "penicillin". The backend rule (MED-02, from the product label) was correct; the screen simply never asked.
Two related cases were shown too optimistically: a medicine without a stored label (e.g. "Amoxicillin 500mg" in the
offline sample data) can only give "check not complete", and outside demo mode pending rules are withheld.
- The chosen medicine is now checked as soon as it is selected, before Add. Changing, adding or removing a medicine
  rechecks automatically; resolved warnings disappear without a reload.
- A medicine check that could not be completed is shown under "Incomplete assessment". If there is a documented allergy,
  it says so and asks the doctor to check it ("No product label … Documented allergy: X – check it yourself").
- "No clinical warnings" is shown only when there is nothing critical/warning, no incomplete medicine check and no
  withheld rule. Outside demo mode the header shows "N rule(s) not applied – pending approval".
- Four separate levels: Critical/High and Warning (always open), Incomplete assessment, Info (collapsed). Expandable
  parts show ▸/▾. Each warning card shows "Based on" (e.g. "Selected (not added yet): … · Recorded allergy: …").
  The panel opens by itself when a new critical or warning alert appears.
- Before saving, the dialog lists the open warnings and incomplete checks; the doctor goes back or acknowledges
  (a reason is required for critical). Missing vital signs never block saving.
- Sila panel: fixed width and layout (no cut-off controls, no horizontal or nested scrolling, controls stacked on narrow
  screens, compact safety notice, clear Minimise / Close / End conversation).

No rules, sources, approval status or backend code were changed.

Checked by:
- Browser, demo database, patient with "Penicillin (rash)": selecting amoxicillin/clavulanic acid showed **1 critical**
  at once, a warning under the picker and in the panel. Clearing the choice removed it. With the panel collapsed,
  selecting it again reopened the panel. Add → still critical; Remove → back to "No clinical warnings". No JavaScript errors.
- Sila in the browser at 4 widths (see TC-28); translations used synthetic text only.
- Jest: 330/330 (new tests: selected medicine sent to the check, incomplete medicine check with an allergy, dialog with
  only missing information, chosen-then-cleared medicine). Strict production build (`CI=true`) compiles.

## Navigation and saving fixes (17 December, evening)

- **Rules page out of the menu:** "Decision-support rules" is no longer in the doctor's sidebar. The page (`/dss-rules`,
  doctor only) is unchanged and opens from the link **View Clinical Rules & References** in the decision-support panel of
  a visit, in a new tab, so the unsaved visit stays open. No rule, reference, approval control or permission was changed.
- **A chosen medicine is never dropped silently:** a medicine chosen in the picker but not added showed in the
  decision-support panel and looked prescribed, but saving left it out (found in a manual test: the visit had no medicine
  and the stock did not change). Now the form says "Not prescribed yet – press Add medicine", and **Save visit** stops with
  a message until the medicine is added or the choice is cleared.
- The demo note under the login form was removed (on request).

Checked by: browser (doctor menu without the rules link; the panel link opens `/dss-rules` signed in, 39 rules, while the
visit tab stays on `/encounter`; no JavaScript errors) and Jest: new tests for the menu, the panel link, the blocked save
and an added medicine that is sent with the visit after "Save anyway".

## Remaining limitations
- **Medicines without a stored label** can be checked only by name against the allergy list, not by drug class or contraindication. The screen says the check is not complete and asks the doctor to check it.
- **Clinical rules:** no rule is approved by a physician. Pending rules run only in the demo, and NICE-based rules stay disabled (sources blocked).
- **External services:** SMS (Twilio), the Gemini chatbot and Azure translation need their keys. Without them, codes are shown at the desk and the chatbot answers from its local knowledge base.
- **Local H2 database:** once, PIN and login locks committed a few seconds before a forced process kill were lost. A clean stop and a repeat test kept them. This affects only the local H2 demo database; the production database (PostgreSQL) commits durably.
- **Duplicate files:** `docs/guestcare_sub/` (untracked) contains two `.drawio` files that are byte-identical to files in `docs/diagrams/`. They were not deleted, because the folder looks like submission material.
- **Not checked:** real phones (only emulated screen sizes), and screen readers.

## How to run
Backend (PowerShell, in `backend`):
```
$env:FLYWAY_LOCATIONS="classpath:db/migration,classpath:db/demo"; $env:DSS_DEMO_MODE="true"; .\mvnw spring-boot:run
```
Frontend (in the project folder): `npm install`, then `npm start`, then open http://localhost:3000.

Tests:
- Backend: `.\mvnw test`
- Frontend: `npx react-scripts test --watchAll=false`
