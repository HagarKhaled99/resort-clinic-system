import { useCallback, useEffect, useRef, useState } from 'react';
import { newPinCode, pinRequests } from '../../utils/roomGuests';
import { KeyIcon } from '../Icons';
import '../PasswordResetRequests/PasswordResetRequests.css';

/**
 * Nurse's dashboard: patients who forgot their PIN and have no e-mail. The nurse checks the passport / ID and gives a one-time
 * code. (With an e-mail address the code goes there by itself and nothing appears here.) Hidden when nobody waits.
 */
export default function PinRequests() {
  const [requests, setRequests] = useState([]);
  const [given, setGiven] = useState(null);
  const [error, setError] = useState('');
  const mounted = useRef(false);

  const reload = useCallback(async () => {
    const list = await pinRequests().catch(() => null); // no connection: keep the list
    if (mounted.current && list) setRequests(list);
  }, []);

  useEffect(() => {
    mounted.current = true;
    reload();
    const timer = setInterval(reload, 10000);
    return () => { mounted.current = false; clearInterval(timer); };
  }, [reload]);

  const give = async (request) => {
    if (!window.confirm(`Check the passport / ID of ${request.name} first. Give a new one-time PIN code? An old PIN stops working.`)) return;
    const result = await newPinCode(request.patientId);
    setError(result.ok ? '' : result.message);
    if (result.ok) setGiven({ name: request.name, code: result.code });
    reload();
  };

  if (requests.length === 0 && !given && !error) return null;

  return (
    <section className="card reset-requests" aria-label="PIN requests">
      <h3><KeyIcon size={18} /> Forgot the PIN – no e-mail</h3>
      {given && (
        <div className="reset-given" role="status">
          One-time code for <strong>{given.name}</strong>:
          <code>{given.code}</code>
          <small>Give it in person. Valid for 24 hours, shown only once – they choose a new PIN with it in the portal.</small>
          <button type="button" className="btn btn-outline btn-sm" onClick={() => setGiven(null)}>Done</button>
        </div>
      )}
      {error && <p className="reset-error" role="alert">{error}</p>}
      {requests.length > 0 && (
        <ul>
          {requests.map((r) => (
            <li key={r.patientId}>
              <div>
                <strong>{r.name}</strong>
                <span>{r.room ? `Room ${r.room}` : 'Resort employee'} · comes to the clinic with the passport / ID</span>
              </div>
              <button type="button" className="btn btn-sun btn-sm" onClick={() => give(r)}>Give PIN code</button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
