import { useCallback, useEffect, useRef, useState } from 'react';
import { listPasswordResetRequests, rejectResetRequest, resetPassword, RESET_REQUESTS_CHANGED } from '../../utils/auth';
import { KeyIcon } from '../Icons';
import EmailNote from '../EmailNote/EmailNote';
import './PasswordResetRequests.css';

/**
 * "Forgot password" requests (owner: Hagar). Nothing is shown when no request waits (showEmpty: always).
 * Hotel front desk: guests (own hotel's rooms) and resort employees.
 * Doctor's dashboard: clinic staff (doctor / nurse) only – the clinic does not handle guest accounts or PINs.
 * Two request types: ROOM_PASSWORD_RESET (temporary room password) and PERSONAL_PIN_RESET (one guest's PIN – on approval
 * a single-use activation code goes by e-mail to that guest; the desk sees it only when it could not be e-mailed).
 */
const PIN = 'PERSONAL_PIN_RESET';
export default function PasswordResetRequests({ showEmpty = false }) {
  const [requests, setRequests] = useState([]);
  const [given, setGiven] = useState(null);
  const [error, setError] = useState('');
  const mounted = useRef(false);

  const reload = useCallback(async () => {
    const list = await listPasswordResetRequests();
    if (mounted.current) setRequests(list);
  }, []);

  // New requests appear without reloading the page: every 10 s, from another tab, or from this tab
  useEffect(() => {
    mounted.current = true;
    reload();
    window.addEventListener('storage', reload);
    window.addEventListener(RESET_REQUESTS_CHANGED, reload);
    const timer = setInterval(reload, 10000);
    return () => {
      mounted.current = false;
      window.removeEventListener('storage', reload);
      window.removeEventListener(RESET_REQUESTS_CHANGED, reload);
      clearInterval(timer);
    };
  }, [reload]);

  // Opened from the key badge in the top bar: scroll to this panel
  useEffect(() => {
    if (requests.length && window.location.hash === '#password-requests') {
      document.getElementById('password-requests')?.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
    }
  }, [requests.length]);

  const reject = async (request) => {
    setError('');
    const result = await rejectResetRequest(request.id);
    if (!result.ok) setError(result.message);
    window.dispatchEvent(new Event(RESET_REQUESTS_CHANGED));
    reload();
  };

  const reset = async (request) => {
    setError('');
    const result = await resetPassword(request.id);
    if (result.ok) setGiven(result); // e-mailed to room guests with an address (clinic staff: in person)
    else setError(result.message);
    window.dispatchEvent(new Event(RESET_REQUESTS_CHANGED)); // the top-bar badge
    reload();
  };

  if (requests.length === 0 && !given && !error && !showEmpty) return null;

  return (
    <section className="card reset-requests" id="password-requests" aria-label="Password reset requests">
      <h3><KeyIcon size={18} /> Password reset requests</h3>

      {given?.type === PIN && (
        <div className="reset-given" role="status">
          PIN reset approved for <strong>{given.name}</strong> ({given.username}) – their old PIN no longer works.
          {given.emailSent && <small>A single-use activation code was sent by e-mail to {given.email}. It is not shown here.</small>}
          {!given.emailSent && (
            <small>The code was not e-mailed: check their passport / ID in person, then give them this single-use code yourself:{' '}
              <code>{given.pinCode}</code></small>
          )}
          <button type="button" className="btn btn-outline btn-sm" onClick={() => setGiven(null)}>Done</button>
        </div>
      )}
      {given && given.type !== PIN && (
        <div className="reset-given" role="status">
          Temporary password for <strong>{given.name || given.username}</strong> ({given.username}):
          <code>{given.temporaryPassword}</code>
          <small>Give it in person or by phone. It is shown only once – they choose a new password at sign-in.</small>
          <EmailNote email={given.email} sent={given.emailSent} />
          <button type="button" className="btn btn-outline btn-sm" onClick={() => setGiven(null)}>Done</button>
        </div>
      )}
      {error && <p className="reset-error" role="alert">{error}</p>}

      {requests.length === 0 && !given && <p className="reset-empty">No password requests waiting.</p>}
      {requests.length > 0 && (
        <ul>
          {requests.map((r) => (
            <li key={r.id}>
              <div>
                <strong>{r.name || r.username}</strong>
                <span>{r.username} · {r.type === PIN ? 'Personal PIN reset' : r.role === 'patient' ? (r.identityChecked ? 'Guest' : 'Resort employee') : r.role === 'doctor' ? 'Doctor' : 'Nurse'}</span>
                {r.type === PIN
                  ? <small className="reset-checked">✓ Date of birth and passport / ID match the check-in · the code is e-mailed if the guest gave an e-mail, otherwise give it in person after checking their passport / ID</small>
                  : r.identityChecked && <small className="reset-checked">✓ Phone number and check-in date match the hotel's record</small>}
                {r.type !== PIN && r.phone && r.role === 'patient' && <small className="reset-call">Call <a href={`tel:${r.phone.replace(/\s/g, '')}`}>{r.phone}</a> to give the password</small>}
              </div>
              {r.type === PIN ? (
                <span>
                  <button type="button" className="btn btn-sun btn-sm" onClick={() => reset(r)}>Approve – send code</button>{' '}
                  <button type="button" className="btn btn-outline btn-sm" onClick={() => reject(r)}>Reject</button>
                </span>
              ) : (
                <button type="button" className="btn btn-sun btn-sm" onClick={() => reset(r)}>
                  Reset password
                </button>
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
