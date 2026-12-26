// =============================================================
//  guestDirectory – the ONLY door from the hotel's data to the clinic in demo mode (same rule as the backend's
//  exchange.HotelGuestDirectory, V38). The clinic learns a guest's name and room number, nothing else: no date of birth,
//  passport, phone, stay dates or family relation. ref = a random-looking reference without a meaning for the clinic.
// =============================================================
import { getCurrentUser, getLocalPatientAccounts, loadRooms, normalRoom } from './auth';
import { guestsInRoom } from './stayStore';

const nameAndRoom = (stay) => ({ ref: `STAY-${stay.id}`, name: stay.guestName, room: stay.room });

/** The people in a room now: [{ ref, name, room }]. */
export const peopleInRoom = (roomId) => {
  const id = normalRoom(roomId);
  return loadRooms().some((r) => r.roomId === id && r.active) ? guestsInRoom(id).map(nameAndRoom) : [];
};

/** The people behind the signed-in portal login: everybody in the room, or one resort employee. */
export function peopleOfMyLogin() {
  const user = getCurrentUser();
  if (user?.role !== 'patient') return [];
  if (user.roomId) return peopleInRoom(user.roomId);
  const account = getLocalPatientAccounts().find((a) => a.username === user.username);
  return account ? [{ ref: `EMP-${account.username}`, name: account.name, room: account.housingRoom || '' }] : [];
}

/** Is this person still a guest (or an employee with a login)? */
export const isPresent = (ref) => (String(ref).startsWith('EMP-')
  ? getLocalPatientAccounts().some((a) => `EMP-${a.username}` === ref)
  : loadRooms().filter((r) => r.active).some((r) => guestsInRoom(r.roomId).some((s) => `STAY-${s.id}` === ref)));
