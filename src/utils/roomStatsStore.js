// =============================================================
//  The clinic's statistics per hotel room (owner: Hagar; doctor and hotel – a reception: its own hotel only). Backend on: GET /api/statistics/rooms.
//  Only the clinic's own data: rooms its registered patients stayed in, and their visits, emergencies and appointments on
//  those days. Nothing about other hotel guests. Counts only: a room is often one family, so no names and no diagnoses.
//  Demo mode: the same rule on the clinic data in this browser.
// =============================================================
import { useEffect, useState } from 'react';
import { apiFetch, isBackendEnabled } from './api';
import useClinicData from './useClinicData';
import { localISO } from './dates';
import { getCurrentUser } from './auth';
import { getEncounters } from './encounterStore';
import { getFollowUps } from './followUpStore';
import { getEmergencyAlerts } from './emergencyStorage';
import { getPatient } from './patientStore';
import { clinicStays } from './roomGuests';

/**
 * stays = the clinic's own notes [{ patientId, room, hotel, from, to }].
 * [{ room, hotel, clinicPatients, visits, emergencies, appointments, missed }] – busiest rooms first.
 */
export function buildRoomStats(month, { stays, encounters, followUps, emergencies }) {
  const [y, m] = month.split('-').map(Number);
  const first = `${month}-01`;
  const last = localISO(new Date(y, m, 0));
  const inMonth = stays.filter((s) => s.from <= last && s.to >= first);
  const rooms = new Map();
  inMonth.forEach((s) => {
    const r = rooms.get(s.room) || { room: s.room, hotel: s.hotel, patients: new Set(), visits: 0, emergencies: 0, appointments: 0, missed: 0 };
    r.patients.add(String(s.patientId));
    rooms.set(s.room, r);
  });
  const roomOf = (patientId, day) => {
    if (patientId == null || !day || day < first || day > last) return null;
    const stay = inMonth.find((s) => String(s.patientId) === String(patientId) && s.from <= day && day <= s.to);
    return stay ? rooms.get(stay.room) : null;
  };
  encounters.forEach((e) => { const r = roomOf(e.patientId, e.date); if (r) r.visits += 1; });
  emergencies.forEach((a) => { const r = roomOf(a.reporterPatientId, a.date); if (r) r.emergencies += 1; });
  followUps.filter((f) => !['Declined', 'Cancelled'].includes(f.status)).forEach((f) => {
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
  if (isBackendEnabled()) {
    try {
      return await apiFetch(`/api/statistics/rooms?month=${encodeURIComponent(month)}`);
    } catch {
      return null;
    }
  }
  const stays = clinicStays().filter((l) => l.room).map((l) => {
    const patient = getPatient(l.patientId);
    return { patientId: l.patientId, room: l.room, hotel: patient?.placeOfStay || '', from: l.since, to: patient?.departureDate || localISO() };
  });
  const hotelCode = getCurrentUser()?.hotelCode;
  return buildRoomStats(month, { stays, encounters: getEncounters(), followUps: getFollowUps(), emergencies: getEmergencyAlerts() })
    .filter((r) => !hotelCode || r.room.startsWith(`${hotelCode}-`));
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
