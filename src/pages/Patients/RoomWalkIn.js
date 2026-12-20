import { useState } from "react";
import { findRoomGuests, registerRoomGuest } from "../../utils/roomGuests";
import { KeyIcon } from "../../components/Icons";
import { formatAge } from "../../utils/age";

/**
 * A hotel guest walks in (owner: Hagar; user decision, Dec 2026). The clinic does not see the hotel's guests until they
 * use the clinic, so Patient Records lists only real patients. The nurse types the guest's room, sees who is checked in
 * there (a family shares one room) and registers the right person: the patient record is filled from the hotel's
 * check-in details – or the record the clinic already had is opened.
 */
function RoomWalkIn({ onRegistered }) {
  const [room, setRoom] = useState("");
  const [found, setFound] = useState(null); // { ok, roomId, guests } | { ok: false, message }
  const [busy, setBusy] = useState(false);

  const look = async (e) => {
    e.preventDefault();
    if (!room.trim()) return;
    setBusy(true);
    setFound(await findRoomGuests(room));
    setBusy(false);
  };

  const register = async (guest) => {
    if (guest.patientId != null) {
      onRegistered(guest.patientId);
      return;
    }
    setBusy(true);
    const result = await registerRoomGuest(found.roomId, guest);
    setBusy(false);
    if (!result.ok) {
      setFound({ ...found, error: result.message });
      return;
    }
    setFound({ ...found, guests: found.guests.map((g) => (g.stayId === guest.stayId ? { ...g, patientId: result.patientId } : g)) });
    onRegistered(result.patientId);
  };

  return (
    <section className="card pt-walkin" aria-label="Hotel guest walk-in">
      <form className="pt-walkin-form" onSubmit={look}>
        <label>
          <span><KeyIcon size={15} /> Hotel guest walk-in – room</span>
          <input value={room} onChange={(e) => setRoom(e.target.value)} placeholder="SR-214" aria-label="Room of the walk-in" />
        </label>
        <button type="submit" className="btn btn-outline" disabled={busy}>Find guests</button>
        <small>Hotel guests appear in Patient Records only once they use the clinic.</small>
      </form>
      {found && !found.ok && <p className="pt-walkin-msg" role="alert">{found.message}</p>}
      {found?.ok && (
        <ul className="pt-walkin-list" aria-label={`Guests in room ${found.roomId}`}>
          {found.guests.map((g) => (
            <li key={g.stayId}>
              <span>
                <strong>{g.name}</strong>
                <small>
                  {formatAge(g.dateOfBirth)} · {g.gender} · {g.nationality}
                  {g.child && g.guardianName ? ` · child of ${g.guardianName}` : ""}
                </small>
              </span>
              <button type="button" className={`btn btn-sm ${g.patientId != null ? "btn-outline" : "btn-primary"}`} disabled={busy}
                      onClick={() => register(g)} aria-label={`${g.patientId != null ? "Open the record of" : "Register"} ${g.name}`}>
                {g.patientId != null ? "Open record" : "Register at the clinic"}
              </button>
            </li>
          ))}
        </ul>
      )}
      {found?.error && <p className="pt-walkin-msg" role="alert">{found.error}</p>}
    </section>
  );
}

export default RoomWalkIn;
