import { useEffect, useState } from 'react';
import { apiFetch, isBackendEnabled } from '../../utils/api';

/**
 * Potential outbreak detection (GET /api/dss/surveillance, rules SUR-01 … SUR-10). Experimental thresholds chosen by the
 * team – a signal is a prompt to look closer, not a diagnosis.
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
  return null;
}
