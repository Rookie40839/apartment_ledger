/** WB4: install and push rules for the browser we are in. Pure, unit-tested in pwa.test.ts. */

export interface BrowserInfo {
  userAgent: string;
  /** navigator.maxTouchPoints: iPadOS 13+ reports a Mac user agent, but a Mac has no touch screen. */
  maxTouchPoints: number;
  /** Running from the Home Screen (display-mode standalone or iOS navigator.standalone). */
  standalone: boolean;
}

export const isIos = (b: BrowserInfo) =>
  /iPhone|iPad|iPod/.test(b.userAgent) || (/Macintosh/.test(b.userAgent) && b.maxTouchPoints > 1);

/** Safari itself: Chrome, Firefox and Edge on iOS add CriOS, FxiOS or EdgiOS. */
export const isIosSafari = (b: BrowserInfo) => isIos(b) && /Safari/.test(b.userAgent) && !/CriOS|FxiOS|EdgiOS|OPiOS|GSA\//.test(b.userAgent);

/** The "Add to Home Screen" hint: iPhone or iPad Safari, not already opened from the Home Screen. */
export const showAddToHomeScreenHint = (b: BrowserInfo) => isIosSafari(b) && !b.standalone;

export type PushState = 'unsupported' | 'needs-home-screen' | 'not-configured' | 'blocked' | 'ask' | 'on';

/**
 * Whether we can offer web push. On iPhone, push only exists for Home Screen apps (iOS 16.4+), so a
 * Safari tab is told to add it first; email stays the fallback everywhere.
 */
export const pushState = (b: BrowserInfo, f: { hasPushApi: boolean; configured: boolean; permission: string; registered: boolean }): PushState => {
  if (isIos(b) && !b.standalone) return 'needs-home-screen';
  if (!f.hasPushApi) return 'unsupported';
  if (!f.configured) return 'not-configured';
  if (f.permission === 'denied') return 'blocked';
  if (f.permission === 'granted' && f.registered) return 'on';
  return 'ask';
};
