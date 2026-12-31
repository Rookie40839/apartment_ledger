import React from 'react';

const site = ((import.meta.env.VITE_SITE_URL as string | undefined) || 'https://apartment-ledger.duckdns.org').replace(/\/$/, '');
const linkCls = 'underline hover:text-[var(--color-neutral-900)]';

/** Sits by the button that creates an account: making one accepts the terms (Google Play requires this before people can post). */
export const LegalLine: React.FC = () => (
  <p className="mt-3 text-center text-xs text-[var(--color-neutral-600)]">
    By creating an account you agree to our{' '}
    <a className={linkCls} href={`${site}/terms.html`} target="_blank" rel="noreferrer">terms of use</a> and{' '}
    <a className={linkCls} href={`${site}/privacy.html`} target="_blank" rel="noreferrer">privacy policy</a>.
  </p>
);
