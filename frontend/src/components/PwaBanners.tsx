import React, { useState } from 'react';
import { useRegisterSW } from 'virtual:pwa-register/react';
import { showAddToHomeScreenHint } from '../services/pwa';
import { browserInfo } from '../services/webPush';

const HINT_KEY = 'al.a2hsHintDismissed';

/**
 * WB4: the "new version, reload" bar (shown when a new service worker is waiting) and, in iPhone
 * Safari, a one-time hint to add the app to the Home Screen.
 */
export const PwaBanners: React.FC = () => {
  const {
    needRefresh: [needRefresh, setNeedRefresh],
    updateServiceWorker,
  } = useRegisterSW();
  const [hint, setHint] = useState(() => showAddToHomeScreenHint(browserInfo()) && !localStorage.getItem(HINT_KEY));

  const dismissHint = () => {
    localStorage.setItem(HINT_KEY, '1');
    setHint(false);
  };

  return (
    <>
      {needRefresh && (
        <div role="status" className="mb-4 flex flex-wrap items-center gap-3 rounded-[var(--radius-button)] bg-[var(--color-forest)] text-white px-4 py-3 text-sm">
          <span className="flex-1 min-w-[12rem]">A new version of ApartmentLedger is ready.</span>
          <button onClick={() => updateServiceWorker(true)} className="h-9 px-4 rounded-[10px] bg-white text-[var(--color-forest)] font-semibold">
            Reload
          </button>
          <button onClick={() => setNeedRefresh(false)} className="h-9 px-3 rounded-[10px] text-white/80 hover:text-white">
            Later
          </button>
        </div>
      )}
      {hint && (
        <div role="note" className="mb-4 flex items-start gap-3 rounded-[var(--radius-button)] border border-[var(--color-border)] bg-[var(--color-surface)] px-4 py-3 text-sm">
          <svg aria-hidden="true" viewBox="0 0 24 24" className="h-5 w-5 mt-0.5 shrink-0 text-[var(--color-action)]" fill="none" stroke="currentColor" strokeWidth={1.8}>
            <path strokeLinecap="round" strokeLinejoin="round" d="M12 3v12m0-12l-4 4m4-4l4 4M5 13v6a2 2 0 002 2h10a2 2 0 002-2v-6" />
          </svg>
          <span className="flex-1 text-[var(--color-text)]">
            Install ApartmentLedger: tap <strong>Share</strong>, then <strong>Add to Home Screen</strong>. It then opens like an app and can send you notifications.
          </span>
          <button onClick={dismissHint} aria-label="Dismiss" className="text-[var(--color-text-muted)] hover:text-[var(--color-text)] px-1">
            ✕
          </button>
        </div>
      )}
    </>
  );
};
