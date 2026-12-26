import { useEffect, useState } from "react";
import { portalAccess } from "../../utils/roomGuests";

/**
 * Where will the patient see this follow-up? (owner: Menna) It is saved for the patient record, so it shows in the portal when
 * the record is connected with a login. Warns when it is after the departure day the patient told the clinic.
 */
export function followUpReach(patient, access, date) {
  if (!patient) return null;
  const first = (patient.name || "").split(" ")[0];
  if (patient.patientType === "Non-guest") {
    return { kind: "info", text: `${first} stays nearby and has no portal login – tell ${first} the follow-up in person or by phone.` };
  }
  if (!access?.active) {
    return { kind: "info", text: `${first}'s record is not connected with a portal login – tell ${first} the follow-up, or connect it in Patient Records.` };
  }
  if (date && patient.departureDate && date > patient.departureDate) {
    return { kind: "warning", text: `${first} leaves on ${patient.departureDate}, so this follow-up would not be seen. Choose an earlier day or tell the guest in person.` };
  }
  return { kind: "success", text: `${first} sees this follow-up in the portal${access.room ? ` (room login ${access.room})` : ""} as "Your next visit".` };
}

function FollowUpReach({ patient, date }) {
  const [access, setAccess] = useState(undefined);
  const id = patient?.id;
  useEffect(() => {
    let active = true;
    setAccess(undefined);
    if (id != null) portalAccess(id).then((a) => active && setAccess(a));
    return () => { active = false; };
  }, [id]);
  const reach = access !== undefined && followUpReach(patient, access, date);
  if (!reach) return null;
  return <p className={`enc-reach is-${reach.kind}`} role="note">{reach.text}</p>;
}

export default FollowUpReach;
