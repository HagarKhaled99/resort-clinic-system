import { useEffect, useRef, useState } from "react";
import { apiFetch, isBackendEnabled } from "../../utils/api";
import { INVESTIGATION_LABEL } from "../../data/investigations";

const idOf = (s) => `${s.ruleCode}|${s.kind}|${s.label}`;
const plural = (n, word) => `${n} ${word}${n === 1 ? "" : "s"}`;

/** One card per suspected problem, with its own tests: emergencies first, then the problem that most signs point to. */
export function toCards(suggestions) {
  const belongs = (s, code) => s.ruleCode === code || (s.alsoFor || []).some((a) => a.startsWith(`${code} `));
  const tests = suggestions.filter((s) => s.kind !== "DIAGNOSIS");
  return suggestions.filter((s) => s.kind === "DIAGNOSIS").map((problem) => {
    // two rules can lead to the same problem, and two problems can need the same test
    const codes = [problem.ruleCode, ...(problem.alsoFor || []).map((a) => a.split(" ")[0])];
    return { problem, tests: tests.filter((t) => codes.some((code) => belongs(t, code))) };
  }).sort((a, b) => Number(b.problem.urgent) - Number(a.problem.urgent) || b.problem.findings.length - a.problem.findings.length);
}

/**
 * What the rules suggest for the findings entered so far. A suggestion is only text until the doctor accepts it:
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

  const cards = toCards(result?.suggestions || []);
  // the same diagnosis or test can come from another rule after the findings change: a decision still counts
  const decided = (s) => decisions.find((d) => d.id === idOf(s) || (d.kind === s.kind && d.suggestion === s.label));
  const decide = (s, decision, finalLabel) => {
    setEditing(null);
    onDecide(s, { id: idOf(s), ruleCode: s.ruleCode, ruleVersion: s.ruleVersion, kind: s.kind, suggestion: s.label, decision, finalLabel: finalLabel || null, reason: null });
  };
  const nameOf = (s) => decided(s)?.finalLabel || s.label;
  const undo = (s) => <button type="button" className="enc-link" aria-label={`Undo ${s.label}`} onClick={() => onUndo(s, decided(s))}>Undo</button>;
  const edit = (s) => <button type="button" className="enc-link" aria-label={`Edit ${s.label}`} onClick={() => setEditing({ id: idOf(s), text: s.label })}>Edit</button>;
  const editRow = (s) => (
    <div className="enc-add-row">
      <input aria-label={`Change ${s.label}`} value={editing.text} maxLength={300} onChange={(e) => setEditing({ id: idOf(s), text: e.target.value })} />
      <button type="button" className="btn btn-primary btn-sm" disabled={!editing.text.trim()} onClick={() => decide(s, "EDITED", editing.text.trim())}>Add</button>
      <button type="button" className="btn btn-outline btn-sm" onClick={() => setEditing(null)}>Cancel</button>
    </div>
  );

  const testRow = (t) => {
    const d = decided(t);
    if (editing?.id === idOf(t)) return <li key={idOf(t)}>{editRow(t)}</li>;
    return (
      <li key={idOf(t)} className={d?.decision === "REJECTED" ? "is-off" : undefined}>
        <span className="enc-test-name">
          {nameOf(t)}
          {t.category !== "OTHER" && INVESTIGATION_LABEL[t.category] && <small>{INVESTIGATION_LABEL[t.category]}</small>}
        </span>
        {d ? <span className="enc-suggest-done">{d.decision === "REJECTED" ? "Not needed" : "✓ Requested"} {undo(t)}</span> : (
          <span className="enc-suggest-actions">
            <button type="button" className="btn btn-outline btn-sm" aria-label={`Request ${t.label}`} onClick={() => decide(t, "ACCEPTED", t.label)}>Request</button>
            {edit(t)}
            <button type="button" className="enc-link" aria-label={`Not needed: ${t.label}`} onClick={() => decide(t, "REJECTED")}>Not needed</button>
          </span>
        )}
      </li>
    );
  };

  const card = ({ problem: p, tests }) => {
    const d = decided(p);
    if (d?.decision === "REJECTED") {
      return <li key={idOf(p)} className="enc-problem is-off"><p><strong>{p.label}</strong> – not likely {undo(p)}</p></li>;
    }
    const open = tests.filter((t) => !decided(t));
    return (
      <li key={idOf(p)} className={`enc-problem${p.urgent ? " is-urgent" : ""}`}>
        <div className="enc-problem-head">
          <div>
            {p.urgent && <span className="badge badge-danger">Emergency – act first</span>}
            <h4>{nameOf(p)}</h4>
            <small>Possible problem · {p.findings.length > 1 ? `${p.findings.length} signs point to it` : "only 1 sign so far"}</small>
            {p.approvalStatus !== "APPROVED" && <span className="enc-dss-tag is-demo">rule not approved yet</span>}
          </div>
          {d ? <span className="enc-suggest-done">✓ Added as suspected {undo(p)}</span> : editing?.id !== idOf(p) && (
            <span className="enc-suggest-actions">
              <button type="button" className="btn btn-primary btn-sm" aria-label={`Add ${p.label} as suspected`} onClick={() => decide(p, "ACCEPTED", p.label)}>Add as suspected</button>
              {edit(p)}
              <button type="button" className="enc-link" aria-label={`Not likely: ${p.label}`} onClick={() => decide(p, "REJECTED")}>Not likely</button>
            </span>
          )}
        </div>
        {editing?.id === idOf(p) && editRow(p)}
        {p.urgent && p.limitations && <p className="enc-problem-warning">{p.limitations}</p>}

        <div className="enc-problem-body">
          <div>
            <h5>Why</h5>
            <ul className="enc-signs">{p.findings.map((f) => <li key={f}>✓ {f}</li>)}</ul>
            {p.context?.length > 0 && <p><strong>From the record:</strong> {p.context.join(" ")}</p>}
            {p.missing.length > 0 && <>
              <h5>{p.findings.length > 1 ? "Still to check" : "Check these to be more sure"}</h5>
              <ul className="enc-checks">{p.missing.map((m) => <li key={m}>{m}</li>)}</ul>
            </>}
          </div>
          <div>
            <div className="enc-tests-head">
              <h5>Tests that can help</h5>
              {open.length > 1 && (
                <button type="button" className="enc-link" aria-label={`Request all tests for ${p.label}`} onClick={() => open.forEach((t) => decide(t, "ACCEPTED", t.label))}>Request all</button>
              )}
            </div>
            {tests.length > 0 ? <ul className="enc-tests">{tests.map(testRow)}</ul>
              : <p>{p.noRoutineTests ? "Tests are usually not needed, says the source." : "This rule names no test."}</p>}
          </div>
        </div>
        <details className="enc-dss-more">
          <summary>{p.urgent ? "Medical source" : "Limits and medical source"}</summary>
          {!p.urgent && <p>{p.limitations}</p>}
          {p.alsoFor?.length > 0 && <p>Also suggested by: {p.alsoFor.join("; ")}.</p>}
          <p>
            Rule {p.ruleCode} v{p.ruleVersion} ({p.approvalStatus === "APPROVED" ? "approved by a physician" : "pending physician approval"}).
            Source: <a href={p.sourceUrl} target="_blank" rel="noreferrer">{p.source}</a>{p.sourceSection && `, ${p.sourceSection}`}{p.sourceVersion && ` (${p.sourceVersion})`}
          </p>
        </details>
      </li>
    );
  };

  return (
    <div className="enc-suggest" aria-label="Suggestions to consider" role="region">
      <div>
        <strong>{cards.length ? `${plural(cards.length, "possible problem")} to consider` : "Suggestions to consider"}</strong>
        <p className="enc-hint">From what you wrote in this visit. It is not a diagnosis: nothing is added until you press a button.</p>
      </div>
      {error && <p className="enc-message error">Suggestions are not available now: {error}</p>}
      {result?.demoMode && cards.length > 0 && <p className="enc-dss-demo">Trial: these rules are not approved by a physician yet – for made-up patients only.</p>}
      {result?.understood?.length > 0 && (
        <p className="enc-hint">Read as: {result.understood.map((u) => `“${u.written}” = ${u.meant}`).join(" · ")}</p>
      )}
      {result && cards.length === 0 && (
        <p className="enc-hint">
          {result.withheldRules?.length
            ? `${result.withheldRules.length} rule(s) fit these findings but wait for a physician's approval – nothing is suggested.`
            : "No rule fits the findings entered so far. This does not mean that nothing is needed."}
        </p>
      )}
      <ul className="enc-suggest-list">{cards.map(card)}</ul>
    </div>
  );
}
