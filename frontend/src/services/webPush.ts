/**
 * WB4: web push through Firebase Cloud Messaging. Only called after the person taps "Turn on"
 * (never on page load). The token goes to POST /api/v1/devices with platform "web", like the
 * Android app's FCM token. Settings are build-time public identifiers, not secrets:
 * VITE_FIREBASE_API_KEY, VITE_FIREBASE_PROJECT_ID, VITE_FIREBASE_APP_ID,
 * VITE_FIREBASE_MESSAGING_SENDER_ID and VITE_FIREBASE_VAPID_KEY (the public key of the web push pair).
 */
import api from './api';
import type { BrowserInfo } from './pwa';

const env = import.meta.env;
const options = {
  apiKey: env.VITE_FIREBASE_API_KEY as string | undefined,
  authDomain: env.VITE_FIREBASE_AUTH_DOMAIN as string | undefined,
  projectId: env.VITE_FIREBASE_PROJECT_ID as string | undefined,
  appId: env.VITE_FIREBASE_APP_ID as string | undefined,
  messagingSenderId: env.VITE_FIREBASE_MESSAGING_SENDER_ID as string | undefined,
};
const vapidKey = env.VITE_FIREBASE_VAPID_KEY as string | undefined;
const TOKEN_KEY = 'al.webPushToken';

export const webPushConfigured = () =>
  !!(options.apiKey && options.projectId && options.appId && options.messagingSenderId && vapidKey);

export const hasPushApi = () =>
  typeof window !== 'undefined' && 'Notification' in window && 'serviceWorker' in navigator && 'PushManager' in window;

export const browserInfo = (): BrowserInfo => ({
  userAgent: navigator.userAgent,
  maxTouchPoints: navigator.maxTouchPoints ?? 0,
  standalone:
    window.matchMedia?.('(display-mode: standalone)').matches === true ||
    (navigator as Navigator & { standalone?: boolean }).standalone === true,
});

export const pushRegistered = () => !!localStorage.getItem(TOKEN_KEY);

export class WebPushError extends Error {}

/** Asks for permission (call from a tap), gets the FCM token and registers it with the server. */
export const enableWebPush = async (): Promise<void> => {
  if (!webPushConfigured()) throw new WebPushError('Push notifications are not set up on this site yet.');
  const permission = await Notification.requestPermission();
  if (permission !== 'granted') throw new WebPushError('Notifications are blocked. You can allow them in the browser settings for this site.');
  const registration = await navigator.serviceWorker.ready;
  const [{ initializeApp, getApps }, messaging] = await Promise.all([import('firebase/app'), import('firebase/messaging')]);
  if (!(await messaging.isSupported())) throw new WebPushError('This browser does not support push notifications.');
  const app = getApps()[0] ?? initializeApp(options);
  const token = await messaging.getToken(messaging.getMessaging(app), { vapidKey, serviceWorkerRegistration: registration });
  if (!token) throw new WebPushError('Could not turn on notifications. Please try again.');
  await api.post('/devices', { token, platform: 'web' });
  localStorage.setItem(TOKEN_KEY, token);
};

/** Unregisters this browser's token (on sign-out or when the person turns push off). */
export const disableWebPush = async (): Promise<void> => {
  const token = localStorage.getItem(TOKEN_KEY);
  if (!token) return;
  localStorage.removeItem(TOKEN_KEY);
  await api.delete('/devices', { data: { token, platform: 'web' } }).catch(() => {});
};
