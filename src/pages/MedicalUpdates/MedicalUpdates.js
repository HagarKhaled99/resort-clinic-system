import { useCallback, useEffect, useState } from "react";
import { apiFetch, isBackendEnabled } from "../../utils/api";
import "../Statistics/Statistics.css";
import "./MedicalUpdates.css";

export const UPDATE_TYPES = {
  NEWS: "Medical news", RESEARCH: "Recent research", STUDY: "Studies", CONFERENCE: "Conferences",
};
const EMPTY = { q: "", specialty: "", type: "", from: "", to: "" };
const day = (iso) => (iso ? new Date(`${iso.slice(0, 10)}T00:00`).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" }) : "No date given");
const moment = (iso) => (iso ? new Date(iso).toLocaleString("en-GB", { dateStyle: "medium", timeStyle: "short" }) : "never");

/**
 * Medical Updates (doctor only; the backend checks the role too): titles and links from public sources, collected by the
 * clinic server. For reading only – nothing here changes a decision-support rule or is a recommendation for a patient.
 */
function MedicalUpdates() {
  const [filter, setFilter] = useState(EMPTY);
  const [view, setView] = useState(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  const load = useCallback(async (f, stillWanted = () => true) => {
    const query = new URLSearchParams(Object.entries(f).filter(([, v]) => v));
    try {
      const result = await apiFetch(`/api/medical-updates?${query}`);
      if (stillWanted()) { setView(result); setError(""); }
    } catch (e) {
      if (stillWanted()) setError(e.message);
    }
  }, []);

  useEffect(() => {
    if (!isBackendEnabled()) return undefined;
    let wanted = true; // an answer to an older search never replaces a newer one
    const timer = setTimeout(() => load(filter, () => wanted), 300);
    return () => { wanted = false; clearTimeout(timer); };
  }, [filter, load]);

  if (!isBackendEnabled()) {
    return <main className="statistics-page"><h2>Medical Updates</h2><p className="empty-note">Medical Updates needs the clinic server: it collects them from public sources.</p></main>;
  }

  const set = (e) => setFilter((f) => ({ ...f, [e.target.name]: e.target.value }));
  const refresh = async () => {
    setBusy(true);
    try {
      await apiFetch("/api/medical-updates/refresh", { method: "POST" });
      await load(filter);
    } catch (e) {
      setError(e.message);
    }
    setBusy(false);
  };
  const down = view?.sources.filter((s) => s.state === "UNAVAILABLE") || [];
  const filtered = Object.values(filter).some(Boolean);

  return (
    <main className="statistics-page updates-page">
      <header className="updates-head">
        <div>
          <h2>Medical Updates</h2>
          <p>Outbreaks and medicine safety of the last 60 days come first. For reading only: they never change the decision-support rules and are not a recommendation for a patient.</p>
        </div>
        <button type="button" className="btn btn-outline" onClick={refresh} disabled={busy}>{busy ? "Updating…" : "Update now"}</button>
      </header>

      <form className="card updates-filter" onSubmit={(e) => e.preventDefault()} role="search" aria-label="Search medical updates">
        <label>Topic<input name="q" value={filter.q} onChange={set} placeholder="e.g. heat stroke" /></label>
        <label>Content
          <select name="type" value={filter.type} onChange={set}>
            <option value="">All</option>
            {Object.entries(UPDATE_TYPES).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
          </select>
        </label>
        <label>Specialty
          <select name="specialty" value={filter.specialty} onChange={set}>
            <option value="">All</option>
            {(view?.specialties || []).map((s) => <option key={s}>{s}</option>)}
          </select>
        </label>
        <label>From<input type="date" name="from" value={filter.from} max={filter.to || undefined} onChange={set} /></label>
        <label>To<input type="date" name="to" value={filter.to} min={filter.from || undefined} onChange={set} /></label>
        {filtered && <button type="button" className="btn btn-outline btn-sm" onClick={() => setFilter(EMPTY)}>Clear</button>}
      </form>

      {error && <p className="updates-problem" role="alert">The updates could not be loaded: {error}</p>}
      {view && (
        <p className="updates-state" role="status">
          Last successful update: {moment(view.lastSuccess)}.
          {down.length > 0 && <> Not available at the moment: {down.map((s) => `${s.name} (last loaded: ${moment(s.lastSuccess)})`).join(", ")}.</>}
        </p>
      )}
      {view && (view.updates.length === 0
        ? <p className="empty-note">{filtered ? "Nothing matches this search." : "No updates are available yet."}</p>
        : (
          <ul className="updates-list" aria-label="Medical updates">
            {view.updates.map((u) => (
              <li key={u.id} className="card">
                <span className="badge badge-muted">{UPDATE_TYPES[u.type] || u.type}</span>
                <a href={u.url} target="_blank" rel="noopener noreferrer">{u.title}</a>
                <small>{day(u.date)} · {u.source}{u.specialty ? ` · ${u.specialty}` : ""}</small>
              </li>
            ))}
          </ul>
        ))}
      {view && view.total > view.updates.length && <p className="updates-state">Showing {view.updates.length} of {view.total}. Search to see fewer.</p>}
      {!view && !error && <p className="empty-note">Loading…</p>}
    </main>
  );
}

export default MedicalUpdates;
