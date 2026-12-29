# Checks for wrong input

What the system does when somebody types a value that cannot be true, for example a birth year of 1700.

- **The form** refuses it at once with a sentence that says what to correct. Nothing is sent.
- **The server** checks the same limits again. It answers `400` with a sentence, saves nothing and does not repeat what was typed.
- These limits only catch typing mistakes. They are **not clinical thresholds**: a value inside them can still need attention.

| Where | Refused | Limits |
|---|---|---|
| Person (clinic, hotel, portal) | date of birth in the future, or older than 120 years; a day that does not exist (30 February) | 0–120 years |
| | a name with digits or without letters; `-----` as passport number; `name@example` as e-mail; phone without country code | |
| Stay | departure before arrival, arrival before birth, year 1700 or 2199 | at most 365 days (resort employees: no limit) |
| Child | guardian who is a child, or the patient themself | guardian 18 or older |
| Measurements | temperature 386, weight 7200, oxygen 101 % | temperature 30–44 °C, weight 1–300 kg, pulse 20–250, breathing 5–60, oxygen 50–100 %, pressure 50–260 / 30–160 |
| | upper blood pressure not higher than the lower one | |
| Prescription | quantity 0, negative or too large; 7000 days | 1–10 000 units, 1–365 days |
| Medicine stock | negative quantity; expiry month 2027-13, already over, or in 2199 | 1–100 000 units, expiry within 10 years |
| Follow-up | a day in the past, or a wrong year | today to one year ahead, clinic hours |
| Intake form | signed in the future | |
| Statistics | a month that does not exist | |

An emergency report has no such checks on purpose: nothing may hold it up.

## Code

| | |
|---|---|
| Limits | `backend/.../validation/Plausible.java`, `BirthDate.java`; for the forms `src/utils/plausible.js` |
| Error messages | `backend/.../config/InputErrorAdvice.java` |

## Tests

| File | What it tests |
|---|---|
| `validation/PlausibleTests.java` | the limits and the values just inside and outside them |
| `validation/WrongPersonInputTests.java` | clinic form, hotel check-in and portal registration; nothing is saved |
| `validation/WrongClinicInputTests.java` | visit, measurements, prescription, stock, follow-up, statistics |
| `src/utils/plausible.test.js` | the same limits in the forms |
| `Patients`, `PortalRegistration` (6 languages), `FollowUps`, `hotel`, `medicationStore` `.test.js` | the screens show the message and save nothing |

Run them: `cd backend && ./mvnw test` and `npm test`.
