// =============================================================
//  geolocation – the reporter's position for an emergency (owner: Salma). Read only after a tap, once, never followed.
//  The address comes from OpenStreetMap's Nominatim; only the position is sent there, and only when the reporter asks for it.
// =============================================================
const NOMINATIM = 'https://nominatim.openstreetmap.org/reverse';
const ADDRESS_TIMEOUT_MS = 8000;

/** Returns a Promise of { ok: true, position: { latitude, longitude, accuracy } } or { ok: false, denied }. Never throws. */
export function readDeviceLocation() {
  return new Promise((resolve) => {
    if (!navigator.geolocation) return resolve({ ok: false, denied: false });
    return navigator.geolocation.getCurrentPosition(
      ({ coords }) => resolve({ ok: true, position: { latitude: coords.latitude, longitude: coords.longitude, accuracy: coords.accuracy ?? null } }),
      (error) => resolve({ ok: false, denied: error?.code === 1 }),
      { enableHighAccuracy: true, timeout: 12000, maximumAge: 30000 },
    );
  });
}

/** The readable address of a position, or '' (no answer, no address, no network). */
export async function findAddress({ latitude, longitude }) {
  const stop = new AbortController();
  const timer = setTimeout(() => stop.abort(), ADDRESS_TIMEOUT_MS);
  try {
    const res = await fetch(`${NOMINATIM}?format=jsonv2&lat=${latitude}&lon=${longitude}`, { signal: stop.signal });
    return res.ok ? String((await res.json()).display_name || '').slice(0, 300) : '';
  } catch {
    return '';
  } finally {
    clearTimeout(timer);
  }
}
