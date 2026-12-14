import React from 'react';
import { Outlet } from 'react-router-dom';
import { PwaBanners } from '../components/PwaBanners';

/**
 * WB4: the Canva sign-in look. A forest hero with the name and the line from the Android app, then
 * the form on a white card. Side by side on wide screens, stacked on phones.
 */
export const AuthLayout: React.FC = () => (
  <div className="min-h-screen bg-[var(--color-page)] lg:grid lg:grid-cols-[minmax(0,5fr)_minmax(0,6fr)]">
    <section
      className="relative overflow-hidden bg-[var(--color-forest)] text-white px-6 pt-[calc(env(safe-area-inset-top)+2rem)] pb-10 lg:pb-0 lg:flex lg:flex-col lg:justify-center lg:px-14 rounded-b-[28px] lg:rounded-none"
      aria-label="ApartmentLedger"
    >
      {/* Layered ledger cards, the Canva hero motif */}
      <div aria-hidden="true" className="pointer-events-none absolute -right-16 -top-10 w-72 h-52 rotate-[-14deg]">
        <div className="absolute inset-0 rounded-[28px] border border-white/15 bg-white/[0.04]" />
        <div className="absolute inset-0 translate-x-5 translate-y-5 rounded-[28px] border border-white/12 bg-white/[0.04]" />
        <div className="absolute inset-0 translate-x-10 translate-y-10 rounded-[28px] border border-white/10 bg-white/[0.03]" />
      </div>
      <span className="relative inline-grid place-items-center w-11 h-11 rounded-[12px] bg-white/12 border border-white/20 font-bold">AL</span>
      <h1 className="relative mt-5 text-[32px] lg:text-[44px] font-bold tracking-tight leading-tight">ApartmentLedger</h1>
      <p className="relative mt-2 max-w-sm text-white/75 text-[15px] lg:text-lg">Society accounts, dues and community, in one ledger.</p>
    </section>

    <main className="px-4 py-8 lg:py-16 flex justify-center lg:items-center">
      <div className="w-full max-w-md">
        <PwaBanners />
        <div className="bg-[var(--color-surface)] border border-[var(--color-border)] rounded-[var(--radius-dialog)] p-6 sm:p-8">
          <Outlet />
        </div>
      </div>
    </main>
  </div>
);
