import { useCallback, useEffect, useRef, useState } from "react";
import { apiFetch, fetchFile } from "../../utils/api";
import { plainWords, shortText } from "./dss";

const when = (t) => (t ? String(t).slice(0, 16).replace("T", " ") : "");

/** What is printed about the doctor and the clinic – entered by the doctor, empty until then. */
function ProfileForm({ onSaved }) {
  const [profile, setProfile] = useState(null);
  const [message, setMessage] = useState("");
  useEffect(() => { apiFetch("/api/doctor/profile").then(setProfile).catch((e) => setMessage(e.message)); }, []);
  if (!profile) return message ? <p className="enc-message error">{message}</p> : null;
  const field = (name, label, max) => (
    <label>{label}<input maxLength={max} value={profile[name] || ""} onChange={(e) => setProfile({ ...profile, [name]: e.target.value })} /></label>
  );
  const save = async () => {
    try {
      const { doctorName, ...body } = profile;
      setProfile(await apiFetch("/api/doctor/profile", { method: "PUT", body }));
      setMessage("Saved.");
      onSaved();
    } catch (e) {
      setMessage(e.message);
    }
  };
  return (
    <details className="enc-rx-profile">
      <summary>Doctor and clinic details on the prescription</summary>
      <div className="enc-grid enc-grid-2">
        {field("professionalTitle", "Title / specialty", 150)}
        {field("registrationNumber", "Registration number", 60)}
        {field("clinicName", "Clinic name", 120)}
        {field("clinicAddress", "Clinic address", 200)}
        {field("clinicPhone", "Clinic phone", 30)}
      </div>
      <button type="button" className="btn btn-outline btn-sm" onClick={save}>Save details</button>
      {message && <span role="status" className="enc-hint"> {message}</span>}
    </details>
  );
}

/**
 * The prescription of a saved visit: preview exactly as the patient will see it, the last safety check, then generate,
 * send to the patient's portal, print and download. Nothing reaches the patient before "Send to Patient" is pressed.
 */
export default function PrescriptionDialog({ encounterId, onClose }) {
  const [data, setData] = useState(null);
  const [shown, setShown] = useState(null); // { issued | null, html }
  const [reviewed, setReviewed] = useState(false);
  const [overrideReason, setOverrideReason] = useState("");
  const [revisionReason, setRevisionReason] = useState("");
  const [busy, setBusy] = useState("");
  const [message, setMessage] = useState({ text: "", type: "" });
  const frame = useRef(null);
  const closeButton = useRef(null);
  const close = useRef(onClose);
  close.current = onClose;

  const load = useCallback(async () => {
    try {
      const preview = await apiFetch(`/api/encounters/${encounterId}/prescription`);
      setData(preview);
      return preview;
    } catch (e) {
      setMessage({ text: e.message, type: "error" });
      return null;
    }
  }, [encounterId]);

  const openIssued = useCallback(async (issued) => {
    try {
      setShown({ issued, html: await fetchFile(`/api/issued-prescriptions/${issued.id}/html`, "text") });
    } catch (e) {
      setMessage({ text: e.message, type: "error" });
    }
  }, []);

  useEffect(() => {
    load().then((p) => {
      if (!p) return;
      const current = p.issued.find((i) => i.status === "FINAL" && i.visitRevision === p.visitRevision);
      if (current) openIssued(current);
      else setShown({ issued: null, html: p.html });
    });
    closeButton.current?.focus();
    const onKey = (e) => e.key === "Escape" && close.current();
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [load, openIssued]);

  const run = async (name, action) => {
    if (busy) return;
    setBusy(name);
    setMessage({ text: "", type: "" });
    try {
      await action();
    } catch (e) {
      setMessage({ text: e.message, type: "error" });
    }
    setBusy("");
  };

  const open = data?.openAlerts || [];
  const critical = open.some((a) => a.severity === "CRITICAL");
  const replaces = data?.issued.some((i) => i.status === "FINAL");
  const issued = shown?.issued;

  const generate = () => run("generate", async () => {
    const result = await apiFetch(`/api/encounters/${encounterId}/prescription`, { method: "POST", body: {
      visitRevision: data.visitRevision, confirmed: reviewed, reason: revisionReason.trim() || null,
      acknowledgedAlerts: open.map((a) => ({ ruleCode: a.ruleCode, subject: a.subject ?? null, reason: overrideReason.trim() || null })),
    } });
    await load();
    await openIssued(result);
    setMessage({ text: "Prescription generated. The patient does not see it until you send it.", type: "success" });
  });

  const send = () => run("send", async () => {
    const sent = await apiFetch(`/api/issued-prescriptions/${issued.id}/send`, { method: "POST" });
    await load();
    setShown((s) => ({ ...s, issued: sent }));
    setMessage({ text: "The patient can see it now under My Prescriptions in their portal.", type: "success" });
  });

  const download = () => run("download", async () => {
    const url = URL.createObjectURL(await fetchFile(`/api/issued-prescriptions/${issued.id}/pdf`, "blob"));
    const link = document.createElement("a");
    link.href = url;
    link.download = `${issued.number}-r${issued.revision}.pdf`;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 10000);
  });

  return (
    <div className="enc-modal-backdrop">
      <div className="enc-modal enc-rx-dialog" role="dialog" aria-modal="true" aria-labelledby="enc-rx-title">
        <div className="enc-rx-dialog-head">
          <h3 id="enc-rx-title">Prescription{issued ? ` ${issued.number}, revision ${issued.revision}` : " – preview"}</h3>
          <button type="button" className="btn btn-outline btn-sm" ref={closeButton} onClick={onClose}>Close</button>
        </div>
        {!data && !message.text && <p className="enc-hint">Loading…</p>}
        {/* sandbox without scripts: the document is only shown and printed */}
        {shown && <iframe ref={frame} title="Prescription document" className="enc-rx-frame" sandbox="allow-same-origin allow-modals" srcDoc={shown.html} />}

        {data && !issued && (
          <div className="enc-rx-review">
            {data.problems.map((p) => <p key={p} className="enc-message error">{p}</p>)}
            {open.length > 0 && (
              <>
                <strong>Warnings to review before issuing</strong>
                <ul className="enc-dss-confirm-list">
                  {open.map((a, i) => <li key={i} className={`is-${a.severity.toLowerCase()}`}><strong>{plainWords(a).heading}</strong><span>{shortText(a.message)}</span></li>)}
                </ul>
                <label>
                  Reason for continuing{critical ? " (required)" : " (optional)"}
                  <textarea rows={2} maxLength={500} value={overrideReason} onChange={(e) => setOverrideReason(e.target.value)} />
                </label>
              </>
            )}
            {data.incomplete.length > 0 && <ul className="enc-rx-incomplete-list">{data.incomplete.map((i) => <li key={i}>{i}</li>)}</ul>}
            {replaces && (
              <label>
                Reason for the new version (the earlier one is kept and marked as replaced)
                <input maxLength={300} value={revisionReason} onChange={(e) => setRevisionReason(e.target.value)} />
              </label>
            )}
            <label className="enc-radio">
              <input type="checkbox" checked={reviewed} onChange={(e) => setReviewed(e.target.checked)} />
              I reviewed this prescription{data.incomplete.length > 0 ? " and checked myself what the safety check could not complete" : ""}.
            </label>
          </div>
        )}
        {message.text && <p className={`enc-message ${message.type}`} role="status">{message.text}</p>}

        <div className="enc-modal-actions">
          {data && !issued && (
            <button type="button" className="btn btn-primary" onClick={generate}
                    disabled={Boolean(busy) || !reviewed || data.problems.length > 0 || (critical && !overrideReason.trim()) || (replaces && !revisionReason.trim())}>
              {busy === "generate" ? "Generating…" : "Generate Prescription"}
            </button>
          )}
          {issued && (
            <>
              <button type="button" className="btn btn-outline" onClick={() => frame.current?.contentWindow?.print()}>Print</button>
              <button type="button" className="btn btn-outline" onClick={download} disabled={Boolean(busy)}>{busy === "download" ? "Preparing…" : "Download PDF"}</button>
              {issued.status === "FINAL" && (
                <button type="button" className="btn btn-primary" onClick={send} disabled={Boolean(busy)}>
                  {busy === "send" ? "Sending…" : issued.sentAt ? "Send again" : "Send to Patient"}
                </button>
              )}
            </>
          )}
        </div>

        {data?.issued.length > 0 && (
          <details className="enc-rx-history" open={data.issued.length > 1}>
            <summary>Versions of this prescription ({data.issued.length})</summary>
            <ul>
              {data.issued.map((i) => (
                <li key={i.id}>
                  <button type="button" className="enc-link" onClick={() => openIssued(i)}>Revision {i.revision}</button>
                  {" "}· issued {when(i.issuedAt)} · {i.status === "FINAL" ? "current" : "replaced"} ·{" "}
                  {i.sentAt ? `sent ${when(i.sentAt)}${i.timesSent > 1 ? ` (${i.timesSent} times)` : ""}${i.viewedAt ? ", opened by the patient" : ""}` : "not sent"}
                  {i.revisionReason && <> · {i.revisionReason}</>}
                </li>
              ))}
            </ul>
          </details>
        )}
        {data && !issued && <ProfileForm onSaved={() => load().then((p) => p && setShown({ issued: null, html: p.html }))} />}
      </div>
    </div>
  );
}
