import { useEffect, useState } from 'react';
import { apiFetch, isBackendEnabled } from '../../utils/api';

/**
 * Potential outbreak detection (GET /api/dss/surveillance, rules SUR-01 … SUR-10). Experimental thresholds chosen by the
 * team; the hotel gets the clusters of its own hotel without rooms or patients – a signal is a prompt to look closer, not a diagnosis.
 */
export default function OutbreakSignals() {
  const [result, setResult] = useState(null);
  const [error, setError] = useState('');

  useEffect(() => {
    let alive = true;
    if (!isBackendEnabled()) return undefined;
    apiFetch('/api/dss/surveillance').then((r) => alive && setResult(r)).catch((e) => alive && setError(e.message));
    return () => { alive = false; };
  }, []);

  if (!isBackendEnabled()) return null;
  return (
    <section className="panel outbreak-signals" dir="ltr" lang="en" aria-label="Potential outbreak detection">
      <h2>Potential outbreak detection</h2>
      {error && <p className="form-error" role="alert">{error}</p>}
      {result && (
        <>
          <p className="empty-note">
            Last 7 days ({result.windowStart} – {result.asOf}) compared with the 4 weeks before. Experimental thresholds –
            aid to clinical judgement, not a diagnosis.
          </p>
          {result.signals.length === 0 && <p className="empty-note">No possible cluster found.</p>}
          {result.signals.length > 0 && <ul>
            {result.signals.map((s, i) => (
              <li key={`${s.alert.ruleCode}-${s.classification}-${s.hotel}-${s.household}-${i}`}>
                <strong>{s.alert.severity} · {s.alert.title}</strong> {s.alert.message}
                <small> {s.alert.ruleCode} · {s.cases} case(s){s.alert.experimental ? ' · experimental threshold' : ''}
                  {s.alert.pendingApproval && !result.demoMode ? ' · pending physician approval' : ''}</small>
                {s.checklist?.length > 0 && <ul>{s.checklist.map((c) => <li key={c}>{c}</li>)}</ul>}
              </li>
            ))}
          </ul>}
          {result.notes?.map((n) => <p key={n} className="empty-note">{n}</p>)}
          {result.withheldRules?.length > 0 && (
            <p className="empty-note">{result.withheldRules.length} rule(s) pending physician approval were not applied.</p>
          )}
        </>
      )}
    </section>
  );
}
