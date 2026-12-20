// =============================================================
//  Statistics per hotel room (owner: Hagar; feedback Dec 2026). Backend on: GET /api/statistics/rooms (doctor) or
//  GET /api/hotel/statistics/rooms (hotels – a reception gets its own hotel's rooms only). Demo mode: the same rule
//  on the data in this browser – every visit, emergency and appointment counts for the room the guest was in that day.
//  Counts only: a room is often one family, so no names and no diagnoses.
// =============================================================
import { useEffect, useState } from 'react';
import { apiFetch, isBackendEnabled } from './api';
import { getCurrentUser } from './auth';
import useClinicData from './useClinicData';
import { listStays } from './stayStore';
import { getEncounters } from './encounterStore';
import { getFollowUps } from './followUpStore';
import { getEmergencyAlerts } from './emergencyStorage';
import { HOTELS } from './hotel';

const monthEnd = (month) => {
  const [y, m] = month.split('-').map(Number);
  return new Date(y, m, 0).getDate();
};

/** [{ room, hotel, guests, clinicPatients, visits, emergencies, appointments, missed }] – busiest rooms first. */
export function buildRoomStats(month, { stays, encounters, followUps, emergencies }, hotel = null) {
  const first = `${month}-01`;
  const last = `${month}-${String(monthEnd(month)).padStart(2, '0')}`;
  const until = (s) => (s.checkedOutAt ? s.checkedOutAt.slice(0, 10) : s.plannedDeparture);
  const inMonth = stays.filter((s) => s.arrivalDate <= last && until(s) >= first && (!hotel || s.hotel === hotel));
  const rooms = new Map();
  inMonth.forEach((s) => {
    const r = rooms.get(s.room) || { room: s.room, hotel: s.hotel, guests: 0, patients: new Set(),
      visits: 0, emergencies: 0, appointments: 0, missed: 0 };
    r.guests += 1;
    if (s.patientId != null) r.patients.add(String(s.patientId));
    rooms.set(s.room, r);
  });
  const roomOf = (patientId, day) => {
    if (patientId == null || !day || day < first || day > last) return null;
    const stay = inMonth.find((s) => String(s.patientId) === String(patientId) && s.arrivalDate <= day && day <= until(s));
    return stay ? rooms.get(stay.room) : null;
  };
  encounters.forEach((e) => { const r = roomOf(e.patientId, e.date); if (r) r.visits += 1; });
  emergencies.forEach((a) => { const r = roomOf(a.reporterPatientId, a.date); if (r) r.emergencies += 1; });
  followUps.filter((f) => f.status !== 'Declined').forEach((f) => {
    const r = roomOf(f.patientId, f.date);
    if (!r) return;
    r.appointments += 1;
    if (f.status === 'Missed') r.missed += 1;
  });
  return [...rooms.values()]
    .map(({ patients, ...r }) => ({ ...r, clinicPatients: patients.size }))
    .sort((a, b) => b.visits - a.visits || b.emergencies - a.emergencies || a.room.localeCompare(b.room));
}

export async function loadRoomStats(month) {
  const me = getCurrentUser();
  const hotelAccount = me?.role === 'hotel';
  if (isBackendEnabled()) {
    try {
      const path = hotelAccount ? '/api/hotel/statistics/rooms' : '/api/statistics/rooms';
      return await apiFetch(`${path}?month=${encodeURIComponent(month)}`);
    } catch {
      return null;
    }
  }
  const stays = await listStays('all', { everyone: true });
  const ownHotel = hotelAccount && me?.hotelCode ? HOTELS[me.hotelCode] || null : null;
  return buildRoomStats(month, { stays, encounters: getEncounters(), followUps: getFollowUps(), emergencies: getEmergencyAlerts() }, ownHotel);
}

/** undefined while loading, null when the database cannot be reached, otherwise the list of rooms. */
export function useRoomStats(month) {
  const version = useClinicData();
  const [loaded, setLoaded] = useState({ month: null, rooms: undefined });
  useEffect(() => {
    let live = true;
    loadRoomStats(month).then((rooms) => live && setLoaded({ month, rooms }));
    return () => { live = false; };
  }, [month, version]);
  return loaded.month === month ? loaded.rooms : undefined;
}
