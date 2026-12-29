import { useEffect, useState } from 'react';
import { hidePatient, loadHiddenPatients, restorePatient } from '../../utils/patientStore';

/** In a patient record: takes a record that was added by mistake off the list, with the reason. Nothing is deleted. */
export function HidePatient({ patient, inUse, onHidden }) {
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const hide = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      await hidePatient(patient.id, reason.trim(), inUse);
      onHidden();
    } catch (x) {
      setError(x.message);
      setBusy(false);
    }
  };

  if (!open) return <button type="button" className="btn btn-outline btn-sm" onClick={() => setOpen(true)}>Added by mistake</button>;
  return (
    <form className="pt-mistake" onSubmit={hide}>
      <strong>Hide {patient.name} from the patient list?</strong>
      <span>Nothing is deleted. You can bring the record back at any time.</span>
      <label>
        Reason
        <input value={reason} maxLength={200} onChange={(e) => setReason(e.target.value)} placeholder="e.g. entered twice" />
      </label>
      {error && <p className="pt-form-error" role="alert">{error}</p>}
      <div className="pt-mistake-actions">
        <button type="submit" className="btn btn-primary btn-sm" disabled={busy || !reason.trim()}>Hide record</button>
        <button type="button" className="btn btn-outline btn-sm" onClick={() => { setOpen(false); setError(''); }}>Keep it</button>
      </div>
    </form>
  );
}

/** Below the patient list: the hidden records, each can be brought back. version: load again after a change. */
export function HiddenPatients({ version, onRestored }) {
  const [hidden, setHidden] = useState([]);
  const [error, setError] = useState('');
  useEffect(() => {
    let live = true;
    loadHiddenPatients().then((list) => live && setHidden(list)).catch(() => {}); // the list above works without it
    return () => { live = false; };
  }, [version]);
  if (hidden.length === 0) return null;

  const restore = async (id) => {
    try {
      await restorePatient(id);
      setHidden((list) => list.filter((p) => p.id !== id));
      setError('');
      onRestored(id);
    } catch (x) {
      setError(x.message);
    }
  };
  return (
    <details className="pt-hidden">
      <summary>Added by mistake ({hidden.length})</summary>
      <ul>
        {hidden.map((p) => (
          <li key={p.id}>
            <span><strong>{p.name}</strong>{p.room ? ` · Room ${p.room}` : ''}<small>{p.reason}</small></span>
            <button type="button" className="btn btn-outline btn-sm" aria-label={`Bring back ${p.name}`} onClick={() => restore(p.id)}>Bring back</button>
          </li>
        ))}
      </ul>
      {error && <p className="pt-form-error" role="alert">{error}</p>}
    </details>
  );
}
