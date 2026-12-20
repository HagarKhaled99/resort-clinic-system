import { useCallback, useEffect, useState } from "react";
import { checkOutRoom, listRoomAccounts } from "../../utils/auth";
import { getPatients } from "../../utils/patientStore";
import { todayISO } from "../../data/mockData";
import PasswordResetRequests from "../../components/PasswordResetRequests/PasswordResetRequests";
import PortalAccess from "../Patients/PortalAccess";
import { KeyIcon, PatientsIcon } from "../../components/Icons";
import "../Patients/Patients.css";
import "./GuestAccounts.css";
import useClinicData from "../../utils/useClinicData";

/** Hotel guests who are still staying and have no room login yet (new at the hotel). */
export function guestsWithoutLogin(patients, rooms, today = todayISO()) {
  const checkedIn = new Set(rooms.filter((r) => r.occupied).map((r) => String(r.patientId)));
  return patients.filter((p) => p.patientType === "Guest"
    && !checkedIn.has(String(p.id))
    && (!p.departureDate || p.departureDate >= today));
}

/**
 * Guest accounts (owner: Menna, nurse and doctor) – everything about the guests' room logins in one place:
 *  1. "Forgot password" requests (the nurse gives a temporary password),
 *  2. new guests without a room login (check them in to a room),
 *  3. all rooms with the guest and the check-out date (check out).
 */
function GuestAccounts() {
  const dataVersion = useClinicData(); // backend on: new patients arrive from the database
  const [rooms, setRooms] = useState([]);
  const [openId, setOpenId] = useState(null); // guest whose check-in form is open
  const [message, setMessage] = useState(null);

  const reload = useCallback(() => listRoomAccounts().then(setRooms), []);
  useEffect(() => {
    reload();
  }, [reload, dataVersion]);

  const patients = getPatients();
  const waiting = guestsWithoutLogin(patients, rooms);
  // Keep the guest whose form is open in the list, so the nurse can read the temporary password after check-in
  const justCheckedIn = patients.find((p) => p.id === openId && !waiting.includes(p));
  if (justCheckedIn) waiting.push(justCheckedIn);
  const nameOf = (id) => patients.find((p) => String(p.id) === String(id))?.name;

  const checkOut = async (room) => {
    const who = room.guestName || nameOf(room.patientId) || "the guest";
    if (!window.confirm(`Check ${who} out of room ${room.roomId}? The room login stops working at once.`)) return;
    const result = await checkOutRoom(room.roomId);
    setMessage(result.ok
      ? { kind: "success", text: `Room ${room.roomId} checked out – the login is off and the room is free.` }
      : { kind: "error", text: result.message });
    reload();
  };

  return (
    <div className="ga-page">
      <header className="ga-head">
        <h2>Guest accounts</h2>
        <p>Room logins of the hotel guests: password requests, new guests and check-out.</p>
      </header>

      <PasswordResetRequests showEmpty />

      <section className="card ga-card" aria-label="New guests without a room login">
        <h3><PatientsIcon size={18} /> New guests without a room login <span className="nav-count">{waiting.length - (justCheckedIn ? 1 : 0)}</span></h3>
        {waiting.length === 0 ? (
          <p className="ga-empty">Every guest who is staying has a room login.</p>
        ) : (
          <ul className="ga-list">
            {waiting.map((p) => (
              <li key={p.id}>
                <div className="ga-row">
                  <div>
                    <strong>{p.name}</strong>
                    <span>{[p.placeOfStay, p.room && `room ${p.room}`].filter(Boolean).join(" · ")}
                      {p.departureDate && <> · leaves {p.departureDate}</>}</span>
                  </div>
                  <button type="button" className="btn btn-primary btn-sm" aria-expanded={openId === p.id}
                          aria-label={`${openId === p.id ? "Close" : "Check in"} ${p.name}`}
                          onClick={() => setOpenId(openId === p.id ? null : p.id)}>
                    {openId === p.id ? "Close" : "Check in"}
                  </button>
                </div>
                {openId === p.id && <PortalAccess patient={p} onChange={reload} />}
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className="card ga-card" aria-label="Rooms">
        <h3><KeyIcon size={18} /> Rooms</h3>
        {message && <p className={`pt-account ${message.kind}`} role="status">{message.text}</p>}
        <div className="ga-table-wrap">
          <table className="ga-table">
            <thead>
              <tr><th>Room</th><th>Guest</th><th>Check-out</th><th aria-label="Actions" /></tr>
            </thead>
            <tbody>
              {rooms.map((r) => (
                <tr key={r.roomId}>
                  <td><code>{r.roomId}</code></td>
                  <td>{r.occupied ? (r.guestName || nameOf(r.patientId)) : <span className="badge badge-muted">Free</span>}</td>
                  <td>{r.occupied ? r.checkOutDate : "–"}</td>
                  <td>
                    {r.occupied && (
                      <button type="button" className="btn btn-outline btn-sm" onClick={() => checkOut(r)}
                              aria-label={`Check out room ${r.roomId}`}>Check out</button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}

export default GuestAccounts;
