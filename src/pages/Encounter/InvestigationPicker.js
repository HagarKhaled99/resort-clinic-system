import { useState } from "react";
import { INVESTIGATION_GROUPS, INVESTIGATION_LABEL, needsHospital } from "../../data/investigations";
import ChipPicker from "./ChipPicker";

/** Requests of the doctor: laboratory and imaging, several per kind. value = [{ label, category }] */
export default function InvestigationPicker({ value, onChange }) {
  const [category, setCategory] = useState("LAB_BLOOD");
  const kind = INVESTIGATION_GROUPS.flatMap((g) => g.items).find((i) => i.category === category);
  const chosen = value.filter((v) => v.category === category).map((v) => v.label);
  return (
    <div className="enc-investigations">
      <span className="enc-label">Investigations requested by the doctor</span>
      {value.length === 0 ? <small className="enc-hint">Nothing requested.</small> : (
        <ul className="enc-requests" aria-label="Requested investigations">
          {value.map((v) => (
            <li key={`${v.category}|${v.label}`}>
              <span className="badge badge-muted">{INVESTIGATION_LABEL[v.category]}</span> {v.label}
              {needsHospital(v) && <span className="enc-dss-tag is-hospital">hospital only</span>}
              <button type="button" className="enc-link" aria-label={`Remove ${v.label}`} onClick={() => onChange(value.filter((x) => x !== v))}>Remove</button>
            </li>
          ))}
        </ul>
      )}
      <label>
        Kind of test
        <select value={category} onChange={(e) => setCategory(e.target.value)}>
          {INVESTIGATION_GROUPS.map((g) => (
            <optgroup key={g.title} label={g.title}>
              {g.items.map((i) => <option key={i.category} value={i.category}>{i.label}</option>)}
            </optgroup>
          ))}
        </select>
      </label>
      <ChipPicker key={category} label={`${kind.label} tests`} options={kind.options} value={chosen} category={category} searchable
                  onChange={(labels) => onChange([...value.filter((v) => v.category !== category),
                    ...labels.map((label) => value.find((v) => v.category === category && v.label === label) || { label, category })])} />
    </div>
  );
}
