import { useCallback, useEffect, useRef, useState } from 'react';
import { listPasswordResetRequests, rejectResetRequest, resetPassword, RESET_REQUESTS_CHANGED } from '../../utils/auth';
import { KeyIcon } from '../Icons';
import SmsButton from '../SmsButton/SmsButton';
import WhatsAppButton from '../SmsButton/WhatsAppButton';
import './PasswordResetRequests.css';

/**
 * "Forgot password" requests (owner: Hagar). Nothing is shown when no request waits (showEmpty: always).
 * Hotel front desk: guests (own hotel's rooms) and resort employees.
 * Doctor's dashboard: clinic staff (doctor / nurse) only – the clinic does not handle guest accounts or PINs.
 * Two request types: ROOM_PASSWORD_RESET (temporary room password) and PERSONAL_PIN_RESET (one guest's PIN – on approval
 * a single-use activation code goes by SMS to that guest's own phone; the desk sees it only when SMS is not set up).
 */
const PIN = 'PERSONAL_PIN_RESET';
const pinText = (name, code) =>
  `GuestCare clinic app – ${name}: your single-use code to set a new personal PIN is ${code}. Do not share this code.`;
const pinSmsLink = (phone, name, code) =>
  `sms:${phone.replace(/\s/g, '')}?body=${encodeURIComponent(pinText(name, code))}`;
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
    // guests and resort employees can get it by SMS (clinic staff: in person); demo mode has no phone in the result
    if (result.ok) setGiven(request.role === 'patient' ? { ...result, phone: result.phone || request.phone } : result);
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
          {given.smsSent && <small>A single-use activation code was sent by SMS to {given.phone}. It is not shown here.</small>}
          {!given.smsSent && !given.phone && (
            <small>No phone number of this guest: check their passport / ID in person, then give them this single-use code yourself:{' '}
              <code>{given.pinCode}</code></small>
          )}
          {!given.smsSent && given.phone && <>
                <small>SMS is not set up: send the single-use code to the guest's own phone {given.phone} with a button below. Do not read it out to anybody else.</small>
                {given.phone && given.pinCode && (
                  <span className="send-buttons">
                    <a className="btn btn-outline btn-sm sms-button" href={pinSmsLink(given.phone, given.name, given.pinCode)}>Send code by SMS</a>
                    <WhatsAppButton phone={given.phone} text={pinText(given.name, given.pinCode)} />
                  </span>
                )}
              </>}
          <button type="button" className="btn btn-outline btn-sm" onClick={() => setGiven(null)}>Done</button>
        </div>
      )}
      {given && given.type !== PIN && (
        <div className="reset-given" role="status">
          Temporary password for <strong>{given.name || given.username}</strong> ({given.username}):
          <code>{given.temporaryPassword}</code>
          <small>Give it in person or by phone. It is shown only once – they choose a new password at sign-in.</small>
          {given.phone && <SmsButton phone={given.phone} language={given.language} login={given.username}
                                     password={given.temporaryPassword} smsSent={given.smsSent} />}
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
                  ? <small className="reset-checked">✓ Date of birth and passport / ID match the check-in · {r.phone
                    ? `code goes by SMS to ${r.phone}` : 'no phone – approve only with the guest at the desk, after checking their passport / ID'}</small>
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
