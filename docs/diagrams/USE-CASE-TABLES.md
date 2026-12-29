# GuestCare – Tabular description of the use cases

One table for every use case in `guestcare-use-case`, in the format of the lecture (Chapter 5, System modeling): actors, description, data, stimulus, response, comments. System of 29 December 2026.

**Stimulus** = what starts the use case. **Response** = what the system gives back.

## Visitor

<table class="uc">
<tr><th colspan="2">1. GuestCare: Report an emergency</th></tr>
<tr><td>Actors</td><td>Visitor, Patient, Nurse</td></tr>
<tr><td>Description</td><td>A person reports an emergency in the resort. The screen for visitors and patients says to <b>call the doctor first</b>; the written report is the second step. The report goes straight to the doctor.</td></tr>
<tr><td>Data</td><td><b>Type and location</b> (required); description, phone number, photo and map position (optional)</td></tr>
<tr><td>Stimulus</td><td>The person presses "Report an emergency" and sends the form</td></tr>
<tr><td>Response</td><td>The report is saved as <b>Sent</b> and the doctor is alerted. The reporter can follow its status</td></tr>
<tr><td>Comments</td><td>A visitor needs no account. The nurse can report, but does not approve or decline reports.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">2. GuestCare: Reset password / PIN with an e-mail code</th></tr>
<tr><td>Actors</td><td>Visitor, e-mail service (Brevo)</td></tr>
<tr><td>Description</td><td>A guest who forgot the room password or the personal PIN gets a code by e-mail and chooses a new one.</td></tr>
<tr><td>Data</td><td>Password: room number, date of birth, passport / ID number. PIN: date of birth. Then the <b>code</b> and the new password or PIN</td></tr>
<tr><td>Stimulus</td><td>The guest presses "Forgot password?" or asks for a new PIN</td></tr>
<tr><td>Response</td><td>The code is sent; after the correct code the new password or PIN works</td></tr>
<tr><td>Comments</td><td>Each code works once. The password code lasts 10 minutes, the PIN code 24 hours. For a new PIN the guest is already signed in to the room. Without e-mail, the hotel helps with the password and the nurse with the PIN.</td></tr>
</table>

## Patient

<table class="uc">
<tr><th colspan="2">3. GuestCare: View clinic opening hours</th></tr>
<tr><td>Actors</td><td>Patient</td></tr>
<tr><td>Description</td><td>A patient sees when the clinic is open.</td></tr>
<tr><td>Data</td><td>Morning and evening hours</td></tr>
<tr><td>Stimulus</td><td>The patient opens the booking form</td></tr>
<tr><td>Response</td><td>The hours are shown above the free times</td></tr>
<tr><td>Comments</td><td>The doctor sets the hours. The patient must be signed in.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">4. GuestCare: Sign in and change password</th></tr>
<tr><td>Actors</td><td>Patient</td></tr>
<tr><td>Description</td><td>A patient signs in with the room account (or the employee account) and can change the password.</td></tr>
<tr><td>Data</td><td>Username (room number or phone number), password, new password</td></tr>
<tr><td>Stimulus</td><td>The patient enters the login details, or chooses "Change password"</td></tr>
<tr><td>Response</td><td>The portal opens, or the new password is saved</td></tr>
<tr><td>Comments</td><td>Wrong details give a clear message. A temporary password must be changed at the first sign-in. Doctor, nurse and hotel reception sign in the same way with their own role.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">5. GuestCare: Register for care, set a PIN with an e-mail code</th></tr>
<tr><td>Actors</td><td>Patient, e-mail service (Brevo)</td></tr>
<tr><td>Description</td><td>A hotel guest becomes a patient of the clinic. The guest enters their <b>own details</b> and sets a personal PIN.</td></tr>
<tr><td>Data</td><td>Personal details, phone, address, passport / ID, arrival and departure date, e-mail (optional), <b>PIN</b></td></tr>
<tr><td>Stimulus</td><td>The guest chooses their name in the portal and sends the registration form</td></tr>
<tr><td>Response</td><td>The patient record is created. A code is sent by e-mail to set the PIN</td></tr>
<tr><td>Comments</td><td>From the hotel the clinic gets only the <b>name and the room number</b>. Without an e-mail address the PIN is chosen in the form.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">6. GuestCare: Verify individual identity (PIN)</th></tr>
<tr><td>Actors</td><td>Patient</td></tr>
<tr><td>Description</td><td>A room account is shared by a family. The PIN proves which person is using the portal.</td></tr>
<tr><td>Data</td><td>The person's name in the list, PIN</td></tr>
<tr><td>Stimulus</td><td>The patient chooses their name and enters the PIN</td></tr>
<tr><td>Response</td><td>The personal area of this patient opens</td></tr>
<tr><td>Comments</td><td>Five wrong PINs lock the person for 15 minutes. In a shared room the PIN is asked again after 30 minutes; a person alone enters it once per sign-in.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">7. GuestCare: Book, rebook or cancel an appointment</th></tr>
<tr><td>Actors</td><td>Patient</td></tr>
<tr><td>Description</td><td>A patient books a free time in the clinic, books a missed appointment again, or cancels an appointment.</td></tr>
<tr><td>Data</td><td><b>Date, time, reason</b> for the visit</td></tr>
<tr><td>Stimulus</td><td>The patient chooses a free time and sends the request, or presses "Cancel"</td></tr>
<tr><td>Response</td><td>The appointment is saved as <b>Requested</b>, or as <b>Cancelled</b> and the time is free again</td></tr>
<tr><td>Comments</td><td>Only free 30-minute times inside the clinic hours. The clinic confirms the request. Cancelling is possible until the appointment starts.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">8. GuestCare: View my appointments</th></tr>
<tr><td>Actors</td><td>Patient</td></tr>
<tr><td>Description</td><td>A patient sees their own appointments and the status of each.</td></tr>
<tr><td>Data</td><td>Date, time, reason, status</td></tr>
<tr><td>Stimulus</td><td>The patient opens the personal area of the portal</td></tr>
<tr><td>Response</td><td>The list of appointments is shown</td></tr>
<tr><td>Comments</td><td>A patient never sees the appointments of another person. Missed appointments of the last 30 days can be booked again.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">9. GuestCare: Fill in the intake form (6 languages)</th></tr>
<tr><td>Actors</td><td>Patient</td></tr>
<tr><td>Description</td><td>A patient answers the health questions before the visit, in English, Arabic, German, Italian, Russian or Polish.</td></tr>
<tr><td>Data</td><td><b>31 yes / no answers</b> and details (allergies, diseases, medicines)</td></tr>
<tr><td>Stimulus</td><td>The patient opens the form and sends the answers</td></tr>
<tr><td>Response</td><td>The form is saved and waits for a review by the clinic</td></tr>
<tr><td>Comments</td><td>The patient record changes only after the doctor or nurse has reviewed the form.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">10. GuestCare: View / download my prescriptions</th></tr>
<tr><td>Actors</td><td>Patient</td></tr>
<tr><td>Description</td><td>A patient reads, downloads or prints the prescriptions that the doctor has sent.</td></tr>
<tr><td>Data</td><td>Prescription document and issue date</td></tr>
<tr><td>Stimulus</td><td>The patient opens "My Prescriptions"</td></tr>
<tr><td>Response</td><td>The list is shown; the document opens or is downloaded as PDF</td></tr>
<tr><td>Comments</td><td>The PIN is needed. A parent can open a child's prescriptions. Only documents <b>sent by the doctor</b> are visible.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">11. GuestCare: Ask health questions (chatbot)</th></tr>
<tr><td>Actors</td><td>Patient, Google Gemini AI</td></tr>
<tr><td>Description</td><td>A patient asks a general question about first aid or travel health. The answer uses only trusted health texts.</td></tr>
<tr><td>Data</td><td>The question (up to 500 characters), language</td></tr>
<tr><td>Stimulus</td><td>The patient writes a question and sends it</td></tr>
<tr><td>Response</td><td>An answer with its <b>sources</b>, or a message that the trusted sources have no answer</td></tr>
<tr><td>Comments</td><td>It does not diagnose or prescribe. It sends the patient to the clinic or to the emergency screen when needed. Questions are not saved by GuestCare.</td></tr>
</table>

## Hotel reception

<table class="uc">
<tr><th colspan="2">12. GuestCare: Check guests in / out (opens the room login)</th></tr>
<tr><td>Actors</td><td>Hotel reception, e-mail service (Brevo)</td></tr>
<tr><td>Description</td><td>The receptionist checks guests into a room, which opens the room login. Check-out closes it.</td></tr>
<tr><td>Data</td><td>Room, guests' <b>personal information</b>, arrival and departure date</td></tr>
<tr><td>Stimulus</td><td>The receptionist sends the check-in form or presses "Check out"</td></tr>
<tr><td>Response</td><td>Check-in: room login with a temporary password. Check-out: the login stops working</td></tr>
<tr><td>Comments</td><td>The clinic is not involved. If the main guest has an e-mail address, the temporary password is sent there.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">13. GuestCare: Give a new room password in person</th></tr>
<tr><td>Actors</td><td>Hotel reception</td></tr>
<tr><td>Description</td><td>The receptionist gives a new password to a guest who cannot sign in.</td></tr>
<tr><td>Data</td><td>Room number, new temporary password</td></tr>
<tr><td>Stimulus</td><td>The receptionist asks for a new password for the room</td></tr>
<tr><td>Response</td><td>The temporary password is shown <b>once</b></td></tr>
<tr><td>Comments</td><td>The guest must choose their own password at the next sign-in. If the guest has an e-mail address, the password is sent there too. The hotel cannot change a PIN.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">14. GuestCare: Register a resort employee</th></tr>
<tr><td>Actors</td><td>Hotel reception</td></tr>
<tr><td>Description</td><td>The receptionist opens a portal account for a person who works in the resort.</td></tr>
<tr><td>Data</td><td>Employee's personal information, housing, room</td></tr>
<tr><td>Stimulus</td><td>The receptionist sends the employee form</td></tr>
<tr><td>Response</td><td>The account is created and a temporary password is shown</td></tr>
<tr><td>Comments</td><td>No clinic record is made. The employee registers for care in the portal, like a guest.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">15. GuestCare: Deactivate / reactivate an employee account</th></tr>
<tr><td>Actors</td><td>Hotel reception</td></tr>
<tr><td>Description</td><td>The receptionist closes the account of an employee who left, or opens it again.</td></tr>
<tr><td>Data</td><td>Employee, account status</td></tr>
<tr><td>Stimulus</td><td>The receptionist presses "Deactivate" or "Reactivate"</td></tr>
<tr><td>Response</td><td>The new account status is shown</td></tr>
<tr><td>Comments</td><td>The employee's file is not deleted.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">16. GuestCare: View hotel statistics (own data)</th></tr>
<tr><td>Actors</td><td>Hotel reception</td></tr>
<tr><td>Description</td><td>The receptionist sees the monthly figures of the hotel.</td></tr>
<tr><td>Data</td><td>Guests, arrivals, departures, room nights, nationalities</td></tr>
<tr><td>Stimulus</td><td>The receptionist chooses a month</td></tr>
<tr><td>Response</td><td>The figures of the month are shown</td></tr>
<tr><td>Comments</td><td>Made only from the hotel's own data. Each reception sees only its own hotel.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">17. GuestCare: View the clinic's monthly statistics (counts only)</th></tr>
<tr><td>Actors</td><td>Hotel reception</td></tr>
<tr><td>Description</td><td>The receptionist sees how many cases the clinic had in a month.</td></tr>
<tr><td>Data</td><td><b>Counts</b> of cases, possible clusters</td></tr>
<tr><td>Stimulus</td><td>The receptionist chooses a month</td></tr>
<tr><td>Response</td><td>The counts are shown</td></tr>
<tr><td>Comments</td><td>No patient names, records or diagnoses of a person. No follow-up figures.</td></tr>
</table>

## Scheduler

<table class="uc">
<tr><th colspan="2">18. GuestCare: Close room logins after departure</th></tr>
<tr><td>Actors</td><td>Scheduler (nightly job)</td></tr>
<tr><td>Description</td><td>Every night the system closes the logins of rooms whose departure date has passed.</td></tr>
<tr><td>Data</td><td>Departure date, room account</td></tr>
<tr><td>Stimulus</td><td>The clock: every night, shortly after midnight</td></tr>
<tr><td>Response</td><td>The room is checked out and its login stops working</td></tr>
<tr><td>Comments</td><td>No person starts it. It protects the data if the reception forgets the check-out.</td></tr>
</table>

## Nurse

<table class="uc">
<tr><th colspan="2">19. GuestCare: Receive / adjust medication stock</th></tr>
<tr><td>Actors</td><td>Nurse</td></tr>
<tr><td>Description</td><td>The nurse adds medicines to the stock or corrects a quantity.</td></tr>
<tr><td>Data</td><td>Medicine, type, batch, <b>quantity, expiry month</b>, minimum stock, reason for a correction</td></tr>
<tr><td>Stimulus</td><td>The nurse saves the stock form</td></tr>
<tr><td>Response</td><td>The new stock is shown and a stock movement is recorded</td></tr>
<tr><td>Comments</td><td>The stock never goes below zero. The doctor can only view the stock.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">20. GuestCare: Give a one-time PIN code after checking the document</th></tr>
<tr><td>Actors</td><td>Nurse</td></tr>
<tr><td>Description</td><td>The nurse helps a patient who has no e-mail address and forgot the PIN.</td></tr>
<tr><td>Data</td><td>Patient, passport / ID document, one-time code</td></tr>
<tr><td>Stimulus</td><td>The nurse checks the document and asks for a code</td></tr>
<tr><td>Response</td><td>The code is shown <b>once</b>; the patient uses it to set a new PIN</td></tr>
<tr><td>Comments</td><td>Only for patients without an e-mail address. The nurse never sees the PIN.</td></tr>
</table>

## Doctor and nurse

<table class="uc">
<tr><th colspan="2">21. GuestCare: Record vital signs</th></tr>
<tr><td>Actors</td><td>Nurse, Doctor</td></tr>
<tr><td>Description</td><td>The nurse can measure the vital signs before the visit. The doctor checks them or enters them in the visit.</td></tr>
<tr><td>Data</td><td>Blood pressure, pulse, temperature, breathing rate, oxygen, consciousness, weight</td></tr>
<tr><td>Stimulus</td><td>The nurse or doctor saves the measurements</td></tr>
<tr><td>Response</td><td>The values are saved and appear in the doctor's visit form</td></tr>
<tr><td>Comments</td><td>This step is optional. The nurse sees <b>no score or medical advice</b>; only the doctor does.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">22. GuestCare: Search / register / edit patients</th></tr>
<tr><td>Actors</td><td>Nurse, Doctor</td></tr>
<tr><td>Description</td><td>The staff find a patient, add a new one or correct the details.</td></tr>
<tr><td>Data</td><td>Patient's <b>personal information</b>, room, stay dates, allergies, chronic diseases</td></tr>
<tr><td>Stimulus</td><td>A staff member searches, or saves the patient form</td></tr>
<tr><td>Response</td><td>The matching patients are shown, or the record is saved</td></tr>
<tr><td>Comments</td><td>Impossible values are refused, for example a birth year of 1700. The age is calculated from the date of birth.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">23. GuestCare: Hide / restore a patient added by mistake</th></tr>
<tr><td>Actors</td><td>Nurse, Doctor</td></tr>
<tr><td>Description</td><td>The staff remove a wrong record from the lists, or bring it back.</td></tr>
<tr><td>Data</td><td>Patient, reason</td></tr>
<tr><td>Stimulus</td><td>A staff member presses "Hide" and gives a reason, or presses "Restore"</td></tr>
<tr><td>Response</td><td>The patient leaves the lists, or appears again</td></tr>
<tr><td>Comments</td><td>Nothing is deleted. It is refused when the record is in use, for example with a visit.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">24. GuestCare: Manage follow-ups (confirm, decline, missed, move, cancel)</th></tr>
<tr><td>Actors</td><td>Nurse, Doctor</td></tr>
<tr><td>Description</td><td>The staff manage all appointments of the clinic.</td></tr>
<tr><td>Data</td><td>Patient, <b>date, time</b>, reason, status</td></tr>
<tr><td>Stimulus</td><td>A staff member presses an action next to an appointment</td></tr>
<tr><td>Response</td><td>The new status is shown to the staff and to the patient</td></tr>
<tr><td>Comments</td><td>Two patients cannot have the same time. A change that is not allowed is refused.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">25. GuestCare: Scan a signed paper intake form</th></tr>
<tr><td>Actors</td><td>Nurse, Doctor, Google Gemini AI</td></tr>
<tr><td>Description</td><td>The staff take a photo of a completed paper form. The AI reads the answers and the staff check them.</td></tr>
<tr><td>Data</td><td>Photo or PDF of the form, <b>31 answers</b></td></tr>
<tr><td>Stimulus</td><td>A staff member chooses the file and presses "Read the form"</td></tr>
<tr><td>Response</td><td>The answers are shown next to the scan; unclear ones are highlighted</td></tr>
<tr><td>Comments</td><td>The AI only suggests. Nothing is saved until a person has checked it. The scan is not kept. Made-up patients only with the free AI service.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">26. GuestCare: Use the Sila medical interpreter</th></tr>
<tr><td>Actors</td><td>Nurse, Doctor, Google Gemini AI, Azure Translator</td></tr>
<tr><td>Description</td><td>The staff and a patient speak different languages. Sila translates each sentence and translates it back for checking.</td></tr>
<tr><td>Data</td><td>Two languages, spoken or typed sentences</td></tr>
<tr><td>Stimulus</td><td>A staff member presses "Doctor speaks" or "Patient speaks", or types</td></tr>
<tr><td>Response</td><td>The translation and the back-translation are shown; the translation is read aloud</td></tr>
<tr><td>Comments</td><td>The conversation is not saved. One of the two translation services is used. For consent or emergencies a human interpreter is needed.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">27. GuestCare: View dashboard and emergency alerts</th></tr>
<tr><td>Actors</td><td>Nurse, Doctor</td></tr>
<tr><td>Description</td><td>The staff see the work of the day on one page.</td></tr>
<tr><td>Data</td><td>Today's visits, appointments, stock warnings, <b>active emergencies</b></td></tr>
<tr><td>Stimulus</td><td>A staff member signs in or opens the dashboard</td></tr>
<tr><td>Response</td><td>The current numbers and alerts are shown</td></tr>
<tr><td>Comments</td><td>The doctor also hears an alarm for a new emergency, if the alarm is turned on.</td></tr>
</table>

## Doctor

<table class="uc">
<tr><th colspan="2">28. GuestCare: Record / correct a visit, tests, prescription</th></tr>
<tr><td>Actors</td><td>Doctor</td></tr>
<tr><td>Description</td><td>The doctor records a visit of a patient or corrects a saved one.</td></tr>
<tr><td>Data</td><td><b>Main complaint</b>, history, examination, <b>diagnosis, treatment</b>, requested tests, medicines, follow-up</td></tr>
<tr><td>Stimulus</td><td>The doctor presses "Save"</td></tr>
<tr><td>Response</td><td>The visit is saved with its prescription, stock change and follow-up</td></tr>
<tr><td>Comments</td><td>All parts are saved together, or none. A correction keeps the old version. Includes the use case "Dispense stock".</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">29. GuestCare: Dispense stock (first-expiry-first-out)</th></tr>
<tr><td>Actors</td><td>Doctor (through "Record / correct a visit")</td></tr>
<tr><td>Description</td><td>The system takes the medicines given by the clinic out of the stock, from the batch that expires first.</td></tr>
<tr><td>Data</td><td>Medicine, quantity, batch, expiry date</td></tr>
<tr><td>Stimulus</td><td>The doctor saves a visit with a medicine given by the clinic</td></tr>
<tr><td>Response</td><td>The stock is lower and a stock movement is recorded</td></tr>
<tr><td>Comments</td><td>«include» of "Record / correct a visit". If the stock is not enough, the visit is not saved. Medicines bought in a pharmacy do not change the stock.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">30. GuestCare: Issue, print and send the prescription</th></tr>
<tr><td>Actors</td><td>Doctor</td></tr>
<tr><td>Description</td><td>The doctor makes the prescription document of a visit, prints it and sends it to the patient's portal.</td></tr>
<tr><td>Data</td><td>Patient, date, confirmed diagnoses, <b>medicines</b></td></tr>
<tr><td>Stimulus</td><td>The doctor checks the preview and presses "Issue", then "Send to Patient"</td></tr>
<tr><td>Response</td><td>The document is final and appears in the patient's portal</td></tr>
<tr><td>Comments</td><td>There is a new safety check before issuing. Issuing and sending are two steps. A correction makes a new version.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">31. GuestCare: Print the medical report of a stay</th></tr>
<tr><td>Actors</td><td>Doctor</td></tr>
<tr><td>Description</td><td>The doctor prints or downloads one report with all visits from arrival to departure.</td></tr>
<tr><td>Data</td><td>Patient, stay dates, <b>all visits</b> of the stay</td></tr>
<tr><td>Stimulus</td><td>The doctor opens the medical report of a patient</td></tr>
<tr><td>Response</td><td>The report is shown and can be printed or saved as PDF</td></tr>
<tr><td>Comments</td><td><b>Doctor only.</b> Nurse, patient and hotel cannot open it.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">32. GuestCare: Print the refusal-of-treatment form</th></tr>
<tr><td>Actors</td><td>Doctor</td></tr>
<tr><td>Description</td><td>A patient refuses the recommended care. The doctor prints a form for the patient to sign.</td></tr>
<tr><td>Data</td><td><b>Patient's details</b>, main complaint, what the doctor recommended</td></tr>
<tr><td>Stimulus</td><td>The doctor chooses the patient, marks the refusal in the visit form and presses "Print refusal form"</td></tr>
<tr><td>Response</td><td>The form is shown with the details filled in and can be printed</td></tr>
<tr><td>Comments</td><td>The patient signs on paper. What the doctor has not written stays an empty line. The form is in English only.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">33. GuestCare: Answer an emergency report</th></tr>
<tr><td>Actors</td><td>Doctor, Web Push service</td></tr>
<tr><td>Description</td><td>The doctor accepts a report and updates it until it is finished, or answers that it is not an emergency.</td></tr>
<tr><td>Data</td><td>Report, status, <b>advice</b> for the patient</td></tr>
<tr><td>Stimulus</td><td>A phone notification or alarm arrives and the doctor opens the report</td></tr>
<tr><td>Response</td><td>The status changes: Acknowledged, On the way, Completed or Declined. The reporter sees it</td></tr>
<tr><td>Comments</td><td>Only the doctor decides. Declining needs written advice and is possible only before the report is acknowledged.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">34. GuestCare: View monthly statistics and print the report</th></tr>
<tr><td>Actors</td><td>Doctor</td></tr>
<tr><td>Description</td><td>The doctor sees the figures of a month and prints them as a report.</td></tr>
<tr><td>Data</td><td>Cases by type, nationality and room, follow-ups, emergencies, most used medicines</td></tr>
<tr><td>Stimulus</td><td>The doctor chooses a month, or presses "Print report"</td></tr>
<tr><td>Response</td><td>The figures and charts are shown or printed</td></tr>
<tr><td>Comments</td><td>All numbers are calculated from the saved data.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">35. GuestCare: Set clinic hours</th></tr>
<tr><td>Actors</td><td>Doctor</td></tr>
<tr><td>Description</td><td>The doctor sets the opening hours and the phone number for emergencies.</td></tr>
<tr><td>Data</td><td>Morning and evening hours, doctor's name and phone number</td></tr>
<tr><td>Stimulus</td><td>The doctor saves the clinic settings</td></tr>
<tr><td>Response</td><td>The new hours are shown in the booking form and used for bookings</td></tr>
<tr><td>Comments</td><td>Full or half hours only. The two periods must not overlap.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">36. GuestCare: Resolve staff password requests</th></tr>
<tr><td>Actors</td><td>Doctor</td></tr>
<tr><td>Description</td><td>The doctor helps a doctor or nurse who forgot the password.</td></tr>
<tr><td>Data</td><td>Staff account, temporary password</td></tr>
<tr><td>Stimulus</td><td>The doctor opens a waiting request and presses reset</td></tr>
<tr><td>Response</td><td>A temporary password is shown <b>once</b></td></tr>
<tr><td>Comments</td><td>Only for clinic staff. Guests and employees are helped by the hotel. The password must be changed at the next sign-in.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">37. GuestCare: Review clinical decision support</th></tr>
<tr><td>Actors</td><td>Doctor</td></tr>
<tr><td>Description</td><td>The system compares the findings with its rules and suggests possible diagnoses and tests. The doctor decides.</td></tr>
<tr><td>Data</td><td>Complaints, findings, <b>vital signs</b>, patient's risk factors</td></tr>
<tr><td>Stimulus</td><td>The doctor enters findings in the visit form</td></tr>
<tr><td>Response</td><td>Suggestions with the reason, missing information, limits and source</td></tr>
<tr><td>Comments</td><td>The doctor accepts, edits or rejects each one. Nothing is confirmed or ordered automatically. Rules not approved by a doctor run only in demo mode with made-up patients.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">38. GuestCare: Review medication safety checks</th></tr>
<tr><td>Actors</td><td>Doctor</td></tr>
<tr><td>Description</td><td>The system checks each medicine for this patient, for example against allergies.</td></tr>
<tr><td>Data</td><td><b>Medicines, allergies</b>, other medicines, pregnancy</td></tr>
<tr><td>Stimulus</td><td>The doctor adds, changes or removes a medicine</td></tr>
<tr><td>Response</td><td>Warnings next to the medicine, or "check incomplete"</td></tr>
<tr><td>Comments</td><td>The doctor must confirm to continue; a critical warning also needs a written reason.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">39. GuestCare: Review possible illness clusters</th></tr>
<tr><td>Actors</td><td>Doctor</td></tr>
<tr><td>Description</td><td>The system shows when more similar cases than usual appear in one place.</td></tr>
<tr><td>Data</td><td>Number of cases, type of illness, hotel, room, dates</td></tr>
<tr><td>Stimulus</td><td>The doctor opens the monthly statistics</td></tr>
<tr><td>Response</td><td>A list of <b>possible</b> clusters and what to check</td></tr>
<tr><td>Comments</td><td>It is a sign to look closer, not proof of an outbreak. The limits are experimental.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">40. GuestCare: Review / approve DSS rules</th></tr>
<tr><td>Actors</td><td>Doctor</td></tr>
<tr><td>Description</td><td>The doctor reads the decision support rules and approves, rejects or changes them.</td></tr>
<tr><td>Data</td><td>Rule, source, version, status, comment</td></tr>
<tr><td>Stimulus</td><td>The doctor opens the rule list and presses a decision</td></tr>
<tr><td>Response</td><td>The new status is saved in the history of the rule</td></tr>
<tr><td>Comments</td><td>A changed rule needs a new approval.</td></tr>
</table>

<table class="uc">
<tr><th colspan="2">41. GuestCare: Read Medical Updates</th></tr>
<tr><td>Actors</td><td>Doctor</td></tr>
<tr><td>Description</td><td>The doctor reads new medical news, research and conferences.</td></tr>
<tr><td>Data</td><td>Title, date, source, link</td></tr>
<tr><td>Stimulus</td><td>The doctor opens "Medical Updates", searches or filters</td></tr>
<tr><td>Response</td><td>The list is shown with links to the original pages</td></tr>
<tr><td>Comments</td><td>If a source does not answer, the saved items stay. Updates never change a rule.</td></tr>
</table>
