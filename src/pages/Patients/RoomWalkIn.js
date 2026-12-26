import { useState } from "react";
import { findRoomGuests } from "../../utils/roomGuests";
import { KeyIcon } from "../../components/Icons";

/**
 * A hotel guest walks in (owner: Hagar). The hotel tells the clinic only the names and the room; the nurse chooses the person
 * and asks them for everything else in the patient form. onRegister({ ref, name, room }) opens that form.
 */
function RoomWalkIn({ onOpen, onRegister }) {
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

  return (
    <section className="card pt-walkin" aria-label="Hotel guest walk-in">
      <form className="pt-walkin-form" onSubmit={look}>
        <label>
          <span><KeyIcon size={15} /> Hotel guest walk-in – room</span>
          <input value={room} onChange={(e) => setRoom(e.target.value)} placeholder="SR-214" aria-label="Room of the walk-in" />
        </label>
        <button type="submit" className="btn btn-outline" disabled={busy}>Find guests</button>
        <small>The hotel gives only the name and the room number. Ask the patient for everything else.</small>
      </form>
      {found && !found.ok && <p className="pt-walkin-msg" role="alert">{found.message}</p>}
      {found?.ok && (
        <>
          <ul className="pt-walkin-list" aria-label={`Guests in room ${found.roomId}`}>
            {found.guests.map((g) => (
              <li key={g.ref}>
                <span><strong>{g.name}</strong><small>Room {g.room}</small></span>
                {g.patientId != null
                  ? <button type="button" className="btn btn-sm btn-outline" onClick={() => onOpen(g.patientId)} aria-label={`Open the record of ${g.name}`}>Open record</button>
                  : <button type="button" className="btn btn-sm btn-primary" onClick={() => { onRegister(g); setFound(null); }} aria-label={`Register ${g.name}`}>Register at the clinic</button>}
              </li>
            ))}
          </ul>
          <p className="pt-walkin-hint">Was here before? Open the old record in the list and connect it under "Portal access" – after checking the passport / ID.</p>
        </>
      )}
    </section>
  );
}

export default RoomWalkIn;
