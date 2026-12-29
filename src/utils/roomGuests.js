// =============================================================
//  roomGuests – the people behind a portal login, and how they become clinic patients (owner: Hagar; V38 + backend/portal).
//
//  The hotel only tells the clinic the NAME and the ROOM of a guest. Everything else (date of birth, phone, passport …) the
//  patient tells the clinic when they register for care – in the portal, or with the nurse. Registering always makes a NEW
//  record: name + room never open or join an existing one; the staff compare look-alikes themselves.
//  The PIN belongs to the clinic: the hotel can open a room login, but never a medical record.
//
//  Person: { ref, name, room, hotel, patientId (null = not registered), registered, child, guardianPatientId, pinSet }
//  Demo mode (no server): the same rules in this browser, without the PIN (the data never leaves this browser).
// =============================================================
import { apiFetch, isBackendEnabled, keepIdentity, keptIdentity, notifyDataChanged, setIdentityToken } from './api';
import { getCurrentUser, normalRoom } from './auth';
import { ageFromDob } from './age';
import { localISOInDays } from './dates';
import { getPatient, savePatient } from './patientStore';
import { isPresent, peopleInRoom, peopleOfMyLogin } from './guestDirectory';

const LINKS_KEY = 'clinicPatientStays'; // the clinic's own note: which patient is behind which reference (patient_stays)
const HOTEL_OF = { SR: 'Sunrise Resort', CB: 'Coral Bay Hotel', DR: 'Desert Rose Hotel' }; // resort places, public knowledge

const demoLinks = () => {
  try {
    const saved = JSON.parse(localStorage.getItem(LINKS_KEY));
    if (Array.isArray(saved)) return saved;
  } catch {
    // fall back to the demo link
  }
  return [{ ref: 'STAY-2', patientId: 1, room: 'SR-214', since: localISOInDays(-4) }]; // Anna Müller registered on arrival
};
const saveLinks = (links) => localStorage.setItem(LINKS_KEY, JSON.stringify(links));

/** Demo mode: the clinic's own list of patients with a room login (for the clinic's room statistics). */
export const clinicStays = () => demoLinks();

const withRecord = ({ ref, name, room }) => {
  const patient = getPatient(demoLinks().find((l) => l.ref === ref)?.patientId);
  return {
    ref, name, room, hotel: HOTEL_OF[String(room).split('-')[0]] || '', patientId: patient?.id ?? null, registered: Boolean(patient),
    child: Boolean(patient?.dateOfBirth) && ageFromDob(patient.dateOfBirth) < 18, guardianPatientId: patient?.guardianPatientId ?? null, pinSet: false,
  };
};

// ---------- Portal (room login, or one resort employee) ----------

/** Demo mode: everybody behind my login right away (the first screen is drawn with them); backend on: [] until loaded. */
export const roomGuestsNow = () => (isBackendEnabled() ? [] : peopleOfMyLogin().map(withRecord));

/** Everybody behind my login. */
export async function loadRoomGuests() {
  return isBackendEnabled() ? apiFetch('/api/room/guests') : roomGuestsNow();
}

const verified = (res) => {
  setIdentityToken(res.token);
  const identity = { patientId: res.patientId, readable: res.readablePatientIds || [], expiresInMinutes: res.expiresInMinutes, alone: Boolean(res.alone) };
  keepIdentity(identity.alone ? { ...identity, token: res.token } : null);
  return identity;
};

/**
 * This person registers for care. details = { dateOfBirth, gender, nationality, phone, email, language, passport,
 * noPassportReason, address, arrivalDate, departureDate, travelCompany, guidePhone, pin }. Returns { patientId, identity } – identity is null for a child (the guardian's
 * PIN opens the child's records), in demo mode, and when a verification code was sent by e-mail (codeSent).
 */
export async function registerForCare(person, details) {
  if (isBackendEnabled()) {
    const res = await apiFetch(`/api/room/guests/${encodeURIComponent(person.ref)}/register`, { method: 'POST', body: {
      dateOfBirth: details.dateOfBirth, sex: String(details.gender).toUpperCase(), nationality: details.nationality,
      phone: details.phone || null, email: details.email || null, language: details.language || null,
      passportNumber: details.passport || null, noPassportReason: details.passport ? null : details.noPassportReason || null,
      address: details.address || null, arrivalDate: details.arrivalDate || null, departureDate: details.departureDate || null,
      travelCompany: details.travelCompany || null, tourGuidePhone: details.guidePhone || null, pin: details.pin || null,
    } });
    return { patientId: res.patientId, identity: res.identity ? verified(res.identity) : null, codeSent: Boolean(res.codeSent) };
  }
  const people = roomGuestsNow();
  const me = people.find((p) => p.ref === person.ref);
  if (!me) throw new Error('This person does not belong to your login.');
  if (me.registered) throw new Error(`${me.name} is already registered at the clinic.`);
  const guardian = ageFromDob(details.dateOfBirth) < 18 ? people.find((p) => p.registered && !p.child) : null;
  if (ageFromDob(details.dateOfBirth) < 18 && !guardian) throw new Error('A child is registered by a parent or guardian: register yourself first.');
  const employee = !getCurrentUser()?.roomId;
  const { pin: _notKept, ...record } = details;
  const saved = savePatient({
    allergies: '', chronicDiseases: '', currentMedicines: '', ...record, name: me.name, patientType: employee ? 'Staff' : 'Guest',
    placeOfStay: employee ? 'Staff housing' : me.hotel, room: String(me.room).split('-').pop(), guardianPatientId: guardian?.patientId ?? null,
  });
  saveLinks([...demoLinks(), { ref: me.ref, patientId: saved.id, room: me.room, since: localISOInDays(0) }]);
  notifyDataChanged();
  return { patientId: saved.id, identity: null };
}

// ---------- Who is reading? (the personal PIN of the clinic) ----------

/** The portal asks for the PIN whenever there is a server (demo mode keeps its data in this browser). */
export const needsIdentity = () => isBackendEnabled();

const identityUrl = (ref) => `/api/room/guests/${encodeURIComponent(ref)}/identity`;

/** The person enters their PIN. Throws ApiError (401 wrong PIN, 409 no PIN yet, 429 locked for 15 minutes). */
export const verifyPin = async (ref, pin) => verified(await apiFetch(identityUrl(ref), { method: 'POST', body: { pin } }));

/** A new PIN: the clinic's one-time code and the date of birth on the clinic's record. */
export const setUpPin = async (ref, { code, dateOfBirth, pin }) =>
  verified(await apiFetch(`${identityUrl(ref)}/setup`, { method: 'POST', body: { code, dateOfBirth, pin } }));

/** Forgot the PIN: a one-time code to the e-mail address the clinic has; without e-mail the nurse gets the request. Returns { message }. */
export const forgotPin = (ref, { dateOfBirth }) => apiFetch(`${identityUrl(ref)}/forgot`, { method: 'POST', body: { dateOfBirth } });

/** Leaving the portal page: the token is no longer sent. Somebody alone behind the login is known again on return. */
export const forgetIdentity = () => setIdentityToken(null);

/** Somebody alone behind this login who entered the PIN since signing in, or null. */
export function rememberedIdentity() {
  const kept = isBackendEnabled() ? keptIdentity() : null;
  if (!kept?.token) return null;
  const { token, ...identity } = kept;
  setIdentityToken(token);
  return identity;
}

/** Does the server still accept it? Not after a second person checked in to the room, or after a new PIN. */
export async function identityStillValid(identity) {
  const mine = await apiFetch('/api/patients/mine').catch(() => null); // no connection: decide later
  if (mine === null || mine.some((p) => p.id === identity.patientId)) return true;
  keepIdentity(null);
  return false;
}

// ---------- Clinic desk ----------

/** A walk-in: who is in this room – name and room, nothing else. Returns { ok, roomId, guests } or { ok: false, message }. */
export async function findRoomGuests(roomId) {
  const id = normalRoom(roomId).replace(/^([A-Z]+)[\s-]*(\d+)$/, '$1-$2');
  if (isBackendEnabled()) {
    try {
      return { ok: true, roomId: id, guests: await apiFetch(`/api/rooms/${encodeURIComponent(id)}/guests`) };
    } catch (error) {
      return { ok: false, message: error.message };
    }
  }
  const guests = peopleInRoom(id).map(withRecord).map(({ ref, name, room, patientId }) => ({ ref, name, room, patientId }));
  return guests.length ? { ok: true, roomId: id, guests } : { ok: false, message: `Nobody is checked in to room ${id}.` };
}

/** The staff have this person in front of them: their record is opened by that room login (with the person's PIN). */
export async function linkRoomGuest(patientId, ref) {
  if (isBackendEnabled()) {
    await apiFetch(`/api/patients/${patientId}/room-link`, { method: 'POST', body: { ref } });
    return;
  }
  if (!isPresent(ref)) throw new Error('This guest is not staying in the hotel any more.');
  const links = demoLinks();
  const taken = links.find((l) => l.ref === ref);
  if (taken && String(taken.patientId) !== String(patientId)) throw new Error('This guest is already registered as another patient.');
  if (!taken) saveLinks([...links, { ref, patientId, room: ref.startsWith('STAY-') ? roomOf(patientId) : '', since: localISOInDays(0) }]);
}

const CODE_OF = Object.fromEntries(Object.entries(HOTEL_OF).map(([code, name]) => [name, code]));
/** "SR-214" from the clinic's own record. */
const roomOf = (patientId) => {
  const p = getPatient(patientId);
  return p?.room && CODE_OF[p.placeOfStay] ? `${CODE_OF[p.placeOfStay]}-${p.room}` : p?.room || '';
};

/** Can this patient open the portal now? { active, room, pinSet, guardianPatientId } or null when it cannot be loaded. */
export async function portalAccess(patientId) {
  if (isBackendEnabled()) {
    try {
      return await apiFetch(`/api/patients/${patientId}/portal-access`);
    } catch {
      return null;
    }
  }
  const link = demoLinks().find((l) => String(l.patientId) === String(patientId) && isPresent(l.ref));
  return { active: Boolean(link), room: link?.room || null, pinSet: false, guardianPatientId: getPatient(patientId)?.guardianPatientId ?? null };
}

/** Nurse: who forgot the PIN and has no e-mail – [{ patientId, name, room, requestedAt }]. */
export const pinRequests = async () => (isBackendEnabled() ? apiFetch('/api/pin-requests') : []);

/** Nurse only, after checking the passport / ID: a one-time code for a new PIN, shown once. Returns { ok, code } or { ok: false, message }. */
export async function newPinCode(patientId) {
  if (!isBackendEnabled()) return { ok: false, message: 'PIN codes need the clinic server.' };
  try {
    return { ok: true, ...(await apiFetch(`/api/patients/${patientId}/pin-code`, { method: 'POST' })) };
  } catch (error) {
    return { ok: false, message: error.message };
  }
}
