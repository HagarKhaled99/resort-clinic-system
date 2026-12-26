import { useMemo, useState } from 'react';
import { useRoomStats } from '../../utils/roomStatsStore';

/**
 * The clinic's month per hotel room (doctor only): the rooms its registered patients stayed in. Other hotel guests are the
 * hotel's business and do not appear here.
 */
export default function RoomStats({ month }) {
  const rooms = useRoomStats(month);
  const [query, setQuery] = useState('');
  const shown = useMemo(() => (rooms || []).filter((r) => r.room.toLowerCase().includes(query.trim().toLowerCase())), [rooms, query]);
  const sum = (key) => shown.reduce((n, r) => n + r[key], 0);
  const COLUMNS = [['clinicPatients', 'Patients'], ['visits', 'Visits'], ['emergencies', 'Emergencies'], ['appointments', 'Appointments'], ['missed', 'Missed']];

  return (
    <article className="panel report-table room-stats" aria-label="Statistics per room">
      <h2>Statistics per room</h2>
      <p className="room-stats-hint">Every visit, emergency and appointment is counted for the room the patient stayed in that day. Counts only – no names or diagnoses.</p>
      {rooms === undefined && <p className="empty-note">Loading the rooms…</p>}
      {rooms === null && <p className="form-error" role="alert">The room figures could not be loaded.</p>}
      {rooms?.length === 0 && <p className="empty-note">No patient from a hotel room this month.</p>}
      {rooms?.length > 0 && (
        <>
          <div className="room-stats-tools">
            <input type="search" value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Find a room" aria-label="Find a room" />
          </div>
          <div className="table-scroll">
            <table className="activity-table phone-cards">
              <thead><tr><th>Room</th><th>Hotel</th>{COLUMNS.map(([key, label]) => <th key={key}>{label}</th>)}</tr></thead>
              <tbody>
                {shown.map((r) => (
                  <tr key={r.room}>
                    <td><strong>{r.room}</strong></td><td>{r.hotel}</td>
                    {COLUMNS.map(([key]) => <td key={key} className={key === 'emergencies' && r[key] ? 'room-stats-alert' : ''}>{r[key]}</td>)}
                  </tr>
                ))}
              </tbody>
              {shown.length > 1 && (
                <tfoot><tr><td colSpan={2}><strong>All rooms</strong></td>{COLUMNS.map(([key]) => <td key={key}>{sum(key)}</td>)}</tr></tfoot>
              )}
            </table>
          </div>
        </>
      )}
    </article>
  );
}
