import React from 'react';
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';
import { AdStrip } from './AdStrip';
import { NavPill } from './NavPill';
import { PwaBanners } from './PwaBanners';
import { disableWebPush } from '../services/webPush';
import type { ShellNavItem } from '../services/navItems';
import { useMe, type Me } from '../hooks/useMe';

const Icon: React.FC<{ paths: string[] }> = ({ paths }) => (
  <svg xmlns="http://www.w3.org/2000/svg" className="h-5 w-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" aria-hidden="true">
    {paths.map((d) => <path key={d} strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.8} d={d} />)}
  </svg>
);

/**
 * The layout of every signed-in page: the floating navigation pill at the top, and on phones also a
 * bottom tab bar with the main pages (like the Android app).
 */
export const AppShell: React.FC<{
  nav: ShellNavItem[];
  tabs: ShellNavItem[];
  /** Shown under the name in the account menu: the role for staff, the apartment code for residents. */
  badge: (me: Me | null) => string | null | undefined;
}> = ({ nav, tabs, badge }) => {
  const { logout } = useAuth();
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const me = useMe();

  const handleLogout = async () => {
    // Stop push to this browser before the session ends (the call needs the access token).
    await disableWebPush();
    logout();
    navigate('/login');
  };

  return (
    <div className="min-h-screen bg-[var(--color-page)]">
      <NavPill nav={nav} me={me} badge={badge(me)} onSignOut={handleLogout} />

      <main className="w-full max-w-6xl mx-auto px-4 sm:px-8 pt-[calc(6rem+env(safe-area-inset-top))] pb-28 lg:pb-10">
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
                      <Icon paths={t.icon ?? []} />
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
  );
};
