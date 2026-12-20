// =============================================================
//  stayStore – the hotel stays (owner: Menna). Same idea as the table guest_stays (Flyway V13 + V20):
//  one entry per PERSON and stay, opened at check-in and CLOSED (never deleted) at check-out.
//  A room shared by a family has one entry per person (same room, same dates); children have a guardian
//  (the adult who checked in with them). patientId stays null until the person uses the clinic – the clinic
//  does not see hotel guests before that (user decision, Dec 2026).
//  Backend on: read from GET /api/stays (the hotel's check-in / check-out writes them).
//  Demo mode: kept in this browser; hotel.js, roomGuests.js and the automatic check-out in auth.js write them.
//  Entry: { id, patientId, guestName, dateOfBirth, gender, nationality, phone, address, language, mainGuest,
//           guardianStayId, room, hotel, arrivalDate, plannedDeparture, checkedInAt, checkedOutAt, checkOutType }
//  checkOutType: 'HOTEL' (on the departure day) | 'EARLY' (before it) | 'AUTOMATIC' (departure day passed)
// =============================================================
import { apiFetch, isBackendEnabled } from './api';
import { localISO, localISOInDays } from './dates';

const KEY = 'resortClinicStays.v2'; // v2: one entry per person (V20)

const ANNA = { guestName: 'Anna Müller', passport: 'C01X00T47', dateOfBirth: '1992-03-14', gender: 'Female', nationality: 'German', phone: '+49 15122334455', address: '', language: 'de' };
const yearsAgo = (years, monthDay) => `${Number(localISO().slice(0, 4)) - years}-${monthDay}`;

// Demo: Anna Müller is in SR-214 now with her husband and their daughter (as in V10 + V904), and was here last year too (V901)
const seedStays = () => {
  const sr214 = { room: 'SR-214', hotel: 'Sunrise Resort', arrivalDate: localISOInDays(-4), plannedDeparture: localISOInDays(365),
    checkedInAt: `${localISOInDays(-4)}T14:00:00`, checkedOutAt: null, checkOutType: null };
  return [
    {
      id: 1, patientId: 1, ...ANNA, mainGuest: true, guardianStayId: null, room: 'SR-118', hotel: 'Sunrise Resort',
      arrivalDate: localISOInDays(-380), plannedDeparture: localISOInDays(-366),
      checkedInAt: `${localISOInDays(-380)}T15:00:00`, checkedOutAt: `${localISOInDays(-368)}T10:00:00`, checkOutType: 'EARLY',
    },
    { id: 2, patientId: 1, ...ANNA, mainGuest: true, guardianStayId: null, ...sr214 },
    {
      id: 3, patientId: null, guestName: 'Markus Müller', passport: 'C4F7K29M1', dateOfBirth: '1989-06-02', gender: 'Male', nationality: 'German',
      phone: '+49 15198765432', address: '', language: 'de', mainGuest: false, guardianStayId: null, ...sr214,
    },
    {
      id: 4, patientId: null, guestName: 'Lena Müller', passport: 'C9R2L58T3', dateOfBirth: yearsAgo(6, '04-18'), gender: 'Female', nationality: 'German',
      phone: '', address: '', language: 'de', mainGuest: false, guardianStayId: 2, ...sr214,
    },
  ];
};

function load() {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY));
    if (Array.isArray(saved)) return saved;
  } catch {
    // fall back to the demo stays
  }
  return seedStays();
}

const save = (stays) => localStorage.setItem(KEY, JSON.stringify(stays));
const nowLocal = () => `${localISO()}T${new Date().toTimeString().slice(0, 8)}`;
const normalName = (name) => String(name || '').trim().replace(/\s+/g, ' ').toLowerCase();
const openIn = (stays, room) => stays.filter((s) => s.room === room && !s.checkedOutAt)
  .sort((a, b) => Number(Boolean(b.mainGuest)) - Number(Boolean(a.mainGuest)) || a.id - b.id);

/** Under 18 on that day (the arrival day): a child, checked in with a parent. */
export const isChildOn = (dateOfBirth, day = localISO()) => {
  if (!dateOfBirth) return false;
  const [y, m, d] = dateOfBirth.split('-').map(Number);
  return `${String(y + 18).padStart(4, '0')}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}` > day;
};

/** Demo mode: the people in the room now – main guest first. */
export const guestsInRoom = (roomId) => openIn(load(), String(roomId).toUpperCase());

/** Demo mode: the same person (name + date of birth) is checked in somewhere now. */
export const openStayOf = (name, dateOfBirth, passport = '') => load()
  .find((s) => !s.checkedOutAt && ((passport && s.passport && s.passport === normalPassportOf(passport))
    || (s.dateOfBirth === dateOfBirth && normalName(s.guestName) === normalName(name))));
const normalPassportOf = (v) => String(v || '').replace(/[\s-]/g, '').toUpperCase();

/** Demo mode: everybody in the room leaves. automatic = the departure day passed without a check-out. Returns the closed stays. */
export function closeStay(roomId, automatic = false) {
  const stays = load();
  const closing = openIn(stays, String(roomId).toUpperCase());
  closing.forEach((stay) => {
    stay.checkedOutAt = nowLocal();
    stay.checkOutType = automatic ? 'AUTOMATIC' : localISO() < stay.plannedDeparture ? 'EARLY' : 'HOTEL';
  });
  if (closing.length) save(stays);
  return closing;
}

/**
 * Demo mode: check-in of everybody in the room (people[0] = the main guest). Stays still open in the room (the guests
 * before never checked out) are closed first. Children get the main guest as guardian. person.patientId = a guest
 * the clinic already knew (linked at once). Returns the new stays.
 */
export function openRoomStays({ roomId, hotel, arrivalDate, plannedDeparture, people }) {
  const room = String(roomId).toUpperCase();
  closeStay(room, true);
  const stays = load();
  let nextId = Math.max(0, ...stays.map((s) => Number(s.id) || 0)) + 1;
  const opened = [];
  people.forEach((p, index) => {
    const main = index === 0;
    opened.push({
      id: nextId++, patientId: p.patientId ?? null, guestName: p.name.trim(), passport: p.noPassport ? '' : normalPassportOf(p.passport),
      noPassportReason: p.noPassport ? String(p.noPassportReason || '').trim() : '',
      dateOfBirth: p.dateOfBirth, gender: p.gender,
      nationality: p.nationality.trim(), phone: p.phone || '', address: p.address || '', language: p.language || '',
      mainGuest: main, guardianStayId: !main && isChildOn(p.dateOfBirth, arrivalDate) ? opened[0].id : null,
      room, hotel, arrivalDate, plannedDeparture, checkedInAt: nowLocal(), checkedOutAt: null, checkOutType: null,
    });
  });
  save([...stays, ...opened]);
  return opened;
}

/** Demo mode: the person started using the clinic – their stay now points to the patient record. */
export function linkStayPatient(stayId, patientId) {
  const stays = load();
  const stay = stays.find((s) => String(s.id) === String(stayId));
  if (!stay) return null;
  stay.patientId = patientId;
  save(stays);
  return stay;
}

/** Demo mode: the hotel extended or shortened the stay of the room. Returns the changed stays. */
export function changeStayDeparture(roomId, plannedDeparture) {
  const stays = load();
  const open = openIn(stays, String(roomId).toUpperCase());
  open.forEach((stay) => { stay.plannedDeparture = plannedDeparture; });
  if (open.length) save(stays);
  return open;
}

/**
 * status: 'checked-out' (newest first) | 'current' | 'all'. The clinic sees only the stays of its patients (guests who
 * used the clinic); { everyone: true } = the hotel's view. Backend on: from the database (filtered by the role there).
 */
export async function listStays(status = 'all', { everyone = false } = {}) {
  if (isBackendEnabled()) {
    try {
      return await apiFetch(`/api/stays?status=${status}`);
    } catch {
      return [];
    }
  }
  const stays = load().filter((s) => everyone || s.patientId != null)
    .map((s) => ({ ...s, child: isChildOn(s.dateOfBirth, s.arrivalDate) }));
  if (status === 'checked-out') {
    return stays.filter((s) => s.checkedOutAt).sort((a, b) => b.checkedOutAt.localeCompare(a.checkedOutAt));
  }
  if (status === 'current') return stays.filter((s) => !s.checkedOutAt).sort((a, b) => a.room.localeCompare(b.room));
  return [...stays].sort((a, b) => b.checkedInAt.localeCompare(a.checkedInAt));
}
