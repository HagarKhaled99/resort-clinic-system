/**
 * The vital-sign inputs, shared by the doctor's visit form and the nurse's pre-visit recording.
 *  - doctor (interpret): decision-support highlights, "Fever" / "Low oxygen saturation" hints and the SpO₂ scale
 *    (choosing Scale 2 is a clinical decision).
 *  - nurse: the measurements only – no highlight, hint or scale (instructor feedback: only the doctor interprets).
 *    The consciousness level (ACVPU) is observed, so the nurse records it here; the doctor has it under Examination.
 */
export const ACVPU = [
  ["A", "A – Alert"], ["C", "C – New confusion"], ["V", "V – Responds to voice"], ["P", "P – Responds to pain"],
  ["U", "U – Unresponsive"],
];

const none = () => undefined;

export default function VitalSignsFields({ form, onChange, interpret = false, flagClass = none, flagNote = none }) {
  const cls = interpret ? flagClass : none;
  const note = interpret ? flagNote : none;
  return (
    <div className="enc-grid">
      <label className={cls("systolic")}>
        BP systolic (mmHg)
        <input type="number" name="systolic" min="50" max="260" value={form.systolic} onChange={onChange} />
        {note("systolic")}
      </label>
      <label>
        BP diastolic (mmHg)
        <input type="number" name="diastolic" min="30" max="160" value={form.diastolic} onChange={onChange} />
      </label>
      <label className={cls("pulse")}>
        Pulse (bpm)
        <input type="number" name="pulse" min="20" max="250" value={form.pulse} onChange={onChange} />
        {note("pulse")}
      </label>
      <label className={cls("temperature")}>
        Temperature (°C)
        <input type="number" name="temperature" min="30" max="44" step="0.1" value={form.temperature} onChange={onChange} />
        {interpret && form.temperature !== "" && Number(form.temperature) >= 38 && <small className="enc-warn">Fever</small>}
        {note("temperature")}
      </label>
      <label className={cls("respiratoryRate")}>
        Respiratory rate (/min)
        <input type="number" name="respiratoryRate" min="5" max="60" value={form.respiratoryRate} onChange={onChange} />
        {note("respiratoryRate")}
      </label>
      <label className={cls("oxygenSaturation")}>
        SpO₂ (%)
        <input type="number" name="oxygenSaturation" min="50" max="100" value={form.oxygenSaturation} onChange={onChange} />
        {interpret && form.oxygenSaturation !== "" && Number(form.oxygenSaturation) < 94 && (
          <small className="enc-warn">Low oxygen saturation</small>
        )}
        {note("oxygenSaturation")}
      </label>
      <label className={cls("oxygen")}>
        Air or supplemental oxygen
        <select name="oxygen" value={form.oxygen} onChange={onChange}>
          <option value="">Not recorded</option>
          <option value="air">Room air</option>
          <option value="oxygen">Supplemental oxygen</option>
        </select>
        {note("oxygen")}
      </label>
      {interpret ? (
        <label className={cls("spo2Scale")}>
          SpO₂ scale (NEWS2)
          <select name="spo2Scale" value={form.spo2Scale} onChange={onChange}>
            <option value="">Scale 1 (standard)</option>
            <option value="2">Scale 2 – hypercapnic respiratory failure, target 88–92%</option>
          </select>
          {note("spo2Scale")}
        </label>
      ) : (
        <label>
          Level of consciousness (ACVPU)
          <select name="consciousness" value={form.consciousness} onChange={onChange}>
            <option value="">Not recorded</option>
            {ACVPU.map(([v, text]) => <option key={v} value={v}>{text}</option>)}
          </select>
        </label>
      )}
      <label>
        Weight (kg)
        <input type="number" name="weight" min="1" max="300" step="0.1" value={form.weight} onChange={onChange} />
      </label>
    </div>
  );
}
