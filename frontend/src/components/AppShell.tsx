import React, { useEffect, useState } from 'react';
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';
import { AdStrip } from './AdStrip';
import { NotificationBell } from './NotificationBell';
import { PwaBanners } from './PwaBanners';
import { disableWebPush } from '../services/webPush';
import { initialsOf } from '../services/format';
import { useMe } from '../hooks/useMe';

export interface ShellNavItem {
  to: string;
  label: string;
  /** Short label for the phone tab bar. */
  tab?: string;
  icon: string[];
}

const Icon: React.FC<{ paths: string[]; className?: string }> = ({ paths, className = 'h-5 w-5' }) => (
  <svg xmlns="http://www.w3.org/2000/svg" className={className} fill="none" viewBox="0 0 24 24" stroke="currentColor" aria-hidden="true">
    {paths.map((d) => <path key={d} strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.8} d={d} />)}
  </svg>
);

const initials = initialsOf;

/** How far the page is scrolled (0..1), for the thin progress line under the top bar. */
const useScrollProgress = () => {
  const [p, setP] = useState(0);
  useEffect(() => {
    const on = () => {
      const max = document.documentElement.scrollHeight - window.innerHeight;
      setP(max > 0 ? Math.min(1, window.scrollY / max) : 0);
    };
    on();
    window.addEventListener('scroll', on, { passive: true });
    window.addEventListener('resize', on);
    return () => {
      window.removeEventListener('scroll', on);
      window.removeEventListener('resize', on);
    };
  }, []);
  return p;
};


const LOGOUT_ICON = ['M17 16l4-4m0 0l-4-4m4 4H7m6 4v1a3 3 0 01-3 3H6a3 3 0 01-3-3V7a3 3 0 013-3h4a3 3 0 013 3v1'];
const MENU_ICON = ['M4 6h16M4 12h16M4 18h16'];
const CLOSE_ICON = ['M6 18L18 6M6 6l12 12'];

/**
 * WB4: the Canva layout for every signed-in page. Wide screens get a sidebar; phones get the top bar,
 * a slide-in menu with every page, and a bottom tab bar with the main ones (like the Android app).
 */
export const AppShell: React.FC<{
  nav: ShellNavItem[];
  tabs: ShellNavItem[];
  /** The pill next to the title: the role for staff, the apartment code for residents. */
  pill: (me: { aptCode?: string | null } | null) => React.ReactNode;
  subtitle?: string;
}> = ({ nav, tabs, pill, subtitle }) => {
  const { logout } = useAuth();
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const me = useMe();
  const [menuOpen, setMenuOpen] = useState(false);
  const progress = useScrollProgress();

  // Close the phone menu whenever the page changes.
  useEffect(() => setMenuOpen(false), [pathname]);

  const handleLogout = async () => {
    // Stop push to this browser before the session ends (the call needs the access token).
    await disableWebPush();
    logout();
    navigate('/login');
  };

  const sideLink = ({ isActive }: { isActive: boolean }) =>
    `flex items-center gap-3 px-3 py-2.5 rounded-[var(--radius-input)] text-sm transition-colors duration-150 ${
      isActive
        ? 'bg-[var(--color-ink)] text-white font-semibold shadow-[0_4px_10px_rgb(16_36_29/0.18)]'
        : 'text-[var(--color-text-muted)] hover:bg-[var(--color-page)] hover:text-[var(--color-text)]'
    }`;

  const navList = (
    <>
      <nav className="flex-1 p-3 space-y-0.5 overflow-y-auto" aria-label="Main">
        {nav.map((item) => (
          <NavLink key={item.to} to={item.to} className={sideLink} end={item.to === '/dashboard' || item.to === '/admin/dashboard'}>
            <Icon paths={item.icon} />
            {item.label}
          </NavLink>
        ))}
      </nav>
      <div className="p-3 border-t border-[var(--color-border)]">
        <button
          onClick={handleLogout}
          className="flex items-center gap-3 w-full px-3 py-2.5 rounded-[var(--radius-input)] text-sm text-[var(--color-text-muted)] hover:text-[var(--color-danger)] hover:bg-[var(--color-danger-soft)] transition-colors"
        >
          <Icon paths={LOGOUT_ICON} />
          Sign out
        </button>
      </div>
    </>
  );

  const brand = (
    <div className="flex items-center gap-2.5 min-w-0">
      <span className="w-9 h-9 shrink-0 rounded-[10px] bg-[var(--color-forest)] text-white grid place-items-center text-sm font-bold shadow-[0_3px_8px_rgb(20_56_44/0.3)]" aria-hidden="true">AL</span>
      <span className="min-w-0">
        <span className="block font-bold text-[17px] leading-tight text-[var(--color-text)] truncate">ApartmentLedger</span>
        {subtitle && <span className="block eyebrow text-[10px] truncate">{subtitle}</span>}
      </span>
    </div>
  );

  return (
    <div className="min-h-screen bg-[var(--color-page)] lg:flex">
      {/* Wide screens: fixed sidebar */}
      <aside className="hidden lg:flex lg:flex-col w-64 shrink-0 bg-[#E4EBE6] border-r border-[var(--color-border)] h-screen sticky top-0">
        <div className="h-16 px-4 flex items-center">{brand}</div>
        {navList}
      </aside>

      {/* Phones and tablets: slide-in menu */}
      {menuOpen && (
        <div className="lg:hidden fixed inset-0 z-40" role="dialog" aria-modal="true" aria-label="Menu">
          <div className="absolute inset-0 bg-[var(--color-ink)]/50" onClick={() => setMenuOpen(false)} />
          <aside className="absolute inset-y-0 left-0 w-72 max-w-[85%] bg-[var(--color-surface)] flex flex-col shadow-xl pt-[env(safe-area-inset-top)]">
            <div className="h-16 px-4 flex items-center justify-between border-b border-[var(--color-border)]">
              {brand}
              <button onClick={() => setMenuOpen(false)} aria-label="Close menu" className="p-2 rounded-lg text-[var(--color-text-muted)] hover:bg-[var(--color-page)]">
                <Icon paths={CLOSE_ICON} />
              </button>
            </div>
            {navList}
          </aside>
        </div>
      )}

      <div className="flex-1 min-w-0 flex flex-col">
        <header className={`sticky top-0 z-30 bg-[var(--color-page)]/90 backdrop-blur pt-[env(safe-area-inset-top)] transition-shadow ${progress > 0 ? 'shadow-[0_1px_0_var(--color-border)]' : ''}`}>
          <div className="h-16 px-3 sm:px-6 flex items-center gap-2">
            <button onClick={() => setMenuOpen(true)} aria-label="Open menu" className="lg:hidden p-2 -ml-1 rounded-lg text-[var(--color-text)] hover:bg-[var(--color-page)]">
              <Icon paths={MENU_ICON} className="h-6 w-6" />
            </button>
            <div className="lg:hidden min-w-0 flex-1">{brand}</div>
            <div className="hidden lg:block flex-1" />
            <div className="flex items-center gap-2 sm:gap-3 shrink-0">
              {pill(me)}
              <NotificationBell />
              <span
                className="w-10 h-10 rounded-full bg-[var(--color-action-soft)] text-[var(--color-forest)] grid place-items-center text-xs font-bold"
                title={me?.fullName ?? undefined}
                aria-label={me?.fullName ? `Signed in as ${me.fullName}` : 'Signed in'}
              >
                {initials(me?.fullName)}
              </span>
            </div>
          </div>
          <div aria-hidden="true" className="absolute left-0 bottom-0 h-[2px] bg-[var(--color-action)] transition-[width] duration-100" style={{ width: `${progress * 100}%` }} />
        </header>

        <main className="flex-1 w-full max-w-6xl mx-auto px-4 sm:px-8 py-5 pb-28 lg:pb-10">
          <PwaBanners />
          <AdStrip placement="TOP" />
          <div key={pathname} className="al-page">
            <Outlet />
          </div>
          <AdStrip placement="BOTTOM" />
        </main>

        {/* Phones: bottom tab bar with the main pages */}
        <nav
          aria-label="Quick"
          className="lg:hidden fixed bottom-0 inset-x-0 z-30 bg-[var(--color-surface)] border-t border-[var(--color-border)] pb-[env(safe-area-inset-bottom)]"
        >
          <ul className="grid" style={{ gridTemplateColumns: `repeat(${tabs.length}, minmax(0, 1fr))` }}>
            {tabs.map((t) => (
              <li key={t.to}>
                <NavLink
                  to={t.to}
                  end={t.to === '/dashboard' || t.to === '/admin/dashboard'}
                  className={({ isActive }) =>
                    `flex flex-col items-center justify-center gap-0.5 h-[68px] text-[11px] ${
                      isActive ? 'text-[var(--color-ink)] font-semibold' : 'text-[var(--color-text-muted)]'
                    }`
                  }
                >
                  {({ isActive }) => (
                    <>
                      <span className={`px-4 py-1 rounded-full transition-colors duration-200 ${isActive ? 'bg-[var(--color-action-soft)]' : ''}`}>
                        <Icon paths={t.icon} />
                      </span>
                      {t.tab ?? t.label}
                    </>
                  )}
                </NavLink>
              </li>
            ))}
          </ul>
        </nav>
      </div>
    </div>
  );
};
