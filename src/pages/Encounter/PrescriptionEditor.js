import { useEffect, useRef, useState } from "react";
import { apiFetch, isBackendEnabled } from "../../utils/api";
import { SAFETY_INCOMPLETE, SEVERITY_WORDS, plainWords, shortText } from "./dss";

export const emptyRx = {
  source: "CLINIC", medicationId: "", name: "", activeIngredient: "", rxcui: "", strength: "", quantity: "", dose: "",
  frequency: "", durationDays: "", route: "", instructions: "", dispensed: true,
};
const SOURCES = [["CLINIC", "Clinic stock"], ["CATALOG", "External catalogue"], ["MANUAL", "Type by hand"]];
const ROUTES = ["Oral", "Topical", "Inhalation", "Ophthalmic", "Otic", "Nasal", "Rectal", "Vaginal", "Sublingual", "Intramuscular", "Intravenous", "Subcutaneous"];
let counter = 0;
export const newKey = () => `rx-${++counter}`;
/** Something was chosen or typed, but not added to the prescription yet. */
export const isStarted = (rx) => Boolean(rx.medicationId || rx.name.trim());

/** Search in RxNav through the clinic's server. Only the typed name is sent. */
function CatalogSearch({ onChoose }) {
  const [q, setQ] = useState("");
  const [answer, setAnswer] = useState(null);
  const [error, setError] = useState("");
  const latest = useRef(0);
  useEffect(() => {
    const request = ++latest.current;
    if (q.trim().length < 3 || !isBackendEnabled()) { setAnswer(null); return undefined; }
    const timer = setTimeout(async () => {
      try {
        const found = await apiFetch(`/api/drug-catalog?q=${encodeURIComponent(q.trim())}`);
        if (request === latest.current) { setAnswer(found); setError(""); }
      } catch (e) {
        if (request === latest.current) setError(e.message);
      }
    }, 400);
    return () => clearTimeout(timer);
  }, [q]);
  if (!isBackendEnabled()) return <p className="enc-hint">The external catalogue needs the clinic's server. Type the medicine by hand.</p>;
  return (
    <div className="enc-catalog">
      <label>
        Search the external catalogue
        <input type="search" value={q} placeholder="Generic or brand name" onChange={(e) => setQ(e.target.value)} />
      </label>
      {error && <p className="enc-message error">{error}</p>}
      {answer?.message && <p className="enc-hint" role="status">{answer.message}</p>}
      {answer?.results.length > 0 && (
        <ul className="enc-catalog-list" aria-label="Medicines found">
          {answer.results.map((r) => (
            <li key={`${r.rxcui}|${r.name}`}>
              <button type="button" onClick={() => onChoose(r)}>
                <strong>{r.name}</strong>{r.ingredients.length > 0 && <span>{r.ingredients.join(" + ")}</span>}
              </button>
            </li>
          ))}
        </ul>
      )}
      <small className="enc-hint">RxNorm, U.S. National Library of Medicine: it lists U.S. names, many local brands are missing.</small>
    </div>
  );
}

/** What the safety check says about one medicine – right beside it. */
export function MedicineCheck({ check, warning, pending }) {
  const alerts = (check?.alerts || []).filter((a) => ["CRITICAL", "HIGH", "WARNING"].includes(a.severity) && !["MED-11", "MED-12", "MED-13", "MED-14"].includes(a.ruleCode));
  const notice = check ? check.notice : !warning && !pending ? SAFETY_INCOMPLETE : "";
  return (
    <div className="enc-medcheck">
      {alerts.map((a, i) => (
        <div key={i} className={`enc-rx-alert is-${a.severity.toLowerCase()}`} role="alert">
          <span className={`enc-dss-sev is-${a.severity.toLowerCase()}`}>{SEVERITY_WORDS[a.severity]}</span>
          <strong>{plainWords(a).heading}</strong>
          <span><b>Why:</b> {shortText(a.message)}</span>
          {plainWords(a).action && <span><b>What to do:</b> {plainWords(a).action}</span>}
        </div>
      ))}
      {!alerts.length && warning && <p className="enc-warn enc-rx-warning is-critical" role="alert">⚠ {warning}</p>}
      {pending && !check && <p className="enc-hint">Checking this medicine…</p>}
      {notice && (
        <p className="enc-rx-incomplete" role="status">
          <strong>{notice}</strong>
          {check?.incomplete?.length > 0 && <span>{check.incomplete.join("; ")}</span>}
        </p>
      )}
      {check?.ingredients?.length > 0 && (
        <small className="enc-hint">Active ingredient: {check.ingredients.join(" + ")}{check.identification?.status === "DOCTOR_ENTERED" ? " (entered by the doctor, not verified)" : ""}</small>
      )}
    </div>
  );
}

const usage = (p) => [p.strength, p.dose, p.frequency, p.durationDays && `${p.durationDays} days`, p.route, p.quantity && `× ${p.quantity}`].filter(Boolean).join(" · ");

/**
 * The prescription of a visit: medicines of the clinic's stock, of the external catalogue or typed by hand. Units leave the
 * stock only for medicines the clinic hands out, and only when the visit is saved.
 * draft = the line being written (it is already checked); checkOf(key) = the safety result of a line.
 */
export default function PrescriptionEditor({ lines, onLines, draft, onDraft, stock, allergyText, checkOf, checking }) {
  const [error, setError] = useState("");
  const [editingKey, setEditingKey] = useState(null);
  const med = stock.find((m) => String(m.id) === String(draft.medicationId));
  const set = (changes) => { setError(""); onDraft({ ...draft, ...changes }); };
  const field = (name) => ({ value: draft[name], onChange: (e) => set({ [name]: e.target.value }) });
  const clear = () => { onDraft({ ...emptyRx, key: newKey(), source: draft.source, dispensed: draft.source === "CLINIC" }); setEditingKey(null); setError(""); };

  const usedElsewhere = (id) => lines.filter((p) => String(p.medicationId) === String(id) && p.dispensed && p.key !== editingKey)
    .reduce((sum, p) => sum + Number(p.quantity || 0), 0);

  const add = () => {
    const quantity = draft.quantity === "" ? "" : Number(draft.quantity);
    const clinic = draft.source === "CLINIC";
    if (clinic && !med) return setError("Choose a medicine from the inventory.");
    if (!clinic && !draft.name.trim()) return setError("Enter the name of the medicine.");
    const dispensed = clinic && draft.dispensed;
    if (dispensed && quantity === "") return setError("Enter the quantity (units).");
    if (quantity !== "" && (!Number.isInteger(quantity) || quantity < 1)) return setError("The quantity must be a whole number.");
    const days = draft.durationDays === "" || draft.durationDays == null ? 1 : Number(draft.durationDays);
    if (!Number.isInteger(days) || days < 1 || days > 365) return setError("The number of days must be between 1 and 365.");
    // units this visit already took (a corrected visit) can be used again
    const available = med ? med.available + (draft.alreadyTaken || 0) : 0;
    if (dispensed && quantity + usedElsewhere(med.id) > available) return setError(`Only ${available} units of ${med.name} in stock.`);
    if (quantity > 10000) return setError("Please check the quantity: at most 10000 units.");
    const line = {
      ...draft, name: clinic ? med.name : draft.name.trim(), quantity, dispensed, key: editingKey || draft.key,
      durationDays: draft.durationDays ? Number(draft.durationDays) : "",
      ...Object.fromEntries(["strength", "dose", "frequency", "route", "instructions", "activeIngredient"].map((k) => [k, String(draft[k] || "").trim()])),
    };
    onLines(editingKey ? lines.map((p) => (p.key === editingKey ? line : p)) : [...lines, line]);
    return clear();
  };

  const edit = (p) => {
    setEditingKey(p.key);
    setError("");
    onDraft({ ...emptyRx, ...p, quantity: p.quantity ?? "", durationDays: p.durationDays ?? "" });
  };

  return (
    <div className="enc-rx">
      {lines.length > 0 && (
        <ul className="enc-rx-list" aria-label="Prescribed medicines">
          {lines.map((p) => (
            <li key={p.key} className={p.key === editingKey ? "is-editing" : undefined}>
              <div className="enc-rx-line">
                <strong>{p.name}</strong>
                <span className={`badge ${p.dispensed ? "badge-success" : "badge-muted"}`}>{p.dispensed ? "Given by the clinic" : "External pharmacy"}</span>
                <span className="enc-rx-usage">{usage(p)}</span>
                <button type="button" className="enc-link" aria-label={`Edit ${p.name}`} onClick={() => edit(p)}>Edit</button>
                <button type="button" className="enc-link" aria-label={`Remove ${p.name}`}
                        onClick={() => { onLines(lines.filter((x) => x !== p)); if (p.key === editingKey) clear(); }}>Remove</button>
              </div>
              {p.instructions && <span className="enc-hint">{p.instructions}</span>}
              <MedicineCheck check={checkOf(p.key)} warning={allergyText(p.name)} pending={checking} />
            </li>
          ))}
        </ul>
      )}

      <fieldset className="enc-rx-form">
        <legend>{editingKey ? "Change the medicine" : "Add a medicine"}</legend>
        <div className="enc-radios" role="radiogroup" aria-label="Where the medicine comes from">
          {SOURCES.map(([value, text]) => (
            <label key={value} className="enc-radio">
              <input type="radio" name="rxSource" value={value} checked={draft.source === value}
                     onChange={() => { onDraft({ ...emptyRx, key: draft.key || newKey(), source: value, dispensed: value === "CLINIC" }); setError(""); }} />
              {text}
            </label>
          ))}
        </div>
        {draft.source === "CATALOG" && !draft.name && (
          <CatalogSearch onChoose={(r) => set({ name: r.name.slice(0, 100), rxcui: r.rxcui || "", strength: r.strength || "", activeIngredient: r.ingredients.join(" / ") })} />
        )}
        <div className="enc-grid enc-rx-grid">
          {draft.source === "CLINIC" ? (
            <label>
              Medicine
              <select value={draft.medicationId} onChange={(e) => set({ medicationId: e.target.value })}>
                <option value="">Select…</option>
                {stock.map((m) => <option key={m.id} value={m.id}>{m.name} ({m.available} left)</option>)}
                {draft.medicationId && !med && <option value={draft.medicationId}>{draft.name} (no stock left)</option>}
              </select>
            </label>
          ) : (draft.source === "MANUAL" || draft.name) && (
            <>
              <label>
                Medicine name
                <input maxLength={100} value={draft.name} onChange={(e) => set({ name: e.target.value, rxcui: "" })} />
              </label>
              <label>
                Active ingredient
                <input maxLength={300} placeholder="Only if you are sure" {...field("activeIngredient")} />
              </label>
            </>
          )}
          <label>Strength<input maxLength={60} placeholder="e.g. 500 mg" {...field("strength")} /></label>
          <label>Dose<input maxLength={100} placeholder="e.g. 1 tablet" {...field("dose")} /></label>
          <label>Frequency<input maxLength={100} placeholder="e.g. 3x daily" {...field("frequency")} /></label>
          <label>Days<input type="number" min="1" max="365" {...field("durationDays")} /></label>
          <label>
            Route
            <select {...field("route")}>
              <option value="">Select…</option>
              {ROUTES.map((r) => <option key={r} value={r}>{r}</option>)}
              {draft.route && !ROUTES.includes(draft.route) && <option value={draft.route}>{draft.route}</option>}
            </select>
          </label>
          <label>Quantity (units)<input type="number" min="1" {...field("quantity")} /></label>
        </div>
        <label>Additional instructions for this medicine<input maxLength={500} placeholder="e.g. after food" {...field("instructions")} /></label>
        {draft.source === "CLINIC" && (
          <label className="enc-radio">
            <input type="checkbox" checked={draft.dispensed} onChange={(e) => set({ dispensed: e.target.checked })} />
            Given by the clinic (takes the units out of the stock)
          </label>
        )}
        {isStarted(draft) && (
          <>
            <MedicineCheck check={checkOf(draft.key)} warning={allergyText(med?.name || draft.name)} pending={checking} />
            {!editingKey && <p className="enc-hint enc-rx-pending">Not prescribed yet – press <strong>Add medicine</strong> to add {med?.name || draft.name} to the prescription.</p>}
          </>
        )}
        {error && <p className="enc-message error">{error}</p>}
        <div className="enc-suggest-actions">
          <button type="button" className="btn btn-outline enc-rx-add" onClick={add}>{editingKey ? "Save medicine" : "Add medicine"}</button>
          {(editingKey || isStarted(draft)) && <button type="button" className="enc-link" onClick={clear}>{editingKey ? "Cancel" : "Clear"}</button>}
        </div>
      </fieldset>
    </div>
  );
}
