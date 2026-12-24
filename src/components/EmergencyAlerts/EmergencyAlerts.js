import { useEffect, useState } from 'react';
import { disablePush, enablePush, isHomeScreenApp, isIphone, pushStatus } from '../../utils/push';

/**
 * Doctor's dashboard: "Emergency alerts on this phone" (owner: Hagar). On = every new emergency rings this phone,
 * also when it is locked. Explains what to do when the phone or the server cannot do it yet.
 */
const HINT = {
  blocked: 'Notifications are blocked for this site. Allow them in the phone settings (Site settings → Notifications), then try again.',
  'not-set-up': 'Push alerts are not set up on the server yet (VAPID keys missing).',
  unsupported: 'This browser cannot show alerts. Use Chrome on Android, or on iPhone add GuestCare to the Home Screen first.',
  iphone: 'iPhone: tap Share → "Add to Home Screen", open GuestCare from the new icon, then turn the alerts on there.',
};

export default function EmergencyAlerts() {
  const [status, setStatus] = useState('loading');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => { pushStatus().then(setStatus).catch(() => setStatus('unsupported')); }, []);

  const toggle = async () => {
    setBusy(true);
    setError('');
    const result = status === 'on' ? await disablePush() : await enablePush();
    setBusy(false);
    setStatus(result.status);
    if (result.message) setError(result.message);
  };

  if (status === 'loading') return null;
  const needsHomeScreen = isIphone() && !isHomeScreenApp() && status === 'unsupported';
  return (
    <section className="card emergency-alerts" aria-label="Emergency alerts on this phone">
      <strong>🚨 Emergency alerts on this phone: {status === 'on' ? 'ON' : 'OFF'}</strong>
      {(status === 'on' || status === 'off') && (
        <button type="button" className={`btn btn-sm ${status === 'on' ? 'btn-outline' : 'btn-primary'}`} onClick={toggle} disabled={busy}>
          {status === 'on' ? 'Turn off' : 'Turn on'}
        </button>
      )}
      {status === 'on' && (
        <small>
          Every new emergency rings this phone with an SOS vibration, also when it is locked, and rings again every
          minute until you answer it.
        </small>
      )}
      {status === 'on' && (
        <details className="emergency-sound-tip">
          <summary>Give emergencies their own loud sound</summary>
          {isIphone() ? (
            <small>
              iPhone: web apps always use the normal notification sound. Keep GuestCare's notifications on
              "Immediate" and allow them in Focus modes (Settings → Notifications → GuestCare).
            </small>
          ) : (
            <small>
              Android: Settings → Apps → GuestCare (or Chrome) → Notifications → choose this site → Sound → pick an
              alarm or siren tone. Turn on "Override Do Not Disturb" if you see it. Then only GuestCare uses that sound.
            </small>
          )}
        </details>
      )}
      {status !== 'on' && status !== 'off' && <small>{needsHomeScreen ? HINT.iphone : HINT[status]}</small>}
      {error && <small className="reset-error" role="alert">{error}</small>}
    </section>
  );
}
