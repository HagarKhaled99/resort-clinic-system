import { useEffect, useState } from "react";
import { checkInRoom, checkOutRoom, createPatientAccount, listRoomAccounts } from "../../utils/auth";

/**
 * Patient portal access on the patient record (owner: Menna, uses Hagar's room accounts).
 *  - Hotel guest: CHECK-IN links the guest to a permanent room account (e.g. SR-214) with a password
 *    set at the desk; CHECK-OUT switches it off and resets the guest to nobody.
 *  - Staff (no hotel room): a phone-number account.
 * Also used on the Guest accounts page; onChange() is called after a check-in or check-out.
 */
function PortalAccess({ patient, onChange }) {
  const [rooms, setRooms] = useState([]);
  const [roomId, setRoomId] = useState("");
  const [password, setPassword] = useState("");
  const [checkOutDate, setCheckOutDate] = useState(patient.departureDate || "");
  const [message, setMessage] = useState(null);

  const reload = () => listRoomAccounts().then(setRooms);

  useEffect(() => {
    let active = true;
    listRoomAccounts().then((list) => active && setRooms(list));
    setRoomId("");
    setPassword("");
    setCheckOutDate(patient.departureDate || "");
    setMessage(null);
    return () => {
      active = false;
    };
  }, [patient.id, patient.departureDate]);

  const show = (result, text) => {
    setMessage(result.ok ? { kind: "success", text } : { kind: "error", text: result.message });
    return result.ok;
  };

  if (patient.patientType === "Staff") {
    const create = async () => {
      const result = await createPatientAccount(patient);
      show(result, `Portal account created. Username: ${result.username} · Temporary password: ${result.temporaryPassword}`);
    };
    return (
      <section className="pt-access">
        <h4 className="pt-sub">Portal access (staff – phone account)</h4>
        <button className="btn btn-outline" onClick={create}>Create portal account</button>
        {message && <p className={`pt-account ${message.kind}`} role="status">{message.text}</p>}
      </section>
    );
  }

  const myRoom = rooms.find((r) => r.occupied && String(r.patientId) === String(patient.id));
  const freeRooms = rooms.filter((r) => !r.occupied);

  const checkIn = async (e) => {
    e.preventDefault();
    if (!roomId) return setMessage({ kind: "error", text: "Choose the room." });
    const result = await checkInRoom(roomId, { patient, password, checkOutDate });
    if (show(result, result.temporaryPassword
      ? `Checked in to ${result.roomId}. Give the guest the room number and the temporary password ${result.temporaryPassword}.`
      : `Checked in to ${result.roomId}. The guest logs in with the room number and the chosen password.`)) {
      setPassword("");
      reload();
      onChange?.();
    }
    return undefined;
  };

  const checkOut = async () => {
    if (!window.confirm(`Check ${patient.name} out of room ${myRoom.roomId}? The room login stops working at once.`)) return;
    const result = await checkOutRoom(myRoom.roomId);
    if (show(result, `Checked out of ${myRoom.roomId}. The room account is off and free for the next guest.`)) {
      reload();
      onChange?.();
    }
  };

  return (
    <section className="pt-access">
      <h4 className="pt-sub">Portal access (hotel room)</h4>
      {myRoom ? (
        <div className="pt-access-row">
          <span>
            Checked in to <strong>{myRoom.roomId}</strong>
            {myRoom.checkOutDate && <> until {myRoom.checkOutDate} (then checked out automatically)</>}
          </span>
          <button className="btn btn-outline" onClick={checkOut}>Check out</button>
        </div>
      ) : (
        <form className="pt-access-form" onSubmit={checkIn}>
          <label>Room
            <select value={roomId} onChange={(e) => setRoomId(e.target.value)} aria-label="Room">
              <option value="">Free room…</option>
              {freeRooms.map((r) => <option key={r.roomId} value={r.roomId}>{r.roomId}</option>)}
            </select>
          </label>
          <label>Check-out date
            <input type="date" value={checkOutDate} onChange={(e) => setCheckOutDate(e.target.value)} aria-label="Check-out date" />
          </label>
          <label>Password (empty = temporary)
            <input type="password" value={password} onChange={(e) => setPassword(e.target.value)}
                   autoComplete="new-password" aria-label="Guest password" />
          </label>
          <button type="submit" className="btn btn-primary">Check in</button>
        </form>
      )}
      {message && <p className={`pt-account ${message.kind}`} role="status">{message.text}</p>}
    </section>
  );
}

export default PortalAccess;
