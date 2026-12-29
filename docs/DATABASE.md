# GuestCare database

The diagram is in [database-diagram.drawio](database-diagram.drawio). Open it in <https://app.diagrams.net> (File → Open from → Device) or in the draw.io app / the VS Code "Draw.io Integration" extension.

The tables are made by the Flyway migrations in `backend/src/main/resources/db/migration` (V1–V53, V905.1, V950 and V952). The demo data comes from `db/demo` (V900–V906; **V906 replaces all older demo data** – see below). [GuestCare-Database-Guide.pdf](GuestCare-Database-Guide.pdf) is a plain-language guide to the first 15 tables (state of 15 December 2026, V1–V22); for later tables and columns this file is the current one. Each table has a Java class (`@Entity`) with the name shown under the table name in the diagram.

## Two schemas: hotel and clinic (V950, 26 December 2026)

| Schema | Tables | Used by |
|---|---|---|
| `hotel` | `guest_stays` (guests, rooms, dates, passport, phone, e-mail), `employees` | packages `hotel` and `stay` |
| `public` | every clinic table and the login accounts | clinic packages; `users`, `login_codes` and `password_reset_requests` are shared for signing in |

- The clinic's own link is `patient_stays`: `guest_ref` (random, from the hotel) → `patient_id`, with room, hotel name and the clinic's own dates. A row appears when a person registers for care, never at check-in.
- `users.patient_id` still exists but is empty and no longer used.
- Older sections below describe how the tables were built up. Where they say `guest_stays.patient_id`, read `patient_stays`.

**Known limit:** the application uses one database user for both schemas. To let the database enforce the border as well, the backend would need two connections with these users (not done yet; run by the database owner):

```sql
CREATE ROLE hotel_app  LOGIN PASSWORD '…';
CREATE ROLE clinic_app LOGIN PASSWORD '…';
GRANT USAGE ON SCHEMA hotel TO hotel_app;
GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA hotel TO hotel_app;
GRANT USAGE ON SCHEMA public TO clinic_app, hotel_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO clinic_app;
GRANT SELECT, INSERT, UPDATE ON users, login_codes, password_reset_requests TO hotel_app;
-- clinic_app gets nothing in schema hotel, hotel_app nothing in the medical tables
```

### New tables and columns

| Migration | What |
|---|---|
| V38 | `patient_stays`; `patients`: `email`, `guardian_patient_id`, PIN code (hash and expiry), wrong tries |
| V39 | `emergency_alerts`: `latitude`, `longitude`, `location_accuracy`, `location_address`, `location_source`, `tracking_key` |
| V40 | `encounter_items` (several complaints, diagnoses, suspected diagnoses, treatments, instructions, investigations), `encounter_history`, `clinical_options`, `dss_suggestion_decisions` |
| V41 | `prescriptions`: `source` (CLINIC, CATALOG, MANUAL), `dispensed`, name, ingredients, strength, route, instructions; `issued_prescriptions`, `doctor_profiles`; clinic name and address in `clinic_settings` |
| V42 | `drug_catalog`: names, ingredients and ATC classes from RxNav |
| V43 | 13 suggestion rules in `dss_rules`, all PENDING |
| V44 | `medical_updates`, `medical_update_sources` |
| V45 | 29 more suggestion rules (SUG-14 to SUG-42), all PENDING; limits text of SUG-06 / SUG-08; emergencies marked |
| V46 | `drug_label_texts` (openFDA label texts of medicines outside the stock); rules MED-15 and MED-16, PENDING |
| V47 | SUG-07, SUG-10 and SUG-37 also show supporting signs as reasons (still PENDING) |
| V48 | SUG-42 (DKA), SUG-32 (meningitis) and SUG-28 refined with ADA 2024 and NICE; every emergency rule says what to do (still PENDING) |
| V950 | schema `hotel`; copies every stay and employee, fills `patient_stays`, then removes the old `guest_stays` |
| V952 | list entries for visits saved before V40; the text is taken over unchanged |
| V49 | the doctor's name |
| V50 | `patients.pin_help_requested_at` (forgot the PIN, no e-mail: waits for the nurse) |
| V51 | `patients.travel_company`, `patients.tour_guide_phone` (from the paper intake form; the guest fills them in) |
| V52 | `follow_ups.status` also `CANCELLED`; `follow_ups.cancelled_by` (`PATIENT` or `CLINIC`) |
| V53 | `patients.hidden_at`, `hidden_by`, `hidden_reason` (added by mistake: not listed, nothing deleted) |
| demo V951 | demo PIN code for the made-up patients |

V950 and V952 have high numbers because they must run after the demo data (V900–V911), which still writes the old table.

## The four parts

| Colour | Part | Tables |
|---|---|---|
| Blue | People and logins | `users`, `patients`, `patient_stays`, `password_reset_requests`, `login_codes` |
| Orange | Hotel (schema `hotel`) | `hotel.guest_stays`, `hotel.employees` |
| Green | Clinical record | `encounters`, `vital_signs`, `prescriptions`, `classifications`, `follow_ups`, `intake_forms`, `encounter_items`, `encounter_history`, `issued_prescriptions` |
| Yellow | Pharmacy | `medications`, `medication_batches`, `stock_movements` |
| Red | Emergencies | `emergency_alerts` |

## What each table is for

- **users**: every login.
  - Doctor, nurse and the hotel's system account.
  - Room logins: one per room, e.g. `sr-214`.
  - Employee logins: the phone number is the username.
  - Hotel receptions: `hotel_code` (SR, CB, DR) – each reception only works on its own hotel's rooms; `hotel` (no code) is the resort's central system (V14).
  - A room login is shared by everybody in the room; who is in it is kept in `guest_stays` (since V20 a room login has no `patient_id`). Check-out closes those stays, so the next guests start clean.
- **patients**: the medical record of a person. **Never deleted.**
  - `patient_type`: GUEST (hotel), STAFF (resort employee) or NON_GUEST (staying nearby – stay place name or address, no room account) (V16).
  - `sex` (FEMALE / MALE) is shown as "Gender" in the app.
  - A guest who comes back is the same patient.
  - A hotel guest gets a record only when they use the clinic (booking, intake form, emergency, or a walk-in registered by the nurse) – not at check-in (V20).
  - A returning guest is matched by name and date of birth and keeps their record.
- **guest_stays**: one row per **person** per hotel stay (V20).
  - Room, hotel, arrival date, planned departure.
  - The person's details from the hotel: `full_name`, `date_of_birth`, `sex`, `nationality`, `phone`, `address`, `language`.
  - `main_guest`: the adult the room is booked for. `guardian_stay_id`: a child's parent in the same room.
  - It has no link to a patient: that link is in the clinic's `patient_stays`.
  - When the guest was checked in and checked out, and how they left.
  - This is where checked-out guests are kept.
- **password_reset_requests**: "Forgot password?" requests waiting for the doctor or the nurse.
- **encounters**: one visit: complaint, examination, diagnosis and treatment.
  - Each visit has one row of **vital_signs** (1 : 1) and may have several **prescriptions**.
  - Every visit has one case type in **classifications** (used by the monthly statistics).
- **follow_ups**: planned visits and the patients' own bookings.
  - A follow-up can be planned at a visit (`encounter_id`).
  - It can be completed by a later visit (`encounters.follow_up_id`).
  - A missed one that is booked again keeps a pointer to the new booking (`rebooked_as`).
- **intake_forms**: the signed patient form, with the answers stored as JSON.
  - `submitted_by_patient`: filled in by the patient in the app; `verified_by` / `verified_at`: reviewed by the nurse or doctor – only then the answers reach the record (V17).
- **clinic_settings**: one row – working hours in one or two periods (patients book only inside them) and the doctor's phone for the emergency "Call the doctor" button (V15).
- **medications** → **medication_batches**: one medicine has many batches, each with its own expiry date and quantity.
  - **stock_movements** records every unit received, dispensed (linked to the prescription) or adjusted, with the user who did it.
- **emergency_alerts**: emergency reports with their status steps. Every report goes straight to the doctor (SENT); only he declines one ("not an emergency"), and his answer is kept in `doctor_advice` with `declined_by` / `declined_at` (renamed in V905.1 from `nurse_advice` / `reviewed_by` / `reviewed_at`). V19 moved old `PENDING_REVIEW` rows to SENT.
  - `reported_by` is NULL for a guest who reported from the login page without an account.

## Check-in and check-out: nothing is lost

```
hotel check-in                       guest in the room                    hotel check-out (or night job)
──────────────                       ─────────────────                    ──────────────────────────────
patients:     nothing happens        a person registers for care:         patients: unchanged (kept for ever)
                                     patients + patient_stays
users (room): one shared login       visits, prescriptions, follow-ups    users (room): inactive, password cleared
guest_stays:  one row per person,    are saved with patient_id            guest_stays: every row of the room closed:
              checked_out_at = NULL                                         checked_out_at = now
                                                                            check_out_type = HOTEL | EARLY | AUTOMATIC
```

- **Checked-out guests** are the rows of `guest_stays` with `checked_out_at` set. Only the hotel sees them (`GET /api/stays?status=checked-out`). The clinic keeps its own dates in `patient_stays`; the departure is what the patient told the clinic.
- **Why the patient row is not moved to another table:** visits, prescriptions, follow-ups and intake forms point to `patients.id`.
  - Moving the row would break those links.
  - A returning guest would also become two different people.
  - Instead, the record stays and every stay is added to `guest_stays`.
- **Guests in a room now**: `guest_stays WHERE room_account_id = ? AND checked_out_at IS NULL` (main guest first).
- **Every stay of one patient, for the clinic**: `patient_stays WHERE patient_id = ?`. A returning guest has several rows.

Example query: visits per clinic patient during a stay (clinic data only):

```sql
SELECT p.full_name, s.room, s.arrival_date, s.ended_at, COUNT(e.id) AS visits
FROM patient_stays s
JOIN patients p        ON p.id = s.patient_id
LEFT JOIN encounters e ON e.patient_id = s.patient_id
                      AND e.visit_datetime >= s.arrival_date
                      AND (s.ended_at IS NULL OR e.visit_datetime <= s.ended_at)
GROUP BY p.full_name, s.room, s.arrival_date, s.ended_at
ORDER BY s.arrival_date DESC;
```

### Demo data follows the doctor's day (V902, Dec 2026)
One doctor works 09:00–11:00 and 18:00–20:00 (`clinic_settings`). `db/demo/V902__demo_clinic_hours_and_staff.sql` moves the time of day of the V900 visits and bookings into those hours (one booking per 30-minute slot; the dates stay). Only four emergency visits stay outside the hours, because an emergency report came first. It also adds two nurses, so the staff is one doctor and three nurses: `nurse` (Mona Ali, morning), `nurse2` (Salma Adel, evening) and `nurse3` (Rania Mostafa, night). All passwords are 1234. The evening and night emergency reports are assigned to the nurse on that shift.

### Emergencies go straight to the doctor (V19, V903, Dec 2026)
The nurse no longer approves or declines emergency reports. `V19__emergencies_straight_to_doctor.sql` sets every `PENDING_REVIEW` report to `SENT`. The demo migration `V903__demo_emergencies_to_doctor.sql` does the same for the demo data, makes the doctor the one who answered the declined report, and removes the old nurse approvals (`reviewed_by`, `reviewed_at`).

### Several guests per room; the clinic sees them only when they use it (V20, V904, Dec 2026)
A room is often shared: a mother with her children, two parents and a child. `V20__several_guests_per_room.sql` makes `guest_stays` one row per person, adds the person's details, `main_guest` and `guardian_stay_id`, and lets `patient_id` be NULL. The room logins lose their `patient_id`. The hotel's guests are no longer copied to `patients` at check-in, so the clinic's patient list holds only people who used the clinic. The demo migration `V904__demo_families_in_rooms.sql` puts Anna Müller's husband and daughter into SR-214 and Ivan Petrov's wife and son into CB-108 (none of them are patients yet).

### Passport / ID number (V21, V905, Dec 2026)
`patients.passport_number` and `guest_stays.passport_number` (capitals, no spaces). Required at hotel check-in (every person) and in the clinic's patient form; the API refuses a person without one. A returning guest is matched by passport first, then by name + date of birth (a renewed passport has a new number). The same passport cannot be checked in twice. Before V21 the clinic form had the field but the database had no column, so it was lost. `V905__demo_passports.sql` gives the demo people made-up numbers.

### No-passport exception (V22, Dec 2026)
`patients.no_passport_reason` and `guest_stays.no_passport_reason` (VARCHAR 200). A person without a passport / ID (lost, stolen, a small child without own document) is identified by full name + phone number; the desk writes the reason. The record shows "None – reason". When a passport is entered later, the reason is cleared.

### Clear names for the doctor's answer (V905.1, Dec 2026)
`emergency_alerts.nurse_advice`, `reviewed_by` and `reviewed_at` were named for the nurse's triage, which ended with V19. They hold the **doctor's** "not an emergency" answer, so `V905_1__emergency_doctor_advice.sql` renames them to `doctor_advice`, `declined_by` and `declined_at` (API fields `doctorAdvice`, `declinedAt`). The version is 905.1 – not 23 – because it must run after the old demo files V900–V905 (they still write the old names) and before V906.

### Realistic demo data (V906, Dec 2026)
The doctor found the old demo unrealistic (four emergencies on one day, layers of corrections in V900–V905). `db/demo/V906__realistic_demo_data.sql` deletes every old demo row – staff accounts, clinic hours and case types stay – and loads one consistent resort clinic:
- 13 rooms checked in now (28 people; families share a room login), 10 guests who already left, and a returning guest (Anna Müller, last year in SR-118).
- 22 patients – only people who used the clinic; their family members exist only in `guest_stays`.
- 26 visits in three weeks (1–4 a day, inside 09–11 / 18–20; the 3 outside the hours each follow an emergency report), 13 appointments (1 missed, 5 coming, 1 request waiting).
- 4 emergency reports in three weeks, none open, 1 answered "not an emergency" by the doctor.
- 25 medicines; stock = deliveries − prescriptions for every batch; 1 batch expires within 2 months.

It is generated by `backend/tools/generate_realistic_demo.py`, which checks these rules before writing (change the script, not the SQL). `DemoDataTests` checks the result, including `theDemoLooksLikeARealResortClinic`. The old generator `generate_demo_data.py` made V900 and is kept only for history.
