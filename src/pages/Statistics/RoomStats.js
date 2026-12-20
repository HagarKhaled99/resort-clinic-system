import { useMemo, useState } from 'react';
import { useRoomStats } from '../../utils/roomStatsStore';

export const ROOM_STATS_TEXT = {
  title: 'Statistics per room',
  hint: 'Every visit, emergency and appointment is counted for the room the guest stayed in that day. Counts only – no names or diagnoses.',
  room: 'Room', hotel: 'Hotel', guests: 'Guests', clinicPatients: 'Used the clinic', visits: 'Visits',
  emergencies: 'Emergencies', appointments: 'Appointments', missed: 'Missed', total: 'All rooms',
  search: 'Find a room', onlyActive: 'Only rooms with clinic activity', patients: 'Patients',
  noneClinic: 'No guest from a hotel room used the clinic this month.',
  none: 'No guests stayed in a room this month.', loading: 'Loading the rooms…', error: 'The room figures could not be loaded.',
};

const usedClinic = (r) => r.clinicPatients + r.visits + r.emergencies + r.appointments > 0;

/**
 * The month's figures per hotel room. Hotels' dashboard: every room with a guest. Doctor's Statistics page
 * (clinic = true): only rooms whose guests used the clinic, and no hotel guest counts – a guest is not the
 * clinic's business until they book, send the intake form or report an emergency (user decision, Dec 2026).
 */
export default function RoomStats({ month, text = ROOM_STATS_TEXT, clinic = false }) {
  const all = useRoomStats(month);
  const rooms = clinic && all ? all.filter(usedClinic) : all;
  const [query, setQuery] = useState('');
  const [onlyActive, setOnlyActive] = useState(true);
  const shown = useMemo(() => (rooms || [])
    .filter((r) => clinic || !onlyActive || r.visits + r.emergencies + r.appointments > 0)
    .filter((r) => !query.trim() || r.room.toLowerCase().includes(query.trim().toLowerCase())), [rooms, query, onlyActive, clinic]);
  const sum = (key) => shown.reduce((n, r) => n + r[key], 0);
  return null;
}
