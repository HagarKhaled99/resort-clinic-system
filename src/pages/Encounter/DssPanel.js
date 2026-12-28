import { useCallback, useEffect, useRef, useState } from "react";
import { isBackendEnabled } from "../../utils/api";
import {
  SAFETY_INCOMPLETE, SEVERITY_WORDS, checkKey, clinicalAlerts, incompleteItems, incompleteMedicines, missingAlerts, news2Alert, news2Label,
  plainWords, runDssCheck, shortText, triggerText,
} from "./dss";

export const DSS_DEBOUNCE_MS = 600;

/**
 * Decision support on the visit form – automatic and reactive. It evaluates when the visit opens and again (debounced)
 * whenever the unsaved form changes: vital signs, oxygen, consciousness, pregnancy, prescriptions – and the patient's
 * allergies, history and medicines (`context`, from the patient record). Only the newest answer is shown: an older
 * response that arrives late is dropped. Saving still runs a fresh check (Encounter.js). Only rules that may be applied
 * are shown: approved ones, or – in the synthetic demo environment – pending ones, marked as demo rules.
 */
export default function DssPanel({ visit, prescriptions, result, onResult, onBusy, stale, context = "" }) {
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [open, setOpen] = useState(true);
  const latestRequest = useRef(0); // only the newest answer may be shown
  const current = useRef({ visit, prescriptions });
  current.current = { visit, prescriptions };

  const enabled = isBackendEnabled() && Boolean(visit?.patientId);
  const failed = Boolean(error);
  useEffect(() => { onBusy?.(busy, failed); }, [busy, failed, onBusy]);
  const key = enabled ? `${checkKey(visit, prescriptions)}|${context}` : "";

  const check = useCallback(async () => {
    const request = ++latestRequest.current;
    setBusy(true);
    setError("");
    try {
      const answer = await runDssCheck(current.current.visit, current.current.prescriptions);
      if (request === latestRequest.current) onResult(answer); // a newer request was sent: ignore this one
    } catch (e) {
      if (request === latestRequest.current) setError(e.message);
    }
    if (request === latestRequest.current) setBusy(false);
  }, [onResult]);

  useEffect(() => {
    if (!key) return undefined;
    const timer = setTimeout(check, DSS_DEBOUNCE_MS);
    return () => clearTimeout(timer);
  }, [key, check]);

  // the counts are real findings only; an incomplete assessment has its own chip
  const findings = clinicalAlerts(result);
  const count = (severities) => findings.filter((a) => severities.includes(a.severity)).length;
  const critical = count(["CRITICAL"]);
  const warning = count(["HIGH", "WARNING"]);
  const info = count(["INFO"]);
  const medicines = incompleteMedicines(result);
  const incomplete = incompleteItems(result).length + medicines.length;
  const news2Text = news2Label(result?.news2);
  // real database: rules still pending physician approval are not applied – then "no warnings" would say too much
  const notApplied = result && !result.demoMode ? result.withheld.length : 0;

  // a new critical or warning opens the panel by itself – the doctor never has to expand it to see one
  const shown = useRef(0);
  useEffect(() => {
    if (critical + warning > shown.current) setOpen(true);
    shown.current = critical + warning;
  }, [critical, warning]);

  if (!enabled) return null;

  return (
    <section className={`enc-dss${critical ? " has-critical" : ""}`} aria-label="Decision support">
      <div className="enc-dss-head">
        <button type="button" className="enc-dss-toggle" aria-expanded={open} aria-controls="enc-dss-body"
                onClick={() => setOpen(!open)}>
          Safety check
        </button>
        <span className="enc-dss-counts" aria-live="polite">
          {critical > 0 && <span className="enc-dss-count is-critical" role="status">{critical} serious</span>}
          {warning > 0 && <span className="enc-dss-count is-warning">{warning} to check</span>}
          {info > 0 && <span className="enc-dss-count is-info">{info} note{info === 1 ? "" : "s"}</span>}
          {incomplete > 0 && <span className="enc-dss-count is-missing">{incomplete} missing</span>}
          {notApplied > 0 && <span className="enc-dss-count is-missing">{notApplied} rule(s) not applied – pending approval</span>}
          {result && critical + warning === 0 && medicines.length === 0 && notApplied === 0 && (
            <span className="enc-dss-count">No clinical warnings</span>
          )}
          {news2Text && <span className="enc-dss-count">{news2Text}</span>}
          {busy && <span className="enc-dss-updating">Updating…</span>}
        </span>
      </div>
      <div id="enc-dss-body" className="enc-dss-body" hidden={!open}>
        <button type="button" className="btn btn-outline" onClick={check} disabled={busy}>Check again</button>
        {error && <p className="enc-message error">{prescriptions.length > 0 && <strong>{SAFETY_INCOMPLETE} </strong>}{error}</p>}
        {result && <DssResults result={result} stale={stale && !busy} />}
        {/* new tab, so the unsaved visit stays open; "opener" keeps the login session (sessionStorage) in the new tab */}
        <a className="enc-dss-rules-link" href="/dss-rules" target="_blank" rel="opener">
          View Clinical Rules &amp; References <span className="enc-dss-rules-hint">(opens in a new tab)</span>
        </a>
      </div>
    </section>
  );
}

const NEWS2_STATUS = {
  CALCULATED: "Complete",
  NOT_APPLICABLE: "Not used for this patient",
  NOT_RECORDED: "No vital signs recorded – they are optional; NEWS2 is not calculated",
  WITHHELD: "Not shown – scoring rule pending physician approval",
};

const EVIDENCE = {
  E: "From the published source",
  O: "Operational / data-quality rule",
  X: "Experimental threshold chosen by the team",
  "E+X": "Source plus a team-chosen threshold",
};

const approvalText = (a, demo) => (a.ruleCode === "ALLERGY" ? "Always on: compares the documented allergy with the medicine. The grouping of medicines still needs the review of a physician"
  : !a.pendingApproval ? "Approved by a physician"
  : demo ? "Demo rule – not yet approved by a physician, for made-up patients only"
    : "Pending physician approval");

/** Rule, source, evidence and approval of one rule – the expandable medical reference. */
function Reference({ alert: a, demo }) {
  return (
    <dl>
      <dt>Rule</dt>
      <dd>{a.ruleCode} v{a.ruleVersion}{a.experimental && " · experimental threshold"}</dd>
      <dt>Source</dt>
      <dd>
        {a.sourceUrl ? <a href={a.sourceUrl} target="_blank" rel="noreferrer">{a.source}</a> : a.source || "No published source"}
        {a.sourceSection ? `, ${a.sourceSection}` : ""}
      </dd>
      <dt>Evidence</dt>
      <dd>{EVIDENCE[a.evidenceType] || a.evidenceType}</dd>
      <dt>Status</dt>
      <dd>{approvalText(a, demo)}</dd>
    </dl>
  );
}

/** A clinical or medication-safety warning: problem, the patient data behind it, what to review, the reference. */
function AlertCard({ alert: a, result }) {
  const demo = result.demoMode;
  const { heading, action } = plainWords(a);
  const reasons = triggerText(a, result).split(" · ").filter(Boolean);
  return (
    <li className={`enc-dss-card is-${a.severity.toLowerCase()}`}>
      <div className="enc-dss-card-head">
        <span className={`enc-dss-sev is-${a.severity.toLowerCase()}`}>{SEVERITY_WORDS[a.severity] || a.severity}</span>
        {a.match === "POSSIBLE" && <span className="enc-dss-tag">possible match</span>}
        {a.pendingApproval && demo && <span className="enc-dss-tag is-demo">demo rule</span>}
      </div>
      <h4>{heading}</h4>
      <div className="enc-problem-body">
        <div>
          <h5>Why</h5>
          {reasons.length > 0 && <ul className="enc-signs">{reasons.map((r) => <li key={r}>{r}</li>)}</ul>}
          <p>{shortText(a.messages[0])}</p>
        </div>
        {action && <div><h5>What to do</h5><p>{action}</p></div>}
      </div>
      {a.repeatNote && <p className="enc-dss-repeat">{a.repeatNote}</p>}
      <details className="enc-dss-more">
        <summary>Full text and medical source</summary>
        <p><strong>{a.title}</strong></p>
        {a.messages.map((m) => <p key={m}>{m}</p>)}
        <Reference alert={a} demo={demo} />
      </details>
    </li>
  );
}

function News2Line({ news2 }) {
  if (!news2) return null;
  if (news2.status === "INCOMPLETE") {
    return (
      <p className="enc-news2-line is-incomplete">
        <strong>NEWS2 not complete</strong> – {news2.missing?.length || "some"} of 7 measurements missing, so no overall
        score is given. {news2.total > 0 && <>The measurements entered already score <strong>at least {news2.total}</strong>.</>}
      </p>
    );
  }
  return (
    <p className={`enc-news2-line is-${news2.status.toLowerCase()}`}>
      <strong>NEWS2{news2.status === "CALCULATED" ? ` ${news2.total}` : ""}</strong> – {NEWS2_STATUS[news2.status] || news2.status}
    </p>
  );
}

/**
 * One compact card for the incomplete assessment: the NEWS2 state, missing information and medicine checks that could not
 * be completed – each said once. The score parts and the rules behind it are expandable.
 */
function AssessmentCard({ result }) {
  const news2 = result.news2;
  const items = incompleteItems(result);
  const medicines = incompleteMedicines(result);
  const rules = [news2Alert(result), ...missingAlerts(result)].filter(Boolean);
  const incomplete = items.length + medicines.length > 0;
  if (!news2 && !incomplete) return null;
  return (
    <div className={`enc-dss-assess${incomplete ? " has-missing" : ""}`}>
      <div className="enc-dss-card-head">
        <span className="enc-dss-sev is-incomplete">{incomplete ? "Not a warning" : "Complete"}</span>
        <strong>{incomplete ? "Missing information" : "Nothing is missing"}</strong>
        {incomplete && <span className="enc-dss-tag">nothing was assumed normal</span>}
      </div>
      {medicines.length > 0 && (
        <ul className="enc-dss-medcheck">
          {medicines.map((m) => (
            <li key={m.name} className={m.allergyNote ? "has-allergy" : undefined}>
              <strong>{m.name}{m.selected ? " (selected)" : ""}</strong>
              <strong>{SAFETY_INCOMPLETE}</strong>
              <span>{m.reasons.join("; ")}</span>
              {m.allergyNote && <span className="enc-dss-medcheck-allergy">{m.allergyNote}</span>}
            </li>
          ))}
        </ul>
      )}
      <News2Line news2={news2} />
      {items.length > 0 && <ul className="enc-dss-missing">{items.map((t) => <li key={t}>{t}</li>)}</ul>}
      {incomplete && (
        <p className="enc-dss-assess-note">
          You can leave these empty – the visit can still be saved. The check uses the values you entered.
        </p>
      )}
      {(news2?.parts?.length > 0 || news2?.note || rules.length > 0) && (
        <details className="enc-dss-more">
          <summary>{news2?.status === "INCOMPLETE" ? "Partial score and details" : "Details and reference"}</summary>
          {news2?.parts?.length > 0 && (
            <>
              {news2.status === "INCOMPLETE" && (
                <p>Partial score {news2.total} – from the measurements entered only; the true score may be higher.</p>
              )}
              <table>
                <tbody>
                  {news2.parts.map((p) => (
                    <tr key={p.parameter}>
                      <td>{p.label}</td>
                      <td>{p.value ?? (p.status === "MISSING" ? "not recorded" : p.status.toLowerCase())}</td>
                      <td>{p.score ?? "–"}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </>
          )}
          {news2?.note && <p>{news2.note}</p>}
          {rules.map((a) => (
            <div key={a.key} className="enc-dss-rule">
              {/* the NEWS2 rule's own text repeats the score – its reference is enough here */}
              <p><strong>{a.title}</strong>{a.ruleCode === "CDS-01" ? "" : ` – ${a.messages[0]}`}</p>
              <Reference alert={a} demo={result.demoMode} />
            </div>
          ))}
        </details>
      )}
    </div>
  );
}

export function DssResults({ result, stale }) {
  const findings = clinicalAlerts(result);
  const warnings = findings.filter((a) => a.severity !== "INFO"); // the most serious first (summarize)
  const info = findings.filter((a) => a.severity === "INFO");
  const list = (alerts) => (
    <ul className="enc-dss-list">{alerts.map((a) => <AlertCard key={a.key} alert={a} result={result} />)}</ul>
  );
  return (
    <div className="enc-dss-results">
      {stale && <p className="enc-dss-stale">The form changed after this check – check again.</p>}
      {result.demoMode && (
        <p className="enc-dss-demo">Trial: demo rules are not approved by a physician yet – for made-up patients only, not clinical advice.</p>
      )}
      {warnings.length === 0 && (
        <p className="enc-note">
          {incompleteMedicines(result).length
            ? `${SAFETY_INCOMPLETE} See the missing information below.`
            : !result.demoMode && result.withheld.length
              ? "No clinical warnings from the approved rules. Rules pending physician approval were not applied and cannot warn yet."
              : "No clinical warnings."}
        </p>
      )}
      {warnings.length > 0 && list(warnings)}
      <AssessmentCard result={result} />
      {info.length > 0 && (
        <details className="enc-dss-group is-info">
          <summary>Good to know <span className="badge badge-muted">{info.length}</span></summary>
          {list(info)}
        </details>
      )}
      {!result.demoMode && result.withheld.length > 0 && (
        <p className="enc-note">{result.withheld.length} rule(s) pending physician approval were not applied.</p>
      )}
      <p className="enc-dss-foot">This only helps you check – the doctor decides.</p>
    </div>
  );
}
