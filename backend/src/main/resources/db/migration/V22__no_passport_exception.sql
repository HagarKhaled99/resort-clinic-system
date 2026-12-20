-- No-passport exception (owner: Hagar; feedback Dec 2026). The passport / ID number stays required, but the hotel
-- desk (or the clinic) can register a person without one – a small child on a parent's passport, a lost passport…
-- Then a reason is required and the person is identified by full name + phone number.
-- NULL = normal case (the passport number is filled in).
ALTER TABLE patients ADD COLUMN no_passport_reason VARCHAR(200);
ALTER TABLE guest_stays ADD COLUMN no_passport_reason VARCHAR(200);
