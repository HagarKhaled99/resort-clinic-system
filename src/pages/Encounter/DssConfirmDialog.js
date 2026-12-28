import { useEffect, useRef, useState } from "react";
import { SAFETY_INCOMPLETE, SEVERITY_WORDS, incompleteMedicines, isMissingInfo, missingLabel, plainWords, shortText, unresolved } from "./dss";

/**
 * Shown when the doctor saves a visit and decision support still has warnings. "Go back and change" goes back to the form;
 * "I checked – save the visit" saves – a critical warning needs a reason. The backend records each acknowledged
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
    if (critical && !reason.trim()) return setError("Write why you continue despite the serious warning.");
    return onConfirm(open.map((a) => ({ ruleCode: a.ruleCode, subject: a.subject ?? null, reason: reason.trim() || null })));
  };

  return (
    <div className="enc-modal-backdrop">
      <div className="enc-modal" role="dialog" aria-modal="true" aria-labelledby="enc-dss-confirm-title">
        <h3 id="enc-dss-confirm-title">
          {warnings.length ? "Please check before you save" : "Some information is missing. Save anyway?"}
        </h3>
        <p className="enc-hint">
          {warnings.length
            ? <>{warnings.length} warning{warnings.length === 1 ? "" : "s"} for this visit. You decide: go back and change
              something, or save. Your decision is recorded.</>
            : <>{medicines.length > 0 && <strong>{SAFETY_INCOMPLETE} </strong>}Some information is missing or could not be
              checked – you can save now and complete it later. Your review is recorded.</>}
        </p>
        {warnings.length > 0 && (
          <ul className="enc-dss-confirm-list">
            {warnings.map((a) => (
              <li key={a.key} className={`is-${a.severity.toLowerCase()}`}>
                <span className="enc-hint">{SEVERITY_WORDS[a.severity]}</span>
                <strong>{plainWords(a).heading}</strong>
                <span>{shortText(a.messages[0])}</span>
                {a.ruleCode.startsWith("CDS") && plainWords(a).action && <span><strong>What to do: </strong>{plainWords(a).action}</span>}
              </li>
            ))}
          </ul>
        )}
        {missing.length + medicines.length > 0 && (
          <div className="enc-dss-confirm-missing">
            <strong>Missing information (not a warning)</strong>
            <ul>
              {medicines.map((m) => (
                <li key={m.name}>{m.name}: {SAFETY_INCOMPLETE} ({m.reasons.join("; ")}){m.allergyNote && <> <strong>{m.allergyNote}</strong></>}</li>
              ))}
              {missing.map((a) => <li key={a.key}>{a.ruleCode === "CDS-08" ? shortText(a.messages[0]) : missingLabel(a)}</li>)}
            </ul>
          </div>
        )}
        <label>
          {critical ? "Why do you continue? (required for a serious warning)" : "Note (optional)"}
          <textarea rows={2} maxLength={500} value={reason} onChange={(e) => { setReason(e.target.value); setError(""); }} />
        </label>
        {error && <p className="enc-message error">{error}</p>}
        <div className="enc-modal-actions">
          <button type="button" className="btn btn-outline" ref={reviewButton} onClick={onReview}>Go back and change</button>
          <button type="button" className="btn btn-primary" onClick={confirm}>
            {warnings.length ? "I checked – save the visit" : "Save anyway"}
          </button>
        </div>
      </div>
    </div>
  );
}
