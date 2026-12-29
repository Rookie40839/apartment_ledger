import React from 'react';
import { Outlet, useLocation } from 'react-router-dom';
import { LogoMark } from '../components/LogoMark';
import { PwaBanners } from '../components/PwaBanners';
import { AuthTabs } from '../components/AuthTabs';

/**
 * The sign-in look from the mockups: a tilted forest hero with the layered ledger cards, then the
 * form. Side by side on wide screens, stacked on phones. The login page draws its own cards (tabs,
 * heading, form card, OR, Email OTP), so it is not wrapped in the white card the other pages use.
 */
export const AuthLayout: React.FC = () => {
  const { pathname } = useLocation();
  const bare = pathname === '/login' || pathname === '/platform/login';
  return (
    <div className="min-h-screen bg-[var(--color-page)] lg:grid lg:grid-cols-[minmax(0,5fr)_minmax(0,6fr)]">
      <section className="relative lg:min-h-screen" aria-label="ApartmentLedger">
        {/* Soft shadow sheet behind the tilted hero, as in the mockups */}
        <div aria-hidden="true" className="absolute inset-x-0 top-0 h-[260px] lg:h-auto lg:inset-y-0 lg:right-0 origin-top-left -skew-y-[8deg] lg:skew-y-0 lg:[clip-path:polygon(0_0,100%_0,91%_100%,0_100%)] bg-[#A9B6AF] translate-y-3 lg:translate-y-0" />
        <div className="relative overflow-hidden h-[260px] lg:h-full lg:mr-3 origin-top-left -skew-y-[8deg] lg:skew-y-0 lg:[clip-path:polygon(0_0,100%_0,91%_100%,0_100%)] bg-[linear-gradient(135deg,#24503F_0%,#1F473A_45%,#122E24_100%)] text-white al-fade">
          <div className="h-full px-6 pt-[calc(env(safe-area-inset-top)+1.5rem)] lg:px-16 lg:flex lg:flex-col lg:justify-center">
            {/* Layered ledger cards, the hero motif */}
            <div aria-hidden="true" className="pointer-events-none absolute right-[-40px] top-6 lg:right-24 lg:top-[12%] w-64 lg:w-80 h-40 lg:h-52 rotate-[12deg] skew-y-[8deg] lg:skew-y-0">
              <div className="absolute inset-0 rounded-[26px] border border-[#D9C27A]/30 bg-[#D9C27A]/[0.10] al-enter" style={{ '--al-i': 1 } as React.CSSProperties} />
              <div className="absolute inset-0 translate-x-5 translate-y-5 rounded-[26px] border border-[#D9C27A]/30 bg-[#D9C27A]/[0.14] al-enter" style={{ '--al-i': 2 } as React.CSSProperties} />
              <div className="absolute inset-0 translate-x-10 translate-y-10 rounded-[26px] border border-[#D9C27A]/35 bg-[#D9C27A]/[0.20] al-enter" style={{ '--al-i': 3 } as React.CSSProperties} />
            </div>
            <div className="relative rotate-[8deg] lg:rotate-0 origin-top-left skew-y-[8deg] lg:skew-y-0 mt-6 lg:mt-0">
              <span className="inline-grid place-items-center w-11 h-11 rounded-full bg-white/10 border border-white/25"><LogoMark className="w-6 h-6" /></span>
              <h1 className="mt-4 text-[32px] lg:text-[52px] font-bold tracking-tight leading-tight al-enter" style={{ '--al-i': 1 } as React.CSSProperties}>ApartmentLedger</h1>
              <p className="mt-1 max-w-sm text-white/80 text-[15px] lg:text-lg al-enter" style={{ '--al-i': 2 } as React.CSSProperties}>Society accounts, dues and community, in one ledger.</p>
            </div>
          </div>
        </div>
      </section>

      <main className="px-4 pt-10 pb-10 lg:py-16 flex justify-center lg:items-center">
        <div className="w-full max-w-md al-page">
          <PwaBanners />
          {pathname === '/register' && <AuthTabs active="register" />}
          {bare ? <Outlet /> : (
            <div className="card p-6 sm:p-8">
              <Outlet />
            </div>
          )}
        </div>
      </main>
    </div>
  );
};
