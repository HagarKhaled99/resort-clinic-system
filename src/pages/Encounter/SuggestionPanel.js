import { useEffect, useRef, useState } from "react";
import { apiFetch, isBackendEnabled } from "../../utils/api";
import { INVESTIGATION_LABEL } from "../../data/investigations";

const idOf = (s) => `${s.ruleCode}|${s.kind}|${s.label}`;

/**
 * What the approved rules suggest for the findings entered so far. A suggestion is only text until the doctor accepts it:
 * then a diagnosis is added to the SUSPECTED ones (never the confirmed ones) and a test to the doctor's requests.
 * Every decision goes to the server with the visit (dss_suggestion_decisions).
 */
export default function SuggestionPanel({ patientId, findings, vitalSigns, decisions, onDecide, onUndo }) {
  const [result, setResult] = useState(null);
  const [error, setError] = useState("");
  const [editing, setEditing] = useState(null); // { id, text }
  const latest = useRef(0);
  const body = JSON.stringify({ patientId: Number(patientId), findings: findings.filter(Boolean), vitalSigns });
  const enabled = isBackendEnabled() && Boolean(patientId);

  useEffect(() => {
    if (!enabled) return undefined;
    const request = ++latest.current; // an answer for an older form is dropped
    const timer = setTimeout(async () => {
      try {
        const answer = await apiFetch("/api/dss/suggestions", { method: "POST", body: JSON.parse(body) });
        if (request === latest.current) { setResult(answer); setError(""); }
      } catch (e) {
        if (request === latest.current) { setResult(null); setError(e.message); }
      }
    }, 600);
    return () => clearTimeout(timer);
  }, [body, enabled]);

  if (!enabled) return <p className="enc-hint">Suggestions need the clinic's server. You can enter suspected diagnoses and tests yourself.</p>;

  const all = result?.suggestions || [];
  // the same diagnosis or test can come from another rule after the findings change: a decision still counts
  const decided = (s) => decisions.find((d) => d.id === idOf(s) || (d.kind === s.kind && d.suggestion === s.label));
  const decide = (s, decision, finalLabel) => {
    setEditing(null);
    onDecide(s, { id: idOf(s), ruleCode: s.ruleCode, ruleVersion: s.ruleVersion, kind: s.kind, suggestion: s.label, decision, finalLabel: finalLabel || null, reason: null });
  };

  return (
    <div className="enc-suggest" aria-label="Suggestions to consider" role="region">
      <div className="enc-suggest-head">
        <strong>Suggestions to consider</strong>
        <span className="enc-dss-tag">not a diagnosis, not a request – the doctor decides</span>
      </div>
      {error && <p className="enc-message error">Suggestions are not available now: {error}</p>}
      {result?.demoMode && all.length > 0 && <p className="enc-dss-demo">Trial: these rules are not approved by a physician yet – for made-up patients only.</p>}
      {result?.understood?.length > 0 && (
        <p className="enc-hint">Read as: {result.understood.map((u) => `“${u.written}” = ${u.meant}`).join(" · ")}</p>
      )}
      {result && all.length === 0 && (
        <p className="enc-hint">
          {result.withheldRules?.length
            ? `${result.withheldRules.length} rule(s) fit these findings but wait for a physician's approval – nothing is suggested.`
            : "No rule fits the findings entered so far. This does not mean that nothing is needed."}
        </p>
      )}
      <ul className="enc-suggest-list">
        {all.map((s) => {
          const id = idOf(s);
          const d = decided(s);
          return (
            <li key={id} className={d ? "is-decided" : undefined}>
              <div className="enc-suggest-title">
                <span className={`badge ${s.kind === "DIAGNOSIS" ? "badge-warning" : "badge-muted"}`}>
                  {s.kind === "DIAGNOSIS" ? "Suspected" : INVESTIGATION_LABEL[s.category] || "Test"}
                </span>
                <strong>{s.label}</strong>
                {s.urgent && <span className="badge badge-danger">Emergency – act first</span>}
                {s.approvalStatus !== "APPROVED" && <span className="enc-dss-tag is-demo">demo rule – not approved</span>}
              </div>
              <p>Because of: {s.findings.join(", ")}.</p>
              {s.kind === "DIAGNOSIS" && s.noRoutineTests && <p className="enc-hint">Tests are usually not needed, says the source.</p>}
              {s.context?.length > 0 && <p><strong>From the record:</strong> {s.context.join(" ")}</p>}
              <details className="enc-dss-more">
                <summary>Missing information, limits and source</summary>
                {s.missing.length > 0 && <ul>{s.missing.map((m) => <li key={m}>{m}</li>)}</ul>}
                <p>{s.limitations}</p>
                {s.alsoFor?.length > 0 && <p>Also suggested by: {s.alsoFor.join("; ")}.</p>}
                <p>
                  Rule {s.ruleCode} v{s.ruleVersion} ({s.approvalStatus === "APPROVED" ? "approved by a physician" : "pending physician approval"}).
                  Source: <a href={s.sourceUrl} target="_blank" rel="noreferrer">{s.source}</a>{s.sourceSection && `, ${s.sourceSection}`}{s.sourceVersion && ` (${s.sourceVersion})`}
                </p>
              </details>
              {d ? (
                <p className="enc-suggest-decision">
                  {d.decision === "REJECTED" ? "Rejected" : `Added${d.decision === "EDITED" ? ` as "${d.finalLabel}"` : ""}`}
                  <button type="button" className="enc-link" onClick={() => onUndo(s, d)}>Undo</button>
                </p>
              ) : editing?.id === id ? (
                <div className="enc-add-row">
                  <input aria-label={`Change ${s.label}`} value={editing.text} maxLength={300} onChange={(e) => setEditing({ id, text: e.target.value })} />
                  <button type="button" className="btn btn-primary btn-sm" disabled={!editing.text.trim()} onClick={() => decide(s, "EDITED", editing.text.trim())}>Add</button>
                  <button type="button" className="btn btn-outline btn-sm" onClick={() => setEditing(null)}>Cancel</button>
                </div>
              ) : (
                <div className="enc-suggest-actions">
                  <button type="button" className="btn btn-outline btn-sm" aria-label={`Accept ${s.label}`} onClick={() => decide(s, "ACCEPTED", s.label)}>
                    {s.kind === "DIAGNOSIS" ? "Add as suspected" : "Request it"}
                  </button>
                  <button type="button" className="btn btn-outline btn-sm" aria-label={`Edit ${s.label}`} onClick={() => setEditing({ id, text: s.label })}>Edit</button>
                  <button type="button" className="btn btn-outline btn-sm" aria-label={`Reject ${s.label}`} onClick={() => decide(s, "REJECTED")}>Reject</button>
                </div>
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}
