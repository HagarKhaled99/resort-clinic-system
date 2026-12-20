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

  return (
    <article className="panel report-table room-stats" aria-label={text.title}>
      <h2>{text.title}</h2>
      <p className="room-stats-hint">{text.hint}</p>
      {rooms === undefined && <p className="empty-note">{text.loading}</p>}
      {rooms === null && <p className="form-error" role="alert">{text.error}</p>}
      {rooms && rooms.length === 0 && <p className="empty-note">{clinic ? text.noneClinic : text.none}</p>}
      {rooms && rooms.length > 0 && (
        <>
          <div className="room-stats-tools">
            <input type="search" value={query} onChange={(e) => setQuery(e.target.value)} placeholder={text.search}
                   aria-label={text.search} />
            {!clinic && <label><input type="checkbox" checked={onlyActive} onChange={(e) => setOnlyActive(e.target.checked)} /> {text.onlyActive}</label>}
          </div>
          <div className="table-scroll">
            <table className="activity-table phone-cards">
              <thead>
                <tr>
                  <th>{text.room}</th><th>{text.hotel}</th>{!clinic && <th>{text.guests}</th>}<th>{clinic ? text.patients : text.clinicPatients}</th>
                  <th>{text.visits}</th><th>{text.emergencies}</th><th>{text.appointments}</th><th>{text.missed}</th>
                </tr>
              </thead>
              <tbody>
                {shown.map((r) => (
                  <tr key={r.room}>
                    <td><strong>{r.room}</strong></td><td>{r.hotel}</td>{!clinic && <td>{r.guests}</td>}<td>{r.clinicPatients}</td>
                    <td>{r.visits}</td><td className={r.emergencies ? 'room-stats-alert' : ''}>{r.emergencies}</td>
                    <td>{r.appointments}</td><td>{r.missed}</td>
                  </tr>
                ))}
              </tbody>
              {shown.length > 1 && (
                <tfoot>
                  <tr>
                    <td colSpan={2}><strong>{text.total}</strong></td>{!clinic && <td>{sum('guests')}</td>}<td>{sum('clinicPatients')}</td>
                    <td>{sum('visits')}</td><td>{sum('emergencies')}</td><td>{sum('appointments')}</td><td>{sum('missed')}</td>
                  </tr>
                </tfoot>
              )}
            </table>
          </div>
        </>
      )}
    </article>
  );
}
