# GuestCare – Traceability matrix (requirement → feature → test)

Each functional requirement from the [SRS](SRS.md) is traced to the feature that implements it (the GitHub pull
request), to the manual QA test cases in the [QA report](QA-REPORT.md) (TC-01 … TC-52), and to the automated tests
that check it. The QA results are from the final QA run of 17–18 December 2026 on the complete project:
**47 PASS, 5 PARTIAL** (TC-16, 21, 26, 27, 45), none failed. A requirement with "–" in the QA column is covered
by automated tests only.

Later rounds: sections 7 and 8. The last full run of the automated tests is in the [QA report](QA-REPORT.md).

Legend: *PR* = pull request on GitHub (`#` + number).

## 1. Authentication, roles, dashboard, patient portal (Hagar)

| Requirement | Feature / PR | QA test cases | Automated tests |
|---|---|---|---|
| FR-AUTH-1 Log in by role | Backend login + JWT #34, patient role #77 | TC-51 | `AuthControllerTests`, `Login.test.js`, `auth.test.js` |
| FR-AUTH-2 Wrong password / wrong tab refused | #34, #77, staff lockout #97 | TC-15 | `AuthControllerTests`, `LoginLockoutTests` |
| FR-AUTH-3 Room account per hotel room | Room login #91, hotel check-in #96 | TC-01, TC-07 | `PatientAccountTests`, `PortalRegistrationTests` |
| FR-AUTH-6 Records belong to the patient, not the room | #91, check-out #94 | TC-05, TC-09 | `PatientAccountTests`, `StayTests` |
| FR-AUTH-4 Pages by role | Role-based access #27, #77 | TC-51 | `App.test.js`, `Layout.test.js` |
| FR-AUTH-5 Session ends when the browser closes | #38 | – | `auth.test.js` |
| FR-AUTH-7 Change password | #91 | TC-11 | `PasswordTests`, `password.test.js` |
| FR-AUTH-8 / FR-AUTH-10 Forgot password | #91, reset by reception #97 | TC-11, TC-12, TC-13 | `PasswordTests`, `PasswordResetRequests.test.js`, `EmailReset.test.js` (e-mail code #114) |
| FR-AUTH-9 New login page and languages | Final login #107 | TC-48 | `Login.test.js` |
| FR-UI-1 Design-system theme | #91, #107 | TC-48 | `Layout.test.js` |
| FR-DASH-1 / FR-DASH-2 Dashboard from shared data | Dashboard #28, #91 | TC-44 | `DashboardControllerTests`, `Dashboard.test.js`, `schedule.test.js` |
| FR-DASH-3 Requests waiting for the nurse | #91 | TC-22 | `Dashboard.test.js` |
| FR-DASH-4 Emergency banner | #91, emergencies to the doctor #102 | TC-20 | `Layout.test.js`, `EmergencyTracker.test.js` |
| FR-DASH-5 Staff password requests | #91 | TC-11 | `PasswordResetRequests.test.js` |
| FR-PORTAL-1 Book a free slot | #91, clinic hours #100 | TC-18, TC-23 | `FollowUpControllerTests`, `ClinicHoursTests`, `PatientPortal.test.js` |
| FR-PORTAL-2 / FR-PORTAL-4 Report an emergency | #85, #102 | TC-20 | `EmergencyControllerTests`, `Emergency.test.js` |
| FR-PORTAL-3 Only own appointments | #91, personal PIN #97 | TC-09, TC-19 | `PortalIdentityTests`, `IdentityGate.test.js` |
| FR-PORTAL-5 / FR-PORTAL-6 Phone-style portal, languages | #91 | TC-48 | `PatientPortal.test.js` |
| FR-PORTAL-7 Guest accounts belong to the hotel | Hotel front desk #96 | TC-01, TC-05 | `HotelConnectionTests`, `HotelFrontDesk.test.js` |

## 2. Patients and clinical encounter (Menna)

| Requirement | Feature / PR | QA test cases | Automated tests |
|---|---|---|---|
| FR-PAT-1 / FR-PAT-3 Register and edit patients | Edit patients #42, #87 | TC-24, TC-49 | `PatientControllerTests`, `Patients.test.js` |
| FR-PAT-2 Age from date of birth | #87 | – | `age.test.js` |
| FR-PAT-4 Search patients | #42 | – | `Patients.test.js` |
| FR-PAT-5 Profile with allergies and history | #87, #90 | TC-25, TC-30 | `PatientControllerTests`, `MyPrescriptions.test.js` |
| FR-PAT-6 Next step after saving: intake form | #89 | TC-16 | `PatientIntakeForm.test.js` |
| FR-ENC-1 / FR-ENC-2 Record a visit, required fields | Encounter form #40, #90 | TC-27 | `EncounterControllerTests`, `Encounter.test.js` |
| FR-ENC-3 Only medicines in stock | Prescriptions linked to stock #90 | TC-40 | `Encounter.test.js` |
| FR-ENC-4 Prescribing takes stock out (FEFO) | #90, #84 | TC-40, TC-41 | `EncounterControllerTests`, `MedicationControllerTests` |
| FR-ENC-5 Prescription larger than the stock blocked | #90 | TC-42 | `MedicationControllerTests` |
| FR-ENC-6 Allergy warning | #90, decision support #104 | TC-35 | `MedicationSafetyTests`, `EncounterDss.test.js` |
| FR-ENC-7 Follow-up from the visit | #90, follow-up store #80 | TC-29, TC-31 | `followUpStore.test.js`, `FollowUpControllerTests` |
| FR-ENC-8 One transaction (all or nothing) | #90 | TC-43 | `EncounterControllerTests` |
| FR-ENC-9 Collapsible sections | #90 | TC-27 | `Encounter.test.js` |

## 3. Medications and emergencies (Salma)

| Requirement | Feature / PR | QA test cases | Automated tests |
|---|---|---|---|
| FR-MED-1 Add stock (RxNav suggestions) | RxNav search #33, inventory #84 | TC-40 | `MedicationControllerTests`, `Medications.test.js`, `medicineApi.test.js` |
| FR-MED-2 Type and batch check boxes | Batch details #26, #84 | – | `Medications.test.js` |
| FR-MED-3 Batch status (6 months) | Expiry fix #6, #84 | TC-42 | `medicationStatus.test.js` |
| FR-MED-4 FEFO dispensing, never below zero | #84 | TC-41, TC-42 | `MedicationControllerTests`, `medicationStore.test.js` |
| FR-MED-5 Stock movements | #84 | TC-43 | `MedicationControllerTests` |
| FR-MED-6 / FR-MED-7 Filter; one shared inventory | #84 | – | `Medications.test.js`, `medicationStore.test.js` |
| Active ingredients and label facts (Phase 2b) | #103 | TC-36 | `MedicationControllerTests` |
| FR-EM-1 / FR-EM-2 Report an emergency | Emergency workflow #39, #85 | TC-20 | `EmergencyControllerTests`, `Emergency.test.js` |
| FR-EM-6 / FR-EM-7 Straight to the doctor, advice shown | #102 | TC-20 | `EmergencyControllerTests`, `EmergencyTracker.test.js` |
| FR-EM-8 Photo of the incident | #85 | TC-20 | `Emergency.test.js` |
| FR-EM-3 / FR-EM-5 Status flow, never deleted | #39, #85 | TC-20, TC-51 | `EmergencyControllerTests` |
| FR-EM-4 / FR-EM-9 Banner and alarm | #85, #102 | TC-20 | `Layout.test.js`, `emergencyStorage.test.js` |

## 4. Intake form and statistics (Marvey)

| Requirement | Feature / PR | QA test cases | Automated tests |
|---|---|---|---|
| FR-INT-1 Six languages, 31 questions | Multilingual intake #41 | TC-16 (PARTIAL) | `intakeTranslations.test.js`, `IntakeTranslationTests` |
| FR-INT-2 / FR-INT-4 Mandatory answers, entry mode | #89 | TC-16, TC-49 | `PatientIntakeForm.test.js`, `IntakeAnswers.test.js` |
| FR-INT-3 / FR-INT-5 / FR-PRINT-1 Professional print, no hotel name | #89 | TC-47 | `PatientIntakeForm.test.js` |
| FR-INT-6 / FR-INT-7 Answers update the record, warnings | #89 | TC-17 | `IntakeFormControllerTests`, `intakeApi.test.js` |
| FR-INT-8 Form for one patient | #89 | TC-16 | `PatientIntakeForm.test.js` |
| Guest fills the form, scan, translation (Phase 2b) | #99 | TC-16, TC-17 | `IntakeScan.test.js`, `intakeSelfStore.test.js`, `AiControllerTests` |
| FR-STAT-1 / FR-STAT-2 Monthly numbers from saved data | Monthly report #92 | TC-44 | `StatisticsControllerTests`, `statisticsStore.test.js` |
| FR-STAT-3 / FR-STAT-4 Charts that print | #92 | TC-47 | `Statistics.test.js` |
| Statistics per room and hotel, outbreak signals (Phase 2b) | #98 | TC-45 (PARTIAL), TC-46 | `RoomStatisticsTests`, `HotelStatisticsTests`, `SurveillanceTests`, `RoomStats.test.js` |

## 5. Follow-ups, appointments, CI/CD (Ahmed)

| Requirement | Feature / PR | QA test cases | Automated tests |
|---|---|---|---|
| FR-FU-1 One shared follow-up list | Shared store #80 | TC-31 | `followUpStore.test.js` |
| FR-FU-2 / FR-FU-4 Statuses and tabs | Follow-Ups page #43, #88 | TC-22 | `FollowUps.test.js`, `FollowUpControllerTests` |
| FR-FU-3 No double booking | #80, #88 | TC-23 | `FollowUpControllerTests` |
| FR-FU-5 Start visit from a follow-up | #88 | TC-26 (PARTIAL) | `FollowUps.test.js`, `EncounterControllerTests` |
| FR-FU-6 Patients book a 30-minute slot in the clinic hours | #88, clinic hours #100 | TC-18 | `ClinicHoursTests`, `FollowUpControllerTests` |
| FR-FU-7 / FR-FU-8 Missed: undo, reschedule, book again | #88 | TC-22 | `FollowUpControllerTests`, `FollowUps.test.js` |
| FR-CI-1 Tests on every pull request | CI #43, #79 | TC-52 | GitHub Actions `ci.yml` (green on every merged PR) |
| FR-CI-2 Deploy after green CI | Deployment #86 | – | Live since 22 December: Vercel and Render deploy every merge into `main`; `deploy.yml` waits for green CI |

## 6. More Phase 2b features

| Feature | Feature / PR | QA test cases | Automated tests |
|---|---|---|---|
| Hotel front desk: check-in/out, families, passports | #96 | TC-01 – TC-07, TC-14 | `StayTests`, `PassportTests`, `HotelFrontDesk.test.js`, `stayStore.test.js` |
| Personal PIN in the shared room login, lockout | #97 | TC-08, TC-10, TC-12, TC-13, TC-19 | `PortalIdentityTests`, `PatientIdentityTests`, `IdentityGate.test.js` |
| Sila, the medical interpreter | #95 | TC-28 | `Interpreter.test.js`, `AiClientsTests`, `MeaningCheckTests` |
| Nurse records vital signs before the visit | #103 | TC-25 | `NurseVitalSignsTests`, `EncounterNurse.test.js` |
| Rule-based decision support (doctor only) | #104 | TC-32 – TC-39 | `ClinicalDecisionTests`, `DssRuleTests`, `DssSubmitTests`, `DssPanel.test.js`, `DssRules.test.js` |
| Health-questions chat with sources | #105 | TC-21 (PARTIAL) | `HealthChatControllerTests`, `HealthChatServiceTests`, `HealthChat.test.js` |
| Demo data, safe database errors and id counters | #106 | TC-49, TC-50 | `DemoDataTests`, `DatabaseErrorAdviceTests`, `IdCounterRepairTests` |
| Walk-in patients | #96 | TC-24 | `RoomWalkIn.test.js` |

## 7. Doctor's feedback of 26 December 2026

Pull request #119, merged on 26 December. "Browser" = checked by hand in the running app on a
local PostgreSQL database with made-up patients (see the [QA report](QA-REPORT.md)).

| Requirement | Automated tests | Browser |
|---|---|---|
| FR-ENC-1, 2, 12, 14 Several complaints, diagnoses, treatments, investigations | `EncounterControllerTests`, `VisitCorrectionTests`, `Encounter.test.js` | yes |
| FR-ENC-10 "Other" values without duplicates | `VisitCorrectionTests`, `Encounter.test.js` | yes |
| FR-ENC-13 Correct a saved visit | `VisitCorrectionTests`, `encounterStore.test.js` | – |
| FR-RX-1…4 Three ways to enter a medicine; stock | `EncounterControllerTests`, `VisitCorrectionTests`, `DrugCatalogOrderTests` | yes |
| FR-RX-5…8 Prescription document, send, revisions | `IssuedPrescriptionTests`, `PrescriptionDialog.test.js` | yes, except a revision |
| FR-PORTAL-9 My Prescriptions | `IssuedPrescriptionTests`, `MyPrescriptions.test.js` | yes |
| FR-DSS-1…4 Medication safety for every way of entering | `MedicationSafetyTests`, `DssPanel.test.js`, `EncounterDss.test.js` | yes |
| FR-DSS-5…7 Suggestions, approval | `SuggestionTests`, `DssRuleTests` | yes |
| FR-UPD-1…3 Medical Updates | `MedicalUpdateTests`, `MedicalUpdates.test.js` | yes |
| FR-SEP-1, 2, 5 Name and room only, separate storage | `ArchitectureBoundaryTests`, `PortalRegistrationTests`, `HotelConnectionTests` | yes |
| FR-SEP-3, 4, FR-FU-9 Hotel without clinic data | `HotelConnectionTests`, `hotel.HotelStatisticsTests`, `HotelFrontDesk.test.js`, `hotelStatsStore.test.js` | yes |
| FR-SEP-6, FR-PORTAL-8 Registration, PIN by e-mail | `PortalIdentityTests`, `ForgotPasswordTests`, `EmailSenderTests`, `IdentityGate.test.js`, `PortalRegistration.test.js` | yes, without a real e-mail |
| FR-EM-10, 11 Position and written place | `EmergencyControllerTests`, `LocationPicker.test.js`, `Emergency.test.js` | yes |

## 8. Doctor's feedback of 28 and 29 December 2026

"Browser" = also tried by hand in a browser with made-up patients, as written in the pull request. Nothing was tested on the live site.

| Requirement | PR | Automated tests | Browser |
|---|---|---|---|
| FR-DSS-5, 8 Clearer and more exact suggestions | #120, #121 | `SuggestionTests`, `ClinicalWordsTests`, `DrugLabelChoiceTests`, `SuggestionPanel.test.js` | – |
| FR-SEP-4, FR-STAT-5 Monthly statistics for the hotel, counts only | #122, #125 | `hotel.HotelStatisticsTests`, `RoomStatisticsTests`, `HotelFrontDesk.test.js` | yes |
| FR-PORTAL-8 PIN help by the nurse; PIN once for a guest alone | #122 | `PortalIdentityTests`, `PinRequests.test.js`, `PortalPinOnce.test.js` | nurse's steps yes; PIN once no |
| FR-PORTAL-10 Registration details | #125 | `PortalRegistrationTests`, `PortalRegistration.test.js` | yes (demo mode) |
| FR-REP-1 Medical report, doctor only | #126 | `MedicalReportTests`, `Patients.test.js` | – |
| FR-REP-2 Refusal form | #126 | `Encounter.test.js` | yes |
| FR-RX-6 The prescription ends with the medicines | #126 | `IssuedPrescriptionTests` | – |
| FR-FU-10 Cancel an appointment | #126 | `FollowUpControllerTests`, `FollowUps.test.js`, `PatientPortal.test.js` | yes |
| FR-PAT-7 Hide and restore a patient | #126 | `MedicalReportTests`, `Patients.test.js` | – |
| FR-PAT-3, FR-MED-8, FR-INT-9, FR-FU-11 Wrong input refused | #127 | `PlausibleTests`, `WrongPersonInputTests`, `WrongClinicInputTests`, `plausible.test.js`, `FollowUps.test.js`, `medicationStore.test.js` | main messages |

## 9. State diagrams and the tests of their transitions

| Diagram | Tests |
|---|---|
| [Appointment](diagrams/guestcare-state-appointment.png) | `FollowUpControllerTests`, `EncounterControllerTests` (completed by a visit) |
| [Emergency report](diagrams/guestcare-state-emergency.png) | `EmergencyControllerTests` |
| [Prescription document](diagrams/guestcare-state-prescription.png) | `IssuedPrescriptionTests` |

## 10. Non-functional requirements

| Requirement | How it is checked | QA test cases |
|---|---|---|
| NFR-1 Security | JWT + `@PreAuthorize` on every endpoint, BCrypt, lockout | TC-10, TC-15, TC-51 |
| NFR-2 Privacy | Patients see only their own data; synthetic data only | TC-05, TC-07, TC-09, TC-52 |
| NFR-3 Session | sessionStorage, 8-hour tokens | `auth.test.js` |
| NFR-4 Data integrity | Stock never below zero, no double booking, one transaction, impossible values refused | TC-23, TC-42, TC-43; `PlausibleTests` |
| NFR-5 Usability | Desktop and mobile widths, RTL Arabic, clean print | TC-47, TC-48 |
| NFR-6 Performance | Emergency banner refresh every 5 seconds | TC-20 |
| NFR-7 Maintainability | Tests on every pull request | TC-52, CI |
| NFR-8 Availability | `GET /api/health` | `HealthControllerTests` |
| NFR-9 One source of data | Data kept after a restart, no browser-only copies | TC-50 |
| NFR-10 Clinical safety | Incomplete checks shown, unapproved rules only in the demo | `MedicationSafetyTests`, `DssRuleTests`, `IssuedPrescriptionTests` |
| NFR-11 External services | The work goes on when a service does not answer | `MedicalUpdateTests`, `EmailSenderTests`, `LocationPicker.test.js` |
