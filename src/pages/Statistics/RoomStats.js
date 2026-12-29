import { useMemo, useState } from 'react';
import { useRoomStats } from '../../utils/roomStatsStore';

/**
 * The clinic's month per hotel room (doctor and hotel; a reception gets only its own hotel; t = its language): the rooms its registered patients stayed in. Other hotel guests are the
 * hotel's business and do not appear here.
 */
const EN = {
  title: 'Statistics per room',
  hint: 'Every visit, emergency and appointment is counted for the room the patient stayed in that day. Emergencies of people without a room or without a clinic record are only in the total above. Counts only – no names or diagnoses.',
  hotelHint: 'Every visit and emergency is counted for the room the patient stayed in that day. Emergencies of people without a room or without a clinic record are only in the total above. Counts only – no names or diagnoses.',
  loading: 'Loading the rooms…', failed: 'The room figures could not be loaded.', none: 'No patient from a hotel room this month.',
  find: 'Find a room', allRooms: 'All rooms', room: 'Room', hotel: 'Hotel',
  patients: 'Patients', visits: 'Visits', emergencies: 'Emergencies', appointments: 'Appointments', missed: 'Missed',
};

/** appointments = false: the hotel sees neither the appointments nor the missed ones (Dec 29, 2026). */
export default function RoomStats({ month, t = EN, appointments = true }) {
  const rooms = useRoomStats(month);
  const [query, setQuery] = useState('');
  const shown = useMemo(() => (rooms || []).filter((r) => r.room.toLowerCase().includes(query.trim().toLowerCase())), [rooms, query]);
  const sum = (key) => shown.reduce((n, r) => n + r[key], 0);
  const COLUMNS = [['clinicPatients', t.patients], ['visits', t.visits], ['emergencies', t.emergencies],
    ...(appointments ? [['appointments', t.appointments], ['missed', t.missed]] : [])];

  return (
    <article className="panel report-table room-stats" aria-label={t.title}>
      <h2>{t.title}</h2>
      <p className="room-stats-hint">{(!appointments && t.hotelHint) || t.hint}</p>
      {rooms === undefined && <p className="empty-note">{t.loading}</p>}
      {rooms === null && <p className="form-error" role="alert">{t.failed}</p>}
      {rooms?.length === 0 && <p className="empty-note">{t.none}</p>}
      {rooms?.length > 0 && (
        <>
          <div className="room-stats-tools">
            <input type="search" value={query} onChange={(e) => setQuery(e.target.value)} placeholder={t.find} aria-label={t.find} />
          </div>
          <div className="table-scroll">
            <table className="activity-table phone-cards">
              <thead><tr><th>{t.room}</th><th>{t.hotel}</th>{COLUMNS.map(([key, label]) => <th key={key}>{label}</th>)}</tr></thead>
              <tbody>
                {shown.map((r) => (
                  <tr key={r.room}>
                    <td><strong>{r.room}</strong></td><td>{r.hotel}</td>
                    {COLUMNS.map(([key]) => <td key={key} className={key === 'emergencies' && r[key] ? 'room-stats-alert' : ''}>{r[key]}</td>)}
                  </tr>
                ))}
              </tbody>
              {shown.length > 1 && (
                <tfoot><tr><td colSpan={2}><strong>{t.allRooms}</strong></td>{COLUMNS.map(([key]) => <td key={key}>{sum(key)}</td>)}</tr></tfoot>
              )}
            </table>
          </div>
        </>
      )}
    </article>
  );
}
