# GuestCare – States and stimuli of the state diagrams

The format of the lecture (Chapter 5, "States and stimuli for the microwave oven"): for each state diagram, table (a) describes the **states** and table (b) the **stimuli** (the events that move it from one state to the next). System of 29 December 2026.

## 1. State diagram: an appointment

Diagram: `guestcare-state-appointment`. In the code: `FollowUp`.

**(a) States**

<table class="uc st">
<tr><th>State</th><th>Description</th></tr>
<tr><td>REQUESTED</td><td>The patient asked for an appointment in the portal. The time is kept for them. Staff may move it to another time.</td></tr>
<tr><td>UPCOMING</td><td>The appointment is confirmed, or the clinic planned it. The screen shows it as Upcoming, Today or Overdue; this is calculated from the date.</td></tr>
<tr><td>COMPLETED</td><td>The visit took place. The appointment is linked to the saved visit.</td></tr>
<tr><td>DECLINED</td><td>The staff refused the request. The time is free again.</td></tr>
<tr><td>CANCELLED</td><td>The patient or the clinic cancelled. The time is free again, and the system stores who cancelled.</td></tr>
<tr><td>MISSED</td><td>The patient did not come. The patient may book again once; the old appointment stays MISSED and points to the new one.</td></tr>
</table>

**(b) Stimuli**

<table class="uc st">
<tr><th>Stimulus</th><th>Description</th></tr>
<tr><td>Patient books</td><td>The patient chose a free time in the portal and sent the request.</td></tr>
<tr><td>Clinic plans it</td><td>The doctor or nurse planned a follow-up. It starts as UPCOMING.</td></tr>
<tr><td>Staff confirm</td><td>The doctor or nurse accepted the request.</td></tr>
<tr><td>Staff decline</td><td>The doctor or nurse refused the request.</td></tr>
<tr><td>Patient or clinic cancels</td><td>Somebody cancelled the appointment. The patient can do this only before the visit starts.</td></tr>
<tr><td>Visit saved</td><td>The doctor saved the visit of this appointment. This also works when the request was not confirmed yet.</td></tr>
<tr><td>Staff: did not come</td><td>The staff marked that the patient did not come.</td></tr>
<tr><td>Undo, or new time</td><td>The staff corrected a wrong "did not come" or gave a new time. Not possible after the patient has booked again.</td></tr>
</table>

## 2. State diagram: an emergency report

Diagram: `guestcare-state-emergency`. In the code: `EmergencyAlert`.

**(a) States**

<table class="uc st">
<tr><th>State</th><th>Description</th></tr>
<tr><td>SENT</td><td>The report has arrived. The alarm rings for the doctor.</td></tr>
<tr><td>ACKNOWLEDGED</td><td>The doctor has seen the report. The alarm stops.</td></tr>
<tr><td>ON_THE_WAY</td><td>The doctor is going to the patient. The patient sees this status.</td></tr>
<tr><td>COMPLETED</td><td>The case is closed.</td></tr>
<tr><td>DECLINED</td><td>It was not an emergency. The patient reads the doctor's advice.</td></tr>
</table>

**(b) Stimuli**

<table class="uc st">
<tr><th>Stimulus</th><th>Description</th></tr>
<tr><td>Report sent</td><td>A visitor, a patient or the nurse sent an emergency report.</td></tr>
<tr><td>Doctor saw it</td><td>The doctor confirmed that the report was seen.</td></tr>
<tr><td>Doctor leaves</td><td>The doctor marked that they are on the way.</td></tr>
<tr><td>Case closed</td><td>The doctor finished the case.</td></tr>
<tr><td>Doctor declines + advice</td><td>The doctor refused a new report and wrote advice. Without the advice the system does not accept it.</td></tr>
</table>

## 3. State diagram: a prescription document

Diagram: `guestcare-state-prescription`. In the code: `issued_prescriptions`.

**(a) States**

<table class="uc st">
<tr><th>State</th><th>Description</th></tr>
<tr><td>Preview</td><td>The doctor looks at the prescription before issuing it. It is not stored. The medicines are checked again.</td></tr>
<tr><td>Issued</td><td>The document has a number and a revision, and its content cannot change (FINAL). The patient cannot see it yet.</td></tr>
<tr><td>Sent</td><td>The patient can see it in the portal, marked New.</td></tr>
<tr><td>Read</td><td>The patient opened it. The time is stored.</td></tr>
<tr><td>SUPERSEDED</td><td>A newer revision replaced it. It can still be read, but not sent.</td></tr>
</table>

**(b) Stimuli**

<table class="uc st">
<tr><th>Stimulus</th><th>Description</th></tr>
<tr><td>Visit saved</td><td>The doctor saved a visit with medicines.</td></tr>
<tr><td>Doctor issues</td><td>The doctor confirmed the preview. The system refuses if the visit was changed after the preview.</td></tr>
<tr><td>Doctor sends</td><td>The doctor sent the document to the portal.</td></tr>
<tr><td>Opened</td><td>The patient opened the document.</td></tr>
<tr><td>Sent again</td><td>The doctor sent the same document again. It is marked New again; there is no second copy.</td></tr>
<tr><td>Visit corrected and issued again</td><td>The doctor corrected the visit and issued a new revision. The old document becomes SUPERSEDED.</td></tr>
</table>
