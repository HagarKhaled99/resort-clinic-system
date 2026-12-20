// =============================================================
//  roomGuests – the people in a hotel room (owner: Hagar; same rules as RoomGuestService, Flyway V20).
//
//  One room login is shared by everybody in the room (a mother with her children, two parents and a child…).
//  The hotel registers all of them at check-in, but the CLINIC does not see them: a hotel guest becomes a clinic
//  patient only when they use the clinic –
//    - in the room portal: booking an appointment, sending the intake form, reporting an emergency (startClinicFor)
//    - at the clinic: the nurse looks up the room of a walk-in and registers that person (registerRoomGuest)
//  A guest the clinic already knew (same name + date of birth) keeps their record and history.
//
//  Guest: { stayId, name, dateOfBirth, gender, nationality, language, child, guardianStayId, guardianName, mainGuest,
//           patientId (null = not a clinic patient yet), room, hotel, arrivalDate, departureDate }
// =============================================================
import { apiFetch, isBackendEnabled, notifyDataChanged, setActingPatient, setIdentityToken } from './api';
import { getCurrentUser, normalRoom } from './auth';
import { getPatients, rememberPatientFromApi, savePatient } from './patientStore';
import { guestsInRoom, isChildOn, linkStayPatient } from './stayStore';

const sameName = (a, b) => String(a).trim().replace(/\s+/g, ' ').toLowerCase() === String(b).trim().replace(/\s+/g, ' ').toLowerCase();

export const guestFromApi = (d) => ({
  stayId: d.stayId, name: d.name, dateOfBirth: d.dateOfBirth, gender: d.sex === 'MALE' ? 'Male' : 'Female',
  nationality: d.nationality, language: d.language || '', child: Boolean(d.child), guardianStayId: d.guardianStayId ?? null,
  guardianName: d.guardianName || null, mainGuest: Boolean(d.mainGuest), patientId: d.patientId ?? null,
  room: d.room, hotel: d.hotel, arrivalDate: d.arrivalDate, departureDate: d.departureDate, passport: d.passportNumber || '',
  noPassportReason: d.noPassportReason || '',
});

/** Demo mode: a stay as the backend's RoomGuestDto. */
function guestFromStay(stay, inRoom) {
  const guardian = inRoom.find((s) => s.id === stay.guardianStayId);
  return {
    stayId: stay.id, name: stay.guestName, dateOfBirth: stay.dateOfBirth, gender: stay.gender, nationality: stay.nationality,
    language: stay.language || '', child: isChildOn(stay.dateOfBirth, stay.arrivalDate), guardianStayId: stay.guardianStayId ?? null,
    guardianName: guardian?.guestName || null, mainGuest: Boolean(stay.mainGuest), patientId: stay.patientId ?? null,
    room: stay.room, hotel: stay.hotel, arrivalDate: stay.arrivalDate, departureDate: stay.plannedDeparture,
    passport: stay.passport || '', noPassportReason: stay.noPassportReason || '',
  };
}

const demoGuests = (roomId) => {
  const inRoom = guestsInRoom(roomId);
  return inRoom.map((s) => guestFromStay(s, inRoom));
};

/** Demo mode: the patient record from the hotel's details – or the one the clinic already had. Returns the patient id. */
function demoUseClinic(roomId, guest) {
  const inRoom = guestsInRoom(roomId);
  const stay = inRoom.find((s) => String(s.id) === String(guest.stayId));
  if (!stay) throw new Error(`This person is not checked in to room ${normalRoom(roomId)}.`);
  if (stay.patientId != null) return stay.patientId;
  // a child (or a companion without a phone) is reached through the guardian, else the main guest
  const phone = stay.phone || inRoom.find((s) => s.id === stay.guardianStayId)?.phone || inRoom.find((s) => s.mainGuest)?.phone || '';
  const known = getPatients().find((p) => p.patientType === 'Guest' && stay.passport && p.passport === stay.passport)
    || getPatients().find((p) => p.patientType === 'Guest' && p.dateOfBirth === stay.dateOfBirth && sameName(p.name, stay.guestName));
  const saved = savePatient({
    ...(known || { allergies: '', chronicDiseases: '', currentMedicines: '' }),
    name: known ? known.name : stay.guestName, dateOfBirth: stay.dateOfBirth, gender: stay.gender, nationality: stay.nationality,
    phone: phone || known?.phone || '', address: stay.address || known?.address || '', language: stay.language || known?.language || '',
    patientType: 'Guest', placeOfStay: stay.hotel, room: stay.room.split('-')[1], arrivalDate: stay.arrivalDate,
    departureDate: stay.plannedDeparture, passport: stay.passport || known?.passport || '',
    noPassportReason: stay.passport || known?.passport ? '' : stay.noPassportReason || '',
  });
  linkStayPatient(stay.id, saved.id);
  notifyDataChanged();
  return saved.id;
}

// ---------- Room portal (the room login) ----------

/** Demo mode: everybody in my room right away (the first screen is drawn with them); backend on: [] until loaded. */
export function roomGuestsNow() {
  const roomId = getCurrentUser()?.roomId;
  return !isBackendEnabled() && roomId ? demoGuests(roomId) : [];
}

/** Everybody in my room (main guest first). */
export async function loadRoomGuests() {
  if (isBackendEnabled()) return (await apiFetch('/api/room/guests')).map(guestFromApi);
  const roomId = getCurrentUser()?.roomId;
  return roomId ? demoGuests(roomId) : [];
}

/**
 * This person uses the clinic now (books, sends the intake form, reports an emergency): their patient record is made,
 * or the known one linked. Every change after this is made for them (X-Patient-Id). Returns the patient id.
 */
export async function startClinicFor(guest) {
  let patientId = guest.patientId;
  if (patientId == null) {
    if (isBackendEnabled()) {
      patientId = rememberPatientFromApi(await apiFetch(`/api/room/guests/${guest.stayId}/clinic`, { method: 'POST' })).id;
    } else {
      patientId = demoUseClinic(getCurrentUser()?.roomId, guest);
    }
  }
  setActingPatient(patientId);
  return patientId;
}

// ---------- G2: who is reading? (personal PIN inside the shared room login) ----------

/** Only a room login on the backend needs the PIN (demo mode keeps its data in this browser). */
export const needsIdentity = () => isBackendEnabled() && Boolean(getCurrentUser()?.roomId);

const verified = (res) => {
  setIdentityToken(res.token);
  return { stayId: null, patientId: res.patientId, readable: res.readablePatientIds || [], expiresInMinutes: res.expiresInMinutes };
};

/** The person enters their PIN. Throws ApiError (401 wrong PIN, 409 no PIN yet, 429 locked for 15 minutes). */
export async function verifyPin(stayId, pin) {
  return { ...verified(await apiFetch(`/api/room/guests/${stayId}/identity`, { method: 'POST', body: { pin } })), stayId };
}

/** First time: the reception's one-time setup code, date of birth + passport / ID number (or phone), and the new PIN. */
export async function setUpPin(stayId, { setupCode, dateOfBirth, document, pin }) {
  return {
    ...verified(await apiFetch(`/api/room/guests/${stayId}/identity/setup`, { method: 'POST', body: { setupCode, dateOfBirth, document, pin } })),
    stayId,
  };
}

/** Forgot the PIN: a PERSONAL_PIN_RESET request to the hotel reception (date of birth + passport / ID or phone). */
export async function forgotPin(stayId, { dateOfBirth, document }) {
  return apiFetch(`/api/room/guests/${stayId}/identity/forgot`, { method: 'POST', body: { dateOfBirth, document } });
}

export const forgetIdentity = () => setIdentityToken(null);

// ---------- Clinic: a walk-in from a hotel room ----------

/** Who is in this room (the nurse registers the right person). Returns { ok, guests } or { ok: false, message }. */
export async function findRoomGuests(roomId) {
  const id = normalRoom(roomId).replace(/^([A-Z]+)[\s-]*(\d+)$/, '$1-$2');
  if (isBackendEnabled()) {
    try {
      return { ok: true, roomId: id, guests: (await apiFetch(`/api/rooms/${encodeURIComponent(id)}/guests`)).map(guestFromApi) };
    } catch (error) {
      return { ok: false, message: error.message };
    }
  }
  const guests = demoGuests(id);
  return guests.length ? { ok: true, roomId: id, guests } : { ok: false, message: `Nobody is checked in to room ${id}.` };
}

/** Register a room guest at the clinic (patient record from the hotel's details). Returns { ok, patientId }. */
export async function registerRoomGuest(roomId, guest) {
  try {
    if (isBackendEnabled()) {
      const patient = rememberPatientFromApi(await apiFetch(
        `/api/rooms/${encodeURIComponent(roomId)}/guests/${guest.stayId}/clinic`, { method: 'POST' }));
      return { ok: true, patientId: patient.id };
    }
    return { ok: true, patientId: demoUseClinic(roomId, guest) };
  } catch (error) {
    return { ok: false, message: error.message };
  }
}
