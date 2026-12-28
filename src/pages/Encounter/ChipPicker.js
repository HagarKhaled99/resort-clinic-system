import { useState } from "react";
import { cleanLabel, keepOption, removeOption, sameLabel, storedOptions, uniqueLabels } from "../../utils/clinicalOptions";
import useClinicData from "../../utils/useClinicData";

/**
 * Choose several values: the suggested ones, the doctor's own earlier ones, and new ones typed under "Other".
 * A new value is used for this visit at once and kept for later when it is general medical wording.
 * The doctor's own values wait behind one button ("Added by me"), so the list stays short however many are added; the search
 * finds them too, and each can be taken off the list (saved visits keep their text).
 * `titled`: the section around it already carries the same title.
 */
export default function ChipPicker({ label, options, value, onChange, category, otherLabel = "Other", searchable = false, hint, titled = false }) {
  useClinicData(); // draws again when a value was kept or taken off
  const [query, setQuery] = useState("");
  const [other, setOther] = useState("");
  const [note, setNote] = useState("");
  const [showMine, setShowMine] = useState(false);
  // chosen values of the doctor come first, so they are never hidden below the suggested ones
  const chosenOwn = value.filter((v) => !options.some((o) => sameLabel(o, v)));
  const all = uniqueLabels([...chosenOwn, ...options, ...storedOptions(category), ...value]);
  const search = query.trim().toLowerCase();
  const found = (o) => o.toLowerCase().includes(search);
  const isMine = (o) => !value.includes(o) && !options.some((x) => sameLabel(x, o)); // stored earlier, not chosen now
  const visible = all.filter((o) => value.includes(o) || (found(o) && !isMine(o)));
  const mine = all.filter((o) => isMine(o) && found(o));
  const mineOpen = mine.length > 0 && (showMine || search !== "");
  const toggle = (o) => onChange(value.includes(o) ? value.filter((v) => v !== o) : [...value, o]);

  const takeOff = async (o) => {
    if (!window.confirm(`Take "${o}" off your list? Saved visits keep it.`)) return;
    setNote("");
    try {
      await removeOption(category, o);
    } catch (e) {
      setNote(e.message);
    }
  };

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
        {visible.length === 0 && mine.length === 0 && (search || options.length > 0) && <span className="enc-hint">Nothing found – add it below.</span>}
        {visible.map((o) => (
          <button key={o} type="button" className={`enc-chip${value.includes(o) ? " active" : ""}`} aria-pressed={value.includes(o)}
                  onClick={() => toggle(o)}>
            {o}
          </button>
        ))}
      </div>
      {mine.length > 0 && !search && (
        <button type="button" className="enc-mine-toggle" aria-expanded={mineOpen} onClick={() => setShowMine(!showMine)}>
          {mineOpen ? "Hide" : "Show"} added by me ({mine.length})
        </button>
      )}
      {mineOpen && (
        <div className="enc-chips enc-mine" role="group" aria-label={`${label} – added by me`}>
          {mine.map((o) => (
            <span key={o} className="enc-mine-item">
              <button type="button" className="enc-chip" aria-pressed="false" onClick={() => toggle(o)}>{o}</button>
              <button type="button" className="enc-mine-remove" aria-label={`Take ${o} off the list`} title="Take off the list" onClick={() => takeOff(o)}>×</button>
            </span>
          ))}
        </div>
      )}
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
