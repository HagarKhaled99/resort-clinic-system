import { useCallback, useEffect, useState } from 'react';
import { apiFetch, isBackendEnabled } from '../../utils/api';
import { isDoctor } from '../../utils/auth';
import '../Statistics/Statistics.css';

/**
 * The decision-support knowledge base (GET /api/dss/rules): every rule with what it checks and its source.
 * Demo environment (synthetic data): a plain reference list – all rules work, no approval workflow is shown.
 * Real database: the physician approves / rejects each rule version here (the backend checks the role).
 */
export default function DssRules() {
  const [view, setView] = useState(null);
  const [error, setError] = useState('');
  const doctor = isDoctor();

  const load = useCallback(() => {
    apiFetch('/api/dss/rules').then(setView).catch((e) => setError(e.message));
  }, []);
  useEffect(() => { if (isBackendEnabled()) load(); }, [load]);

  const decide = async (rule, action) => {
    const comment = window.prompt(`${action === 'approve' ? 'Approve' : 'Reject'} ${rule.code} v${rule.version} – comment (optional):`, '');
    if (comment === null) return;
    setError('');
    try {
      await apiFetch(`/api/dss/rules/${rule.code}/${action}`, { method: 'POST', body: { version: rule.version, comment } });
      load();
    } catch (e) {
      setError(e.message);
    }
  };

  if (!isBackendEnabled()) return <main className="statistics-page"><p className="empty-note">Decision support needs the clinic server.</p></main>;
  const demo = Boolean(view?.demoMode);
  const rules = view ? Object.values(view.rules).filter((r) => !demo || r.evidenceType !== 'NONE') : [];
  return (
    <main className="statistics-page">
      <header className="statistics-header">
        <div>
          <p className="eyebrow">DECISION SUPPORT</p>
          <h1>Decision-support rules</h1>
          {view && (demo
            ? <p className="page-subtitle">{rules.length} rules – what the decision support checks, and the source of each rule</p>
            : <p className="page-subtitle">{view.approved} approved · {view.pending} pending physician approval · {view.rejected} rejected</p>)}
        </div>
      </header>
      {error && <p className="form-error" role="alert">{error}</p>}
      <section className="card">
        <table className="dss-rules-table">
          <thead><tr><th>Rule</th><th>Evidence</th><th>Source</th>{!demo && <><th>Status</th><th /></>}</tr></thead>
          <tbody>
            {rules.map((r) => (
              <tr key={r.code}>
                <td><strong>{r.code} v{r.version}</strong> {r.title}<br /><small>{r.recommendation}</small></td>
                <td>{r.evidenceType}{r.evidenceType.includes('X') ? ' (experimental)' : ''}</td>
                <td>{r.sourceTitle || '–'}{r.sourceSection ? `, ${r.sourceSection}` : ''}<br /><small>{r.sourceStatus}</small></td>
                {!demo && <td>{r.approvalStatus}{r.approvedByName ? ` (${r.approvedByName})` : ''}</td>}
                {!demo && <td>
                  {doctor && r.evidenceType !== 'NONE' && r.approvalStatus !== 'APPROVED' && (
                    <button type="button" className="btn btn-primary btn-sm" onClick={() => decide(r, 'approve')}>Approve</button>
                  )}{' '}
                  {doctor && r.approvalStatus !== 'REJECTED' && (
                    <button type="button" className="btn btn-outline btn-sm" onClick={() => decide(r, 'reject')}>Reject</button>
                  )}
                </td>}
              </tr>
            ))}
          </tbody>
        </table>
      </section>
    </main>
  );
}
