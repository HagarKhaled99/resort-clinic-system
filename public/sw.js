/* GuestCare service worker (owner: Hagar): shows the emergency push notification on the doctor's phone – also when the
   phone is locked or the browser is closed – and opens the emergency page when it is tapped. Nothing is cached. */
self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', (event) => event.waitUntil(self.clients.claim()));

self.addEventListener('push', (event) => {
  let data = {};
  try { data = event.data ? event.data.json() : {}; } catch { data = { body: event.data && event.data.text() }; }
  event.waitUntil(self.registration.showNotification(data.title || 'GuestCare emergency', {
    body: data.body || 'A new emergency was reported.',
    icon: '/logo192.png',
    badge: '/logo192.png',
    tag: data.tag || 'emergency',
    renotify: true,             // ring again for every new emergency
    requireInteraction: true,   // stays until the doctor taps it
    // SOS (· · · – – – · · ·) twice: feels different from a chat message, also with the sound off
    vibrate: [200, 100, 200, 100, 200, 300, 600, 100, 600, 100, 600, 300, 200, 100, 200, 100, 200, 800,
              200, 100, 200, 100, 200, 300, 600, 100, 600, 100, 600, 300, 200, 100, 200, 100, 200],
    silent: false,
    actions: [{ action: 'open', title: 'Open the emergency' }],
    data: { url: data.url || '/emergency' },
  }));
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const url = new URL(event.notification.data.url, self.location.origin).href;
  event.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((tabs) => {
    const open = tabs.find((tab) => tab.url.startsWith(self.location.origin));
    if (open) return open.navigate(url).then((tab) => (tab || open).focus());
    return self.clients.openWindow(url);
  }));
});
