//  Emergency alerts on the doctor's phone (owner: Hagar): Web Push. The backend sends a notification for every new
//  emergency; the service worker (public/sw.js) shows it with sound / vibration, also when the phone is locked.
//  iPhone: only after "Add to Home Screen" (iOS 16.4+) and opening GuestCare from that icon.
import { apiFetch, isBackendEnabled } from './api';

export const pushSupported = () =>
  typeof window !== 'undefined' && 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window;

export const isIphone = () => /iPhone|iPad|iPod/.test(navigator.userAgent || '');
export const isHomeScreenApp = () =>
  window.matchMedia?.('(display-mode: standalone)').matches || window.navigator.standalone === true;

/** Registers the service worker once (index.js). */
export function registerServiceWorker() {
  if (!('serviceWorker' in navigator) || process.env.NODE_ENV !== 'production') return;
  window.addEventListener('load', () => navigator.serviceWorker.register('/sw.js').catch(() => {}));
}

const toKey = (base64url) => {
  const padded = (base64url + '='.repeat((4 - (base64url.length % 4)) % 4)).replace(/-/g, '+').replace(/_/g, '/');
  return Uint8Array.from(atob(padded), (c) => c.charCodeAt(0));
};

/** 'on' | 'off' | 'blocked' (notifications refused in the phone settings) | 'unsupported' | 'not-set-up' (server keys missing). */
export async function pushStatus() {
  if (!pushSupported() || !isBackendEnabled()) return 'unsupported';
  if (Notification.permission === 'denied') return 'blocked';
  const registration = await navigator.serviceWorker.getRegistration();
  const subscription = registration && (await registration.pushManager.getSubscription());
  return subscription ? 'on' : 'off';
}

/** Turns the alerts on for this phone: asks permission, subscribes, sends the address to the backend. */
export async function enablePush() {
  try {
    const key = await apiFetch('/api/push/key');
    if (!key.enabled) return { ok: false, status: 'not-set-up' };
    if ((await Notification.requestPermission()) !== 'granted') return { ok: false, status: 'blocked' };
    const registration = await navigator.serviceWorker.register('/sw.js');
    await navigator.serviceWorker.ready;
    const subscription = await registration.pushManager.subscribe({
      userVisibleOnly: true, applicationServerKey: toKey(key.publicKey),
    });
    const { endpoint, keys } = subscription.toJSON();
    await apiFetch('/api/push/subscriptions', { method: 'POST', body: { endpoint, p256dh: keys.p256dh, auth: keys.auth } });
    return { ok: true, status: 'on' };
  } catch (error) {
    return { ok: false, status: 'off', message: error.message };
  }
}

export async function disablePush() {
  const registration = await navigator.serviceWorker.getRegistration();
  const subscription = registration && (await registration.pushManager.getSubscription());
  if (subscription) {
    await apiFetch('/api/push/subscriptions', { method: 'DELETE', body: { endpoint: subscription.endpoint } }).catch(() => {});
    await subscription.unsubscribe();
  }
  return { ok: true, status: 'off' };
}
