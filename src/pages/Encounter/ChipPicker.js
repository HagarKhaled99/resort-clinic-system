import { useState } from "react";
import { cleanLabel, keepOption, sameLabel, storedOptions, uniqueLabels } from "../../utils/clinicalOptions";

/**
 * Choose several values: the suggested ones, the doctor's own earlier ones, and new ones typed under "Other".
 * A new value is used for this visit at once and kept for later when it is general medical wording.
 * `titled`: the section around it already carries the same title.
 */
export default function ChipPicker({ label, options, value, onChange, category, otherLabel = "Other", searchable = false, hint, titled = false }) {
  const [query, setQuery] = useState("");
  const [other, setOther] = useState("");
  const [note, setNote] = useState("");
  const all = uniqueLabels([...options, ...storedOptions(category), ...value]);
  const visible = all.filter((o) => o.toLowerCase().includes(query.trim().toLowerCase()) || value.includes(o));
  const toggle = (o) => onChange(value.includes(o) ? value.filter((v) => v !== o) : [...value, o]);

  const add = async () => {
    const text = cleanLabel(other);
    if (!text) return;
    const known = all.find((o) => sameLabel(o, text));
    if (!value.some((v) => sameLabel(v, text))) onChange([...value, known || text]);
    setOther("");
    setNote("");
    if (known) return;
    try {
      await keepOption(category, text);
    } catch (e) {
      setNote(e.message);
    }
  };

  return (
    <div className="enc-picker-group" role={titled ? undefined : "group"} aria-label={titled ? undefined : label}>
      <span className="enc-label">{titled ? "Choose one or more" : label}{value.length > 0 && <span className="enc-chosen"> · {value.length} chosen</span>}</span>
      {hint && <small className="enc-hint">{hint}</small>}
      {searchable && (
        <input type="search" placeholder="Search…" aria-label={`Search ${label.toLowerCase()}`} value={query} onChange={(e) => setQuery(e.target.value)} />
      )}
      <div className="enc-chips">
        {visible.length === 0 && <span className="enc-hint">Nothing found – add it below.</span>}
        {visible.map((o) => (
          <button key={o} type="button" className={`enc-chip${value.includes(o) ? " active" : ""}`} aria-pressed={value.includes(o)}
                  onClick={() => toggle(o)}>
            {o}
          </button>
        ))}
      </div>
      <div className="enc-add-row">
        <input aria-label={`${label} – ${otherLabel.toLowerCase()}`} placeholder={`${otherLabel}…`} maxLength={300} value={other}
               onChange={(e) => setOther(e.target.value)}
               onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); add(); } }} />
        <button type="button" className="btn btn-outline btn-sm" onClick={add} disabled={!cleanLabel(other)}>Add</button>
      </div>
      {note && <small className="enc-hint" role="status">{note}</small>}
    </div>
  );
}
