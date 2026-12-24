// =============================================================
//  Hotel connection (owner: Menna). The HOTEL – not the clinic – opens and closes the guests'
//  room logins: when the reception checks a room in, the hotel's system sends EVERYBODY in the room
//  (main guest + companions; children get the main guest as guardian). Doctors and nurses cannot check
//  anyone in or out.
//
//  No clinic patient record is made at check-in (user decision, Dec 2026): a hotel guest reaches the clinic
//  only when they use it (roomGuests.js). A guest the clinic already knows (same name + date of birth – e.g.
//  a walk-in treated before) is linked at once, so a follow-up planned at that visit shows in the room login.
//
//  - With REACT_APP_API_URL set: /api/hotel/... (only the "hotel" account may call it).
//  - Demo mode: the same rules, kept in this browser.
//  All functions return a Promise of { ok: true, ... } or { ok: false, message }.
// =============================================================
import { apiFetch, isBackendEnabled, notifyDataChanged } from './api';
import { localISO } from './dates';
import {
  emptyRoom, getCurrentUser, getLocalPatientAccounts, loadRooms, normalRoom, publicRoom, saveLocalPatientAccounts, saveRooms,
  setMustChange, DEMO_USERS,
} from './auth';
import { getPatient, getPatients, savePatient } from './patientStore';
import { isValidPassport, normalPassport } from '../pages/Patients/formOptions';
import { changeStayDeparture, closeStay, guestsInRoom, isChildOn, openRoomStays, openStayOf } from './stayStore';

/** Hotel code (first letters of the room ID) → hotel name. Same names as the patient form. */
export const HOTELS = { SR: 'Sunrise Resort', CB: 'Coral Bay Hotel', DR: 'Desert Rose Hotel' };
export const STAFF_HOUSING = 'Staff housing';

export const hotelOf = (roomId) => HOTELS[String(roomId).split('-')[0].toUpperCase()] || '';

const ROOM_PATTERN = /^[A-Z]{2}-\d{2,4}$/;
const temporaryPassword = () => String(Math.floor(Math.random() * 1000000)).padStart(6, '0');
const sameName = (a, b) => String(a).trim().replace(/\s+/g, ' ').toLowerCase() === String(b).trim().replace(/\s+/g, ' ').toLowerCase();
const fail = (message) => ({ ok: false, message });

/** The hotel of the signed-in reception ("SR", "CB", "DR"); null = the central system, all hotels. */
export const myHotelCode = () => getCurrentUser()?.hotelCode || null;
/** A reception only works on its own hotel's rooms (same rule as HotelService.requireOwnHotel). */
const otherHotel = (roomId) => {
  const code = myHotelCode();
  return code && !normalRoom(roomId).startsWith(`${code}-`) ? `Room ${normalRoom(roomId)} belongs to another hotel.` : null;
};

async function call(request) {
  try {
    const result = await request();
    notifyDataChanged();
    return { ok: true, ...result };
  } catch (error) {
    return fail(error.message);
  }
}

/** The person as the page has it → HotelDtos.Person of the API. */
const personToApi = (p) => ({
  fullName: p.name, dateOfBirth: p.dateOfBirth, sex: String(p.gender || '').toUpperCase(), nationality: p.nationality,
  phone: p.phone || null, address: p.address || null, language: p.language || null, passportNumber: p.noPassport ? null : p.passport?.trim() || null,
  noPassportReason: p.noPassport ? p.noPassportReason?.trim() || null : null,
  email: p.email?.trim() || null, // optional: own PIN codes; without it they go to a family member's e-mail
});

function checkPerson(p, phoneRequired = false) {
  if (!p.name?.trim() || !p.dateOfBirth || !p.gender || !p.nationality?.trim()) {
    return 'Enter the full name, date of birth, sex and nationality.';
  }
  if (p.noPassport) { // the no-passport exception: a reason and a phone number instead
    if (!String(p.noPassportReason || '').trim()) return `Write why ${p.name.trim()} has no passport / ID.`;
    if (!p.phone) return `Enter a phone number for ${p.name.trim()} (no passport / ID).`;
  } else {
    if (!String(p.passport || '').trim()) return 'Enter the passport / ID number – or tick "No passport / ID".';
    if (!isValidPassport(p.passport)) return 'The passport / ID number must have 5 to 20 letters or digits.';
  }
  if (p.dateOfBirth > localISO()) return 'The date of birth cannot be in the future.';
  if (p.phone && !/^\+\d{1,4} \d{6,12}$/.test(p.phone)) return 'The phone number must look like +20 1001234567.';
  if (phoneRequired && !p.phone) return 'The employee needs a phone number (it is the username).';
  return null;
}

/** A patient the clinic already knows: the same passport, or the same type, date of birth and name. */
const findKnown = (person, type) => {
  const passport = normalPassport(person.passport);
  return getPatients().find((p) => p.patientType === type && passport && normalPassport(p.passport) === passport)
    || getPatients().find((p) => p.patientType === type && p.dateOfBirth === person.dateOfBirth && sameName(p.name, person.name));
};

/** Every room of the three hotels: { roomId, occupied, guestName (main guest), guests: [{ name, child }], guestCount, checkInDate, checkOutDate }. */
export async function hotelRooms() {
  if (isBackendEnabled()) {
    try {
      return await apiFetch('/api/hotel/rooms');
    } catch {
      return [];
    }
  }
  const code = myHotelCode();
  return loadRooms().filter((room) => !code || room.roomId.startsWith(`${code}-`)).map((room) => {
    const inRoom = room.active ? guestsInRoom(room.roomId) : [];
    return {
      ...publicRoom(room), guests: inRoom.map((s) => ({ name: s.guestName, child: isChildOn(s.dateOfBirth, s.arrivalDate) })),
      guestCount: inRoom.length, checkInDate: inRoom[0]?.arrivalDate || null,
    };
  });
}

/**
 * The reception checks a room in: guest = the main guest (an adult, phone needed), companions = everybody else in the
 * room (partner, children…; children get the main guest as parent / guardian). Person = { name, dateOfBirth, gender,
 * nationality, phone, address, language }. No clinic patient records are made: the clinic sees a guest only when they
 * use the clinic (roomGuests.js). A guest the clinic already knows is linked at once.
 * Returns { ok, roomId, hotel, guestName, guests, knownToClinic, checkOutDate, temporaryPassword? }.
 */
export async function hotelCheckIn({ roomId, guest, companions = [], arrivalDate, departureDate, password = '', email = '' }) {
  const id = normalRoom(roomId);
  const today = localISO();
  const people = [guest, ...companions];
  for (const person of people) {
    const problem = checkPerson(person);
    if (problem) return fail(people.length > 1 ? `${person.name?.trim() || 'A guest'}: ${problem}` : problem);
  }
  if (!String(guest.phone || '').trim()) {
    return fail("The guest's phone number is needed: the clinic calls it back, and the guest uses it to get a new room password.");
  }
  if (!ROOM_PATTERN.test(id)) return fail('Room must look like SR-214.');
  if (otherHotel(id)) return fail(otherHotel(id));
  if (!hotelOf(id)) return fail(`Unknown hotel code in ${id} – use ${Object.keys(HOTELS).join(', ')}.`);
  if (!arrivalDate || !departureDate) return fail('Enter the arrival and the departure date.');
  if (arrivalDate > today) return fail('The guest is checked in on the arrival day, not before.');
  if (departureDate < today) return fail('The departure date is in the past.');
  if (departureDate < arrivalDate) return fail('The departure date cannot be before the arrival date.');
  if (password && password.length < 4) return fail('The password needs at least 4 characters.');
  if (isChildOn(guest.dateOfBirth, arrivalDate)) {
    return fail('The main guest must be an adult (18 or older). Children are checked in with their parent.');
  }
  const twice = people.find((p, i) => people.findIndex((q) => sameName(q.name, p.name) && q.dateOfBirth === p.dateOfBirth) !== i);
  if (twice) return fail(`${twice.name.trim()} is entered twice.`);
  const withPassport = people.filter((p) => !p.noPassport);
  const samePassport = withPassport.find((p, i) => withPassport.findIndex((q) => normalPassport(q.passport) === normalPassport(p.passport)) !== i);
  if (samePassport) return fail(`The passport / ID number ${normalPassport(samePassport.passport)} is entered twice.`);

  if (isBackendEnabled()) {
    return call(() => apiFetch('/api/hotel/check-in', {
      method: 'POST',
      body: {
        roomId: id, guest: personToApi(guest), companions: companions.map(personToApi), arrivalDate, departureDate,
        password: password || null, email: email.trim() || null,
      },
    }));
  }

  const rooms = loadRooms();
  let room = rooms.find((r) => r.roomId === id);
  if (!room) { // the hotel knows its rooms: a room the clinic had not seen gets its account now
    room = emptyRoom({ roomId: id });
    rooms.push(room);
  }
  if (room.active) return fail(`Room ${id} is still occupied by ${room.guestName} – check the guests out first.`);
  const elsewhere = people.map((p) => openStayOf(p.name, p.dateOfBirth, p.noPassport ? '' : p.passport)).find(Boolean);
  if (elsewhere) return fail(`${elsewhere.guestName} is already checked in to room ${elsewhere.room}.`);

  const hotel = hotelOf(id);
  // guests the clinic already knows are linked at once (their history and planned follow-ups go with them)
  const knownToClinic = [];
  const linked = people.map((p) => {
    const known = findKnown(p, 'Guest');
    if (!known) return { ...p, patientId: null };
    savePatient({
      ...known, nationality: p.nationality.trim(), phone: p.phone || known.phone || guest.phone, address: p.address || known.address || '',
      language: p.language || known.language || '', patientType: 'Guest', placeOfStay: hotel, room: id.split('-')[1],
      passport: p.noPassport ? known.passport || '' : normalPassport(p.passport),
      noPassportReason: p.noPassport && !known.passport ? p.noPassportReason.trim() : '',
      arrivalDate, departureDate,
    });
    knownToClinic.push(known.name);
    return { ...p, patientId: known.id };
  });
  const generated = password ? null : temporaryPassword();
  setMustChange(id, false);
  // Demo mode only: kept in this browser. With the backend the password is stored as a BCrypt hash.
  Object.assign(room, {
    guestName: guest.name.trim(), password: password || generated, checkOutDate: departureDate, active: true,
    checkInId: `${id}-${Date.now()}`,
  });
  saveRooms(rooms);
  const opened = openRoomStays({ roomId: id, hotel, arrivalDate, plannedDeparture: departureDate, people: linked });
  notifyDataChanged();
  return {
    ok: true, roomId: id, hotel, guestName: room.guestName, guests: opened.map((s) => s.guestName), knownToClinic,
    checkOutDate: departureDate, temporaryPassword: generated,
  };
}

/** The guests leave: the room login stops at once and the room is free. */
export async function hotelCheckOut(roomId) {
  const id = normalRoom(roomId);
  if (otherHotel(id)) return fail(otherHotel(id));
  if (isBackendEnabled()) return call(() => apiFetch(`/api/hotel/rooms/${encodeURIComponent(id)}/check-out`, { method: 'POST' }));

  const rooms = loadRooms();
  const index = rooms.findIndex((r) => r.roomId === id);
  if (index < 0) return fail(`Unknown room ${id}.`);
  const today = localISO();
  // the stays are kept as checked-out guests, nothing is deleted; clinic patients who left early get the new date
  closeStay(id).filter((s) => s.patientId != null).forEach((s) => {
    const patient = getPatient(s.patientId);
    if (patient && (!patient.departureDate || patient.departureDate > today)) savePatient({ ...patient, departureDate: today });
  });
  rooms[index] = emptyRoom(rooms[index]);
  saveRooms(rooms);
  notifyDataChanged();
  return { ok: true, roomId: id };
}

/** The stay is extended or shortened: the room login works until the end of the new day. */
export async function hotelChangeDeparture(roomId, departureDate) {
  const id = normalRoom(roomId);
  if (!departureDate) return fail('Enter the new departure date.');
  if (otherHotel(id)) return fail(otherHotel(id));
  if (departureDate < localISO()) return fail('The departure date is in the past.');
  if (isBackendEnabled()) {
    return call(() => apiFetch(`/api/hotel/rooms/${encodeURIComponent(id)}/departure`, { method: 'POST', body: { departureDate } }));
  }
  const rooms = loadRooms();
  const room = rooms.find((r) => r.roomId === id && r.active);
  if (!room) return fail(`Room ${id} is empty.`);
  room.checkOutDate = departureDate;
  saveRooms(rooms);
  changeStayDeparture(room.roomId, departureDate).filter((s) => s.patientId != null).forEach((s) => {
    const patient = getPatient(s.patientId);
    if (patient) savePatient({ ...patient, departureDate });
  });
  notifyDataChanged();
  return { ok: true, roomId: id, checkOutDate: departureDate };
}

/**
 * A new temporary room password (new guest, or the guest forgot it at the desk) – shown once; the guest chooses an
 * own one at the next sign-in. Returns { ok, roomId, guestName, temporaryPassword }.
 */
/**
 * A guest without e-mail forgot their PIN and is at the desk: after checking the passport / ID, a new single-use PIN
 * code (shown once). Only this guest's PIN changes. Needs the clinic server.
 */
export async function hotelNewPinCode(stayId) {
  if (!isBackendEnabled()) return fail('A new PIN code needs the clinic server.');
  return call(() => apiFetch(`/api/hotel/guests/${encodeURIComponent(stayId)}/pin-code`, { method: 'POST' }));
}

export async function hotelNewRoomPassword(roomId) {
  const id = normalRoom(roomId);
  if (otherHotel(id)) return fail(otherHotel(id));
  if (isBackendEnabled()) return call(() => apiFetch(`/api/hotel/rooms/${encodeURIComponent(id)}/password`, { method: 'POST' }));
  const rooms = loadRooms();
  const room = rooms.find((r) => r.roomId === id && r.active);
  if (!room) return fail(`Room ${id} is empty.`);
  room.password = temporaryPassword();
  saveRooms(rooms);
  setMustChange(id, true);
  const main = guestsInRoom(id).find((s) => s.mainGuest && s.phone) || guestsInRoom(id).find((s) => s.phone);
  return { ok: true, roomId: id, guestName: room.guestName, temporaryPassword: room.password,
    email: main?.email || null, language: main?.language || null, emailSent: false };
}

/**
 * A resort employee gets a portal account: username = phone number without spaces, temporary 6-digit password.
 * Returns { ok, patientId, name, newPatientRecord, username, temporaryPassword }.
 */
export async function hotelRegisterEmployee({ person, housing = STAFF_HOUSING, room = '' }) {
  const problem = checkPerson(person, true);
  if (problem) return fail(problem);
  if (isBackendEnabled()) {
    return call(() => apiFetch('/api/hotel/employees', {
      method: 'POST', body: { person: personToApi(person), housing: housing || null, room: room || null },
    }));
  }

  const username = person.phone.replace(/\s+/g, '');
  const accounts = getLocalPatientAccounts();
  const known = findKnown(person, 'Staff');
  if (known && accounts.some((a) => String(a.patientId) === String(known.id))) {
    return fail(`${known.name} already has a portal account.`);
  }
  if ([...DEMO_USERS, ...accounts].some((a) => a.username === username)) {
    return fail(`An account with the phone number ${person.phone} already exists.`);
  }
  const saved = savePatient({
    ...(known || { allergies: '', chronicDiseases: '', currentMedicines: '' }),
    name: known ? known.name : person.name.trim(), dateOfBirth: person.dateOfBirth, gender: person.gender,
    nationality: person.nationality.trim(), phone: person.phone, address: person.address || known?.address || '',
    language: person.language || known?.language || '', patientType: 'Staff', placeOfStay: housing || STAFF_HOUSING, room,
    arrivalDate: '', departureDate: '',
  });
  const password = temporaryPassword();
  // Demo mode only: kept in this browser. With the backend the password is stored as a BCrypt hash.
  saveLocalPatientAccounts([...accounts, { username, password, name: saved.name, role: 'patient', patientId: saved.id }]);
  notifyDataChanged();
  return { ok: true, patientId: saved.id, name: saved.name, newPatientRecord: !known, username, temporaryPassword: password };
}
