# 3.1 Authentication, Roles, Dashboard, Patient Portal

Owner: Hagar Khaled

## Functional requirements

| ID | Requirement | Priority |
|---|---|---|
| FR-AUTH-1 | The system shall let doctors, nurses and patients log in with username and password on a Doctor / Nurse / Patient tab. | High |
| FR-AUTH-2 | The system shall reject a wrong password and an account used on the wrong tab, with a clear message. | High |
| FR-AUTH-3 | Hotel guests log in with a **permanent room account** (username = room ID, e.g. SR-214). The **hotel** opens it at check-in with a room password and closes it at check-out, or automatically after the departure date. Resort employees get a phone-number account from the hotel. There is no public sign-up. | High |
| FR-AUTH-6 | A guest's reports and appointments are linked to the patient, not to the room login, so the next guest of the same room never sees them. | High |
| FR-AUTH-4 | Pages and buttons shall be shown or hidden by role; pages of another role shall be blocked by route (a patient opening `/patients` lands on the portal). | High |
| FR-AUTH-5 | The session shall end when the browser is closed. | Medium |
| FR-AUTH-7 | Every user shall be able to change her/his password (current password + new password, min. 4 characters). | High |
| FR-AUTH-8 | **Room password:** "Forgot password?" on the login page sends a 6-digit code to the e-mail address in the hotel's file (same answer whether the details match or not). Without e-mail the hotel gives a temporary password. **Staff password:** the doctor gives a temporary one. If the mail service refuses the e-mail, the page says so. | High |
| FR-AUTH-10 | The dialog explains the next steps in the user's language and has a "Back to sign in" button. The doctor sees waiting staff requests; the hotel sees its own requests on the front desk. | High |
| FR-AUTH-9 | The login page follows the design system (sky and beach illustration, "Doctor on call now") and can be shown in English, Arabic (right to left), German, Italian, Russian and Polish. | Medium |
| FR-UI-1 | All pages use the design-system colour tokens (lagoon, sun, palm, orchid, danger); doctor and nurse can switch to the dark "Night shift" theme; printing always uses the light colours. | Medium |
| FR-DASH-1 | The dashboard shall show today's visits, follow-ups today and overdue, medication alerts and active emergencies. | High |
| FR-DASH-2 | All dashboard numbers shall come from the shared stores / API – the same data as the other pages. | High |
| FR-DASH-3 | The nurse's dashboard shall list appointment requests waiting for confirmation. | Medium |
| FR-DASH-4 | The doctor shall see a red banner on every page while an emergency sent to the doctor is not completed; the nurse sees a yellow banner while patient reports wait for her review. | High |
| FR-DASH-5 | The doctor sees waiting password-reset requests of clinic staff on the dashboard (guest requests go to the hotel). | Medium |
| FR-PORTAL-1 | A patient shall be able to book an appointment (only free time slots). | High |
| FR-PORTAL-2 | A patient shall be able to report an emergency (type and location; description, photo, map position and phone are optional). | High |
| FR-PORTAL-5 | Phone-style portal: header with room, hotel and "Hello, <first name>"; two big buttons (Book an appointment, Report an emergency) that open their own screen with a back arrow; "Your appointments" as cards with a date badge and a status pill. Patients always see the Day colours (Night shift is for staff only). | Medium |
| FR-PORTAL-3 | A patient shall see only her/his own upcoming appointments and their status. | High |
| FR-PORTAL-4 | The login page shall have a "Report an emergency" button that works without an account. | High |
| FR-PORTAL-6 | The patient chooses the portal language (EN · ع · DE · IT · RU · PL; Arabic right-to-left). The choice is remembered and also used by the login page. On a laptop the portal shows two columns (greeting and buttons left, appointments right); on a phone one column. | High |
| FR-PORTAL-7 | The hotel front desk checks guests in and out, changes the departure and gives new room passwords. Nothing of this reaches the clinic record. Staff see only the name and the room of the guests in one room, on request. | High |
| FR-PORTAL-8 | **Registration and PIN:** a person registers for care with their own details. A new or forgotten PIN is set with a verification code sent to the person's own e-mail address (single use, 24 hours, with the date of birth). No approval by the hotel or the reception. Without e-mail the PIN is chosen at registration, and the nurse helps after checking the document. A person alone in the room enters the PIN once per sign-in; in a shared room it is asked again after 30 minutes. | High |
| FR-PORTAL-9 | **My Prescriptions:** the patient views, downloads and prints the prescriptions the doctor sent, with issue dates and a "New" mark. PIN needed; a parent can open a child's. | High |
| FR-PORTAL-10 | At registration the guest gives phone, address, arrival and departure date. Travel company and phone of the tour guide are optional. | High |
| FR-SEP-1 | The hotel system passes only the name and the room number of a guest to the clinic (plus a random reference). | High |
| FR-SEP-2 | Hotel data and clinic data are stored in separate schemas and used by separate services; an automated test fails when code crosses the border. | High |
| FR-SEP-3 | A hotel account gets 403 on every clinic address except the clinic statistics, and a clinic account on every hotel address. | High |
| FR-SEP-4 | The hotel dashboard shows figures from the hotel's own data (guests, arrivals, departures, room nights, nationality) and the clinic's monthly statistics with possible clusters. Counts only: no names, records or diagnoses of a person, and no follow-up figures on the hotel page. | High |
| FR-SEP-5 | Checking in never makes a clinic patient. A record is made or linked when the person registers for care, never by name and room. | High |
| FR-SEP-6 | The hotel resets room passwords; only the clinic system controls PINs and medical data. | High |

## Use cases (see `docs/diagrams/guestcare-use-case.drawio`)

**UC-1 Log in.** Actor: doctor / nurse / patient (room number + password). Main flow: choose tab → enter credentials → system checks the
password (BCrypt) and the role → returns a JWT → user lands on the dashboard (staff) or the portal (patient).
Alternative: wrong password or wrong tab → error message, no session.

**UC-2 Report emergency without account.** Actor: guest. Login page → "Report an emergency" → type + location
(mandatory) → sent; the doctor's banner appears.

**UC-3 Check-in / check-out.** Actor: hotel reception. Front desk → room, guests, dates → the room login opens with a
temporary password. Check out (or the day after the departure date) → the room login stops working and is free for the
next guest. The clinic is not involved.

**UC-4 Register for care.** Actor: guest. Portal → choose the own name → enter date of birth, passport, phone and e-mail →
a verification code arrives by e-mail → code + date of birth + new PIN → the person's own area opens.
Alternative: no e-mail address, or the e-mail cannot be sent → the PIN is chosen in the form.

**UC-5 Forgotten PIN.** Actor: guest. "Send a verification code to my e-mail" → date of birth → code by e-mail → new PIN.
