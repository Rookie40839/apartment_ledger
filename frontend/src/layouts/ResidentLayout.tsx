import React from 'react';
import { AppShell, type ShellNavItem } from '../components/AppShell';

const HOME = ['M3 12l2-2m0 0l7-7 7 7M5 10v10a1 1 0 001 1h3m10-11l2 2m-2-2v10a1 1 0 01-1 1h-3m-6 0a1 1 0 001-1v-4a1 1 0 011-1h2a1 1 0 011 1v4a1 1 0 001 1m-6 0h6'];
const DUES = ['M3 10h18M7 15h1m4 0h1m-7 4h12a3 3 0 003-3V8a3 3 0 00-3-3H6a3 3 0 00-3 3v8a3 3 0 003 3z'];
const HELPDESK = ['M18.364 5.636l-3.536 3.536m0 5.656l3.536 3.536M9.172 9.172L5.636 5.636m3.536 9.192l-3.536 3.536M21 12a9 9 0 11-18 0 9 9 0 0118 0zm-5 0a4 4 0 11-8 0 4 4 0 018 0z'];
const DOCS = ['M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z'];
const COMMUNITY = ['M11 5.882V19.24a1.76 1.76 0 01-3.417.592l-2.147-6.15M18 13a3 3 0 100-6M5.436 13.683A4.001 4.001 0 017 6h1.832c4.1 0 7.625-1.234 9.168-3v14c-1.543-1.766-5.067-3-9.168-3H7a3.988 3.988 0 01-1.564-.317z'];
const BELL = ['M15 17h5l-1.405-1.405A2.032 2.032 0 0118 14.158V11a6.002 6.002 0 00-4-5.659V5a2 2 0 10-4 0v.341C7.67 6.165 6 8.388 6 11v3.159c0 .538-.214 1.055-.595 1.436L4 17h5m6 0v1a3 3 0 11-6 0v-1m6 0H9'];
const PROFILE = ['M16 7a4 4 0 11-8 0 4 4 0 018 0zM12 14a7 7 0 00-7 7h14a7 7 0 00-7-7z'];

const NAV: ShellNavItem[] = [
  { to: '/dashboard', label: 'My Home', tab: 'Home', icon: HOME },
  { to: '/resident/dues', label: 'My Dues', tab: 'Dues', icon: DUES },
  { to: '/resident/complaints', label: 'Complaints', tab: 'Helpdesk', icon: HELPDESK },
  { to: '/resident/community', label: 'Community', tab: 'Community', icon: COMMUNITY },
  { to: '/resident/documents', label: 'Documents', icon: DOCS },
  { to: '/resident/notifications', label: 'Notifications', tab: 'Alerts', icon: BELL },
  { to: '/resident/profile', label: 'My Profile', icon: PROFILE },
];

// WB4: the phone tab bar from the Canva resident screens (Home, Dues, Helpdesk, Community, Alerts).
const TABS = NAV.filter((n) => n.tab);

export const ResidentLayout: React.FC = () => (
  <AppShell
    nav={NAV}
    tabs={TABS}
    pill={(me) =>
      me?.aptCode ? (
        <span className="hidden sm:inline-flex items-center h-7 px-3 rounded-full bg-[var(--color-warning-soft)] border border-[var(--color-warning)] text-[var(--color-forest-dark)] font-mono text-[11px] tracking-wider" title="Your apartment code">
          {me.aptCode}
        </span>
      ) : null
    }
  />
);
