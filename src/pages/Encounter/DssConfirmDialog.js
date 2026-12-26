import { useEffect, useRef, useState } from "react";
import { SAFETY_INCOMPLETE, incompleteMedicines, isMissingInfo, missingLabel, shortText, subjectLabel, unresolved } from "./dss";

const LABEL = { CRITICAL: "Critical", HIGH: "High", WARNING: "Warning" };

/**
 * Shown when the doctor saves a visit and decision support still has warnings. "Review and edit" goes back to the form;
 * "Acknowledge warnings and continue" saves – a critical warning needs a reason. The backend records each acknowledged
 * rule with the reason, the doctor, the visit and the time (dss_alert_log). Missing information (an optional measurement,
 * the pregnancy or allergy status) is listed apart from clinical warnings: it is acknowledged the same way but never
 * presented as a clinical finding, and it never needs a reason. Medicine checks that could not be completed are listed
 * too (one line per medicine, with the documented allergy that could not be checked), so they are seen before saving.
 */
export default function DssConfirmDialog({ result, onReview, onConfirm }) {
  const open = unresolved(result);
  const warnings = open.filter((a) => !isMissingInfo(a));
  const missing = open.filter((a) => isMissingInfo(a) && !a.ruleCode.startsWith("MED")); // medicines: listed below
  const medicines = incompleteMedicines(result);
  const critical = warnings.some((a) => a.severity === "CRITICAL");
  const [reason, setReason] = useState("");
  const [error, setError] = useState("");
  const reviewButton = useRef(null);
  const review = useRef(onReview);
  review.current = onReview;

  useEffect(() => {
    reviewButton.current?.focus();
    const onKey = (e) => e.key === "Escape" && review.current();
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, []);

  const confirm = () => {
    if (critical && !reason.trim()) return setError("Give a reason for continuing despite the critical warning.");
    return onConfirm(open.map((a) => ({ ruleCode: a.ruleCode, subject: a.subject ?? null, reason: reason.trim() || null })));
  };

  return (
    <div className="enc-modal-backdrop">
      <div className="enc-modal" role="dialog" aria-modal="true" aria-labelledby="enc-dss-confirm-title">
        <h3 id="enc-dss-confirm-title">
          {warnings.length ? "Review decision-support warnings" : "Save with an incomplete assessment?"}
        </h3>
        <p className="enc-hint">
          {warnings.length
            ? <>{warnings.length} clinical warning{warnings.length === 1 ? "" : "s"} for this visit. You can continue on your
              clinical judgement – the decision is recorded.</>
            : <>{medicines.length > 0 && <strong>{SAFETY_INCOMPLETE} </strong>}Some information is missing or could not be
              checked – you can save now and complete it later. Your review is recorded.</>}
        </p>
        {warnings.length > 0 && (
          <ul className="enc-dss-confirm-list">
            {warnings.map((a) => (
              <li key={a.key} className={`is-${a.severity.toLowerCase()}`}>
                <strong>{LABEL[a.severity]} · {a.title}</strong>
                {a.subject && <span className="enc-dss-tag">{subjectLabel(a.subject)}</span>}
                <span>{shortText(a.messages[0])}</span>
              </li>
            ))}
          </ul>
        )}
        {missing.length + medicines.length > 0 && (
          <div className="enc-dss-confirm-missing">
            <strong>Incomplete assessment (not a clinical warning)</strong>
            <ul>
              {medicines.map((m) => (
                <li key={m.name}>{m.name}: {SAFETY_INCOMPLETE} ({m.reasons.join("; ")}){m.allergyNote && <> <strong>{m.allergyNote}</strong></>}</li>
              ))}
              {missing.map((a) => <li key={a.key}>{a.ruleCode === "CDS-08" ? shortText(a.messages[0]) : missingLabel(a)}</li>)}
            </ul>
          </div>
        )}
        <label>
          {critical ? "Reason for continuing (required for critical warnings)" : "Note (optional)"}
          <textarea rows={2} maxLength={500} value={reason} onChange={(e) => { setReason(e.target.value); setError(""); }} />
        </label>
        {error && <p className="enc-message error">{error}</p>}
        <div className="enc-modal-actions">
          <button type="button" className="btn btn-outline" ref={reviewButton} onClick={onReview}>Review and edit</button>
          <button type="button" className="btn btn-primary" onClick={confirm}>
            {warnings.length ? "Acknowledge warnings and continue" : "Save anyway"}
          </button>
        </div>
      </div>
    </div>
  );
}
