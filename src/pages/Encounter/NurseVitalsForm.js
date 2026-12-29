import { useState } from "react";
import { isBackendEnabled } from "../../utils/api";
import { recordNurseVitals } from "../../utils/encounterStore";
import { measurementsMessage } from "../../utils/plausible";
import VitalSignsFields from "./VitalSignsFields";

const EMPTY = {
  systolic: "", diastolic: "", pulse: "", temperature: "", respiratoryRate: "", oxygenSaturation: "", oxygen: "",
  consciousness: "", weight: "",
};

/**
 * Optional step before the doctor's visit (instructor feedback): the nurse records objective vital signs.
 * No score, warning, severity or advice is shown – the doctor reviews and interprets them in the visit form.
 * Not a <form>: it sits inside the visit page's form element.
 */
export default function NurseVitalsForm({ patient }) {
  const [values, setValues] = useState(EMPTY);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState({ text: "", type: "" });

  const onChange = (e) => setValues({ ...values, [e.target.name]: e.target.value });

  const save = async () => {
    if (Object.values(values).every((v) => v === "")) {
      return setMessage({ text: "Enter at least one measurement.", type: "error" });
    }
    const mistake = measurementsMessage(values);
    if (mistake) return setMessage({ text: mistake, type: "error" });
    setSaving(true);
    try {
      await recordNurseVitals(patient.id, values);
      setValues(EMPTY);
      setMessage({ text: `Vital signs recorded for ${patient.name}. The doctor reviews them in the visit.`, type: "success" });
    } catch (error) {
      setMessage({ text: error.message, type: "error" });
    }
    return setSaving(false);
  };

  if (!isBackendEnabled()) {
    return <p className="enc-note" role="note">Recording vital signs for the doctor needs the clinic server.</p>;
  }
  return (
    <section className="enc-nurse-vitals" aria-label="Vital signs before the visit">
      <h4>Vital signs before the visit (optional)</h4>
      <p className="enc-note" role="note">
        Record the measurements only. The doctor reviews and interprets them, and decides on diagnosis and treatment.
      </p>
      <VitalSignsFields form={values} onChange={onChange} />
      <button type="button" className="btn btn-primary" onClick={save} disabled={saving}>
        {saving ? "Saving…" : "Save vital signs"}
      </button>
      {message.text && <p className={`enc-message ${message.type}`} role="status">{message.text}</p>}
    </section>
  );
}
