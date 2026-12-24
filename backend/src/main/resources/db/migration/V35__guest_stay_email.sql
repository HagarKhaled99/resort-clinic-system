-- Optional e-mail of a guest, given at the hotel check-in (owner: Hagar). The forgot-password code goes ONLY to this
-- address – never to one typed in the reset form. Empty = the guest has no e-mail (the reception helps in person).
ALTER TABLE guest_stays ADD COLUMN email VARCHAR(120);
