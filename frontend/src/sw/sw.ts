/// <reference lib="webworker" />
/**
 * WB4: the service worker. It precaches only the built app shell and static files (the list
 * vite-plugin-pwa injects as self.__WB_MANIFEST) and answers page navigations with the cached
 * index.html. It never caches or answers /api: there is no runtime caching at all, so every API
 * call goes to the network. It also shows web push notifications sent through FCM.
 */
import { cleanupOutdatedCaches, createHandlerBoundToURL, precacheAndRoute } from 'workbox-precaching';
import { registerRoute } from 'workbox-routing';
import { isShellRoute, pushContent } from './rules';

declare const self: ServiceWorkerGlobalScope & { __WB_MANIFEST: Array<{ url: string; revision: string | null }> };

cleanupOutdatedCaches();
precacheAndRoute(self.__WB_MANIFEST);

// SPA routes (/dashboard, /admin/...) load the cached shell. /api, /actuator and real files (the
// public .html pages, PDFs) always go to the network.
registerRoute(
  ({ request, url }) => request.mode === 'navigate' && isShellRoute(url.pathname),
  createHandlerBoundToURL('/index.html'),
);

// The "new version, reload" bar asks the waiting worker to take over.
self.addEventListener('message', (event) => {
  if (event.data && event.data.type === 'SKIP_WAITING') self.skipWaiting();
});

self.addEventListener('push', (event) => {
  let payload: unknown = null;
  try {
    payload = event.data?.json() ?? null;
  } catch {
    payload = event.data?.text() ?? null;
  }
  const { title, body, link } = pushContent(payload);
  event.waitUntil(
    self.registration.showNotification(title, { body, icon: '/icons/icon-192.png', badge: '/icons/badge-96.png', data: { link } }),
  );
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const target = new URL((event.notification.data && event.notification.data.link) || '/', self.location.origin).href;
  event.waitUntil(
    (async () => {
      const windows = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
      for (const w of windows) {
        if (new URL(w.url).origin === self.location.origin) {
          await w.focus();
          return void w.navigate(target).catch(() => {});
        }
      }
      await self.clients.openWindow(target);
    })(),
  );
});
