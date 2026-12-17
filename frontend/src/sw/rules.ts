import { webRouteFor } from '../services/notificationLinks.ts';

/** Pure rules the service worker uses (unit-tested in rules.test.ts; no DOM or worker types). */

/** Requests the service worker must leave alone: the API and the server's health checks. */
export const isApiPath = (pathname: string) => /^\/(api|actuator)(\/|$)/.test(pathname);

/** Page navigations answered with the cached app shell: app routes only, never the API or a real file. */
export const isShellRoute = (pathname: string) => !isApiPath(pathname) && !/\.[a-z0-9]+$/i.test(pathname);

/**
 * Title, body and an in-app link from an FCM web push. The server sends a notification message
 * ({ notification: { title, body } }); data.link is the in-app path written for the
 * mobile app, so it is turned into this website's route. Only same-site paths are kept, so a push
 * can never open another site.
 */
export const pushContent = (payload: unknown): { title: string; body: string; link: string } => {
  const p = (payload && typeof payload === 'object' ? payload : {}) as {
    notification?: { title?: unknown; body?: unknown };
    data?: { title?: unknown; body?: unknown; link?: unknown };
  };
  const str = (v: unknown) => (typeof v === 'string' && v.trim() ? v : undefined);
  const title = str(p.notification?.title) ?? str(p.data?.title) ?? 'ApartmentLedger';
  const body = str(p.notification?.body) ?? str(p.data?.body) ?? (typeof payload === 'string' ? payload : '');
  const rawLink = str(p.data?.link);
  const link = rawLink && rawLink.startsWith('/') && !rawLink.startsWith('//') ? webRouteFor(rawLink, !/^\/admin(\/|$)/.test(rawLink)) : '/';
  return { title, body, link };
};
