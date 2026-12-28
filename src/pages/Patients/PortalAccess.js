import { useCallback, useEffect, useState } from "react";
import { isNurse } from "../../utils/auth";
import { findRoomGuests, linkRoomGuest, newPinCode, portalAccess } from "../../utils/roomGuests";

/**
 * Can this patient open the portal? (owner: Menna) The hotel (or, for employees, the resort) opens the LOGIN; what it shows
 * belongs to the clinic: the staff connect the record with the person in the room, and the NURSE hands out the one-time PIN
 * code (only needed without e-mail) – both only after seeing the passport / ID. A record is never connected by name and room alone.
 */
function PortalAccess({ patient }) {
  const [access, setAccess] = useState(undefined); // undefined = loading, null = not available
  const [room, setRoom] = useState("");
  const [found, setFound] = useState(null);
  const [message, setMessage] = useState({ text: "", error: false });
  const [code, setCode] = useState("");
  const reload = useCallback(() => portalAccess(patient.id).then(setAccess), [patient.id]);

  useEffect(() => {
    let active = true;
    setRoom(""); setFound(null); setMessage({ text: "", error: false }); setCode("");
    portalAccess(patient.id).then((a) => active && setAccess(a));
    return () => { active = false; };
  }, [patient.id]);

  if (patient.patientType === "Non-guest") {
    return (
      <section className="pt-access">
        <h4 className="pt-sub">Portal access (staying nearby)</h4>
        <p className="pt-access-note">No portal login: the clinic reaches this patient by phone
          {patient.phone ? <> (<code>{patient.phone}</code>)</> : null}.</p>
      </section>
    );
  }

  const look = async (e) => {
    e.preventDefault();
    setMessage({ text: "", error: false });
    setFound(await findRoomGuests(room));
  };
  const connect = async (guest) => {
    if (!window.confirm(`Connect the record of ${patient.name} with ${guest.name} in room ${guest.room}? Check the passport / ID first.`)) return;
    try {
      await linkRoomGuest(patient.id, guest.ref);
      setFound(null);
      setMessage({ text: "Connected. The nurse gives the patient a PIN code so that only they can open their information.", error: false });
      reload();
    } catch (error) {
      setMessage({ text: error.message, error: true });
    }
  };
  const giveCode = async () => {
    if (!window.confirm(`Check the passport / ID of ${patient.name} first. Give a new one-time PIN code? An old PIN stops working.`)) return;
    const result = await newPinCode(patient.id);
    setCode(result.ok ? result.code : "");
    setMessage(result.ok ? { text: "", error: false } : { text: result.message, error: true });
    if (result.ok) reload();
  };

  return (
    <section className="pt-access" aria-label="Portal access">
      <h4 className="pt-sub">Portal access</h4>
      {access === null && <p className="pt-access-note">The portal access could not be loaded.</p>}
      {access?.active && (
        <p className="pt-access-note">
          Connected{access.room ? <> with room login <strong>{access.room}</strong></> : null}.{" "}
          {access.guardianPatientId ? "A child: the parent or guardian opens this record with their own PIN."
            : access.pinSet ? "The patient has a PIN." : "No PIN yet."}
        </p>
      )}
      {access && !access.active && (patient.patientType === "Staff"
        ? <p className="pt-access-note">Not connected. Employees register themselves in the portal with their phone login.</p>
        : (
          <>
            <p className="pt-access-note">Not connected with a room login. A hotel guest: enter the room and choose the person who is in front of you.</p>
            <form className="pt-access-form" onSubmit={look}>
              <input value={room} onChange={(e) => setRoom(e.target.value)} placeholder="SR-214" aria-label="Room to connect" />
              <button type="submit" className="btn btn-outline btn-sm" disabled={!room.trim()}>Find</button>
            </form>
            {found && !found.ok && <p className="pt-access-note" role="alert">{found.message}</p>}
            {found?.ok && (
              <ul className="pt-access-found" aria-label={`People in room ${found.roomId}`}>
                {found.guests.map((g) => (
                  <li key={g.ref}>
                    {g.name}{" "}
                    {g.patientId == null
                      ? <button type="button" className="btn btn-outline btn-sm" onClick={() => connect(g)} aria-label={`Connect with ${g.name}`}>Connect</button>
                      : <span className="badge badge-muted">has a record</span>}
                  </li>
                ))}
              </ul>
            )}
          </>
        ))}
      {access?.active && !access.guardianPatientId && !isNurse() && (
        <p className="pt-access-note">Forgot the PIN? The code comes by e-mail; without e-mail the nurse gives it.</p>
      )}
      {access?.active && !access.guardianPatientId && isNurse() && (
        <button type="button" className="btn btn-outline btn-sm" onClick={giveCode}>New PIN code</button>
      )}
      {code && (
        <p className="pt-access-note" role="status">
          One-time code: <code>{code}</code> – valid for 24 hours, shown only now. In the portal: "Got a code from the clinic? Set a new PIN".
        </p>
      )}
      {message.text && <p className="pt-access-note" role={message.error ? "alert" : "status"}>{message.text}</p>}
    </section>
  );
}

export default PortalAccess;
