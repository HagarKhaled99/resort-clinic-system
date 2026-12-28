# Clinical feedback of 26 December 2026 – what was built

This document describes the second round of the doctor's feedback: business rules, permissions, architecture, data flow,
external services and open points. Requirements are in the [SRS](SRS.md), endpoints in [API.md](API.md), tables in
[DATABASE.md](DATABASE.md), decision-support rules in [DSS-PROPOSAL.md](DSS-PROPOSAL.md) (section 12) and test results in the
[QA report](QA-REPORT.md).

## 1. Summary

| Area | What changed |
|---|---|
| Hotel and clinic | Two separate systems. The clinic gets only the **name** and the **room number** of a guest. The hotel sees only the clinic's monthly statistics (since 28 Dec) |
| Registration | Checking in no longer makes a patient. A person registers for care themselves, with their own details |
| PIN | A new or forgotten PIN is set with a **verification code sent to the person's own e-mail address**. The hotel and the reception are not involved |
| Visits | Several main complaints, diagnoses and treatments; suspected and confirmed diagnoses are separate; saved visits can be corrected, and the old version is kept |
| "Other" values | Saved per field and offered again; duplicates and personal data are refused |
| Prescriptions | Medicines from the stock, from a catalogue or typed by hand; an A4 document that the doctor issues and then sends to the patient's portal |
| Decision support | Checks every medicine however it was entered; suggests suspected diagnoses and investigations; always says when a check is incomplete |
| Emergency | Optional map position, confirmed by the reporter |
| Medical Updates | Doctor-only page with headlines from official sources and PubMed |

## 2. Business rules

**Hotel and clinic**
1. A name and a room number are the only personal data that go from the hotel to the clinic. A random reference goes with them, because names repeat and rooms change.
2. Nothing goes from the clinic to the hotel, not even whether a guest is a patient.
3. A clinic record is made or linked only when the person registers for care. Records are never merged by name and room. When a new record looks like an existing one, staff compare the two after checking the document.
4. The hotel resets the **room password**. The clinic alone controls the **personal PIN** that opens medical data.
5. After check-out the portal no longer opens for that guest. The medical record stays with the clinic.

**PIN**
1. With an e-mail address: the code goes to that address. It works once, for 24 hours, together with the date of birth.
2. Without an e-mail address: the person chooses the PIN when they register. If they forget it, the request appears on the **nurse's** dashboard and the nurse gives a code after checking the passport or ID.
3. Five wrong tries lock the person for 15 minutes.
4. If the mail service refuses the e-mail, the page says so. It never claims that a code was sent.
5. Emergency reports never need a PIN.

**Medicines and stock**
1. Only a clinic medicine marked as *dispensed* takes units out of the stock.
2. Correcting a visit changes the stock only by the difference. Printing, issuing or sending never changes it.
3. A medicine that cannot be identified or fully checked shows "Medication safety check incomplete – doctor review required."
4. Saving or issuing with an open critical warning needs the doctor's confirmation and a written reason. The server checks this again.

**Prescription document**
1. Saving a visit publishes nothing. Order: preview → last safety check → issue → send.
2. An issued document never changes. A correction makes a new revision with a reason; the older one is marked as replaced.
3. The patient sees confirmed diagnoses, medicines, approved tests, instructions and the follow-up. They never see suspected diagnoses, notes, warnings, scores, rules or reasons.
4. The signature line stays empty for the doctor to sign.

**Decision support**
1. A suggestion is not a diagnosis and not an order. It reaches the record only when the doctor accepts it.
2. Rules that no physician has approved work only in the demo with made-up patients.
3. Vital signs stay optional. A missing value is shown as missing, never as normal.

## 3. Who may do what

| | Doctor | Nurse | Patient (own PIN) | Hotel | Without login |
|---|---|---|---|---|---|
| Hotel guests, stays, room passwords | – | – | – | ✔ own hotel | – |
| Name and room of the guests in one room | ✔ | ✔ | own room | ✔ | – |
| Register or edit a patient | ✔ | ✔ | registers self or own child | – | – |
| Read medical records | ✔ | ✔ | own and own child's | – | – |
| Visits, diagnoses, investigations | ✔ | reads; records vital signs before the visit | – | – | – |
| Prescription: issue, send, reprint | ✔ | – | reads what was sent | – | – |
| Decision support, rules, reasons | ✔ | – | – | – | – |
| Medical Updates | ✔ | – | – | – | – |
| Follow-ups | ✔ | ✔ | own bookings | – | – |
| Report an emergency | – (receives it) | ✔ | ✔ | – | ✔ |
| Decide on an emergency | ✔ | – | – | – | – |
| See the emergency's position | ✔ | ✔ | own report | – | – |
| Clinic statistics (counts only) | ✔ | – | – | ✔ rooms of the own hotel | – |
| Give a new PIN code | – | ✔ | – | – | – |
| Hotel statistics (guests, nights, nationality) | – | – | – | ✔ own hotel | – |

These rules are enforced in the backend. The pages only hide what a role cannot use.

## 4. Architecture and data flow

![Architecture and data flow](diagrams/guestcare-data-flow.png)

| Layer | How hotel and clinic are kept apart |
|---|---|
| Pages | `/hotel` has its own login and shows hotel data and the clinic's statistics |
| API | `/api/hotel/**` and `/api/stays` only for the role HOTEL; every clinic address refuses that role, except the statistics and the possible clusters (without rooms or patients) |
| Code | Packages `hotel` and `stay` belong to the hotel. The only connection is the interface `exchange.HotelGuestDirectory` with reference, name and room. `ArchitectureBoundaryTests` fails the build when a class crosses the border |
| Database | Schema `hotel` (`guest_stays`, `employees`); clinic tables in `public`. The clinic keeps its own link in `patient_stays` |

**Known limit:** the application still connects with **one** database user, so the database itself would allow a query across both schemas. The border is enforced in the code, the API and the automated test. DATABASE.md describes the next step, two database users.

**Changed connections**

| Before | Now |
|---|---|
| Check-in copied the guest's details into the clinic record | The clinic asks the patient |
| The reception gave the PIN setup code and approved PIN resets | Verification code by e-mail; the nurse helps people without e-mail |
| The hotel saw clinic statistics and follow-up figures | The hotel sees its own check-in figures and the clinic's monthly statistics, counts only (decision of 28 Dec) |
| Staff saw all hotel stays | Staff see the name and room of one room, on request |
| "Visit reports" in the portal | "My Prescriptions": only what the doctor sent |

## 5. External services

| Service | Used for | What is sent | Setup | If it does not answer |
|---|---|---|---|---|
| [RxNav / RxNorm](https://lhncbc.nlm.nih.gov/RxNav/) (U.S. National Library of Medicine) | Medicine search, active ingredients, ATC classes | the medicine name only | none | "check incomplete"; the doctor can still type the medicine |
| WHO, ECDC, EMA, FDA MedWatch | Headlines and events | nothing | none | the stored headlines stay, with the time of the last update |
| [PubMed E-utilities](https://www.ncbi.nlm.nih.gov/books/NBK25501/) | New publications | fixed search words | none | as above |
| [OpenStreetMap](https://www.openstreetmap.org/copyright) tiles | Emergency map | the visible map area | none | the written place is enough |
| [Nominatim](https://operations.osmfoundation.org/policies/nominatim/) | Address of a position | the position, only after pressing "Find the address" | none | the report goes without an address |
| Brevo | Verification codes by e-mail | the address and the code | see [DEPLOYMENT.md](DEPLOYMENT.md) | the page says that no code was sent |

New libraries: `openhtmltopdf-pdfbox` 1.5.0 (PDF) and Leaflet 1.9.4 (map, BSD-2, stored in `src/vendor/leaflet`). The PDF uses the DejaVu fonts; their licence is stored next to them.

## 6. Limits of the medicine data

- RxNorm lists medicines of the U.S. market. Many local brand names are not in it.
- RxNav no longer offers interaction data. Interactions are checked only by the clinic's own rules, which come from product labels.
- A medicine that is not in the stock therefore always shows "check incomplete", even when its ingredient and class are known and no allergy was found.
- The allergy groups follow the WHO ATC classification. How strongly two members of a group cross-react is for a physician to confirm.

## 7. Still open

1. **Physician approval:** no decision-support rule is approved, including the 42 suggestion rules, the two label rules (MED-15, MED-16), the allergy groups and the word list ([DSS-PROPOSAL.md](DSS-PROPOSAL.md), section 13). Outside the demo they stay off.
2. **Sources that refuse automated reading:** NICE guidelines (NG253, NG254, NG255). Three rules without a source stay disabled.
3. **Doctor and clinic details** on the prescription (title, registration number, address, phone) stay empty until the doctor enters them.
4. **Conferences:** the events come from ECDC and EMA. There is no official free source for all medical conferences, so the page does not claim to be complete.
5. **Two database users** for hotel and clinic (section 4).
6. The prescription is in English. Arabic text in the PDF was not tested; names are entered in Latin letters as in the passport.
