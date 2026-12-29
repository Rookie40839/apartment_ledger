import React from 'react';
import { Link } from 'react-router-dom';
import { loginPath, type AuthTab } from '../services/authTabs';

const TABS: ReadonlyArray<readonly [AuthTab, string, string]> = [
  ['resident', 'Resident', loginPath('resident')],
  ['admin', 'Admin', loginPath('admin')],
  ['register', 'Register society', '/register'],
];

/**
 * The see-through pill above the sign-in and society registration forms. It only says who a form is
 * for: the server knows each account's role, so signing in works from either sign-in tab.
 */
export const AuthTabs: React.FC<{ active: AuthTab }> = ({ active }) => (
  <nav
    aria-label="Sign in or register"
    className="mb-6 grid grid-cols-[3fr_3fr_4fr] rounded-full border border-white/70 bg-white/35 p-1 shadow-[0_6px_20px_rgb(16_36_29/.10)] backdrop-blur-md"
  >
    {TABS.map(([tab, label, to]) => (
      <Link
        key={tab}
        to={to}
        aria-current={tab === active ? 'page' : undefined}
        className={`grid place-items-center rounded-full px-1.5 py-2.5 text-center text-[13px] sm:text-sm transition-colors ${
          tab === active
            ? 'bg-white/90 font-semibold text-[var(--color-text)] shadow-sm'
            : 'font-medium text-[var(--color-neutral-600)] hover:text-[var(--color-text)]'
        }`}
      >
        {label}
      </Link>
    ))}
  </nav>
);
