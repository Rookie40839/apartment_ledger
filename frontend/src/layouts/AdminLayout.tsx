import React from 'react';
import { useAuth } from '../contexts/AuthContext';
import { AppShell, type ShellNavItem } from '../components/AppShell';
import { canApproveRegistrations, canManageCommunity, canWriteAccounts, isPlatformAdmin } from '../services/permissions';

type Show = 'all' | 'admin' | 'accounts' | 'approve' | 'platform';
interface NavItem extends ShellNavItem {
  show: Show;
}

// WB3: each page shows only for roles the server lets in (see services/permissions.ts).
const NAV: NavItem[] = [
  { to: '/admin/dashboard', label: "Dashboard", tab: "Home", show: 'all', icon: ["M3 12l2-2m0 0l7-7 7 7M5 10v10a1 1 0 001 1h3m10-11l2 2m-2-2v10a1 1 0 01-1 1h-3m-6 0a1 1 0 001-1v-4a1 1 0 011-1h2a1 1 0 011 1v4a1 1 0 001 1m-6 0h6"] },
  { to: "/admin/flats", label: "Flats", tab: "Residents", show: 'admin', icon: ["M19 21V5a2 2 0 00-2-2H7a2 2 0 00-2 2v16m14 0h2m-2 0h-5m-9 0H3m2 0h5M9 7h1m-1 4h1m4-4h1m-1 4h1m-5 10v-5a1 1 0 011-1h2a1 1 0 011 1v5m-4 0h4"] },
  { to: '/admin/invites', label: "Invites", show: 'admin', icon: ["M12 4.354a4 4 0 110 5.292M15 21H3v-1a6 6 0 0112 0v1zm0 0h6v-1a6 6 0 00-9-5.197M13 7a4 4 0 11-8 0 4 4 0 018 0z"] },
  { to: '/admin/approvals', label: "Approvals", show: 'approve', icon: ["M12 4.354a4 4 0 110 5.292M15 21H3v-1a6 6 0 0112 0v1zm0 0h6v-1a6 6 0 00-9-5.197M13 7a4 4 0 11-8 0 4 4 0 018 0z"] },
  { to: '/admin/billing/generate', label: "Generate Bills", show: 'accounts', icon: ["M12 6v6m0 0v6m0-6h6m-6 0H6"] },
  { to: '/admin/billing/manage', label: "Bills", tab: "Billing", show: 'all', icon: ["M9 7h6m0 10v-3m-3 3h.01M9 17h.01M9 14h.01M12 14h.01M15 11h.01M12 11h.01M9 11h.01M7 21h10a2 2 0 002-2V5a2 2 0 00-2-2H7a2 2 0 00-2 2v14a2 2 0 002 2z"] },
  { to: '/admin/accounting/payments/record', label: "Record Payment", show: 'accounts', icon: ["M9 12l2 2 4-4m6 2a9 9 0 11-18 0 9 9 0 0118 0z"] },
  { to: '/admin/accounting/adjustments', label: "Payments & Adjustments", show: 'all', icon: ["M3 10h18M7 15h1m4 0h1m-7 4h12a3 3 0 003-3V8a3 3 0 00-3-3H6a3 3 0 00-3 3v8a3 3 0 003 3z"] },
  { to: '/admin/ledger', label: "Society Ledger", tab: "Ledger", show: 'all', icon: ["M3 10h18M7 15h1m4 0h1m-7 4h12a3 3 0 003-3V8a3 3 0 00-3-3H6a3 3 0 00-3 3v8a3 3 0 003 3z"] },
  { to: '/admin/accounting/expenses', label: "Expenses", show: 'all', icon: ["M12 8c-1.657 0-3 .895-3 2s1.343 2 3 2 3 .895 3 2-1.343 2-3 2m0-8c1.11 0 2.08.402 2.599 1M12 8V7m0 1v8m0 0v1m0-1c-1.11 0-2.08-.402-2.599-1M21 12a9 9 0 11-18 0 9 9 0 0118 0z"] },
  { to: "/admin/accounting/reports", label: "Reports", tab: "Reports", show: 'all', icon: ["M9 17v-2m3 2v-4m3 4v-6m2 10H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z"] },
  { to: '/admin/community', label: "Community", show: 'all', icon: ["M17 20h5v-2a3 3 0 00-5.356-1.857M17 20H7m10 0v-2c0-.656-.126-1.283-.356-1.857M7 20H2v-2a3 3 0 015.356-1.857M7 20v-2c0-.656.126-1.283.356-1.857m0 0a5.002 5.002 0 019.288 0M15 7a3 3 0 11-6 0 3 3 0 016 0zm6 3a2 2 0 11-4 0 2 2 0 014 0zM7 10a2 2 0 11-4 0 2 2 0 014 0z"] },
  { to: '/admin/helpdesk', label: "Helpdesk", show: 'all', icon: ["M18.364 5.636l-3.536 3.536m0 5.656l3.536 3.536M9.172 9.172L5.636 5.636m3.536 9.192l-3.536 3.536M21 12a9 9 0 11-18 0 9 9 0 0118 0zm-5 0a4 4 0 11-8 0 4 4 0 018 0z"] },
  { to: '/admin/documents', label: "Documents", show: 'admin', icon: ["M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z"] },
  { to: '/admin/notifications', label: "Notifications", show: 'all', icon: ["M15 17h5l-1.405-1.405A2.032 2.032 0 0118 14.158V11a6.002 6.002 0 00-4-5.659V5a2 2 0 10-4 0v.341C7.67 6.165 6 8.388 6 11v3.159c0 .538-.214 1.055-.595 1.436L4 17h5m6 0v1a3 3 0 11-6 0v-1m6 0H9"] },
  { to: '/admin/settings', label: "Settings", show: 'all', icon: ["M10.325 4.317c.426-1.756 2.924-1.756 3.35 0a1.724 1.724 0 002.573 1.066c1.543-.94 3.31.826 2.37 2.37a1.724 1.724 0 001.065 2.572c1.756.426 1.756 2.924 0 3.35a1.724 1.724 0 00-1.066 2.573c.94 1.543-.826 3.31-2.37 2.37a1.724 1.724 0 00-2.572 1.065c-.426 1.756-2.924 1.756-3.35 0a1.724 1.724 0 00-2.573-1.066c-1.543.94-3.31-.826-2.37-2.37a1.724 1.724 0 00-1.065-2.572c-1.756-.426-1.756-2.924 0-3.35a1.724 1.724 0 001.066-2.573c-.94-1.543.826-3.31 2.37-2.37.996.608 2.296.07 2.572-1.065z", "M15 12a3 3 0 11-6 0 3 3 0 016 0z"] },
  { to: '/admin/audit', label: "Audit Log", show: 'all', icon: ["M9 12l2 2 4-4m5.618-4.016A11.955 11.955 0 0112 2.944a11.955 11.955 0 01-8.618 3.04A12.02 12.02 0 003 9c0 5.591 3.824 10.29 9 11.622 5.176-1.332 9-6.03 9-11.622 0-1.042-.133-2.052-.382-3.016z"] },
  { to: '/admin/platform', label: "Platform: New Societies", show: 'platform', icon: ["M9 12l2 2 4-4m5.618-4.016A11.955 11.955 0 0112 2.944a11.955 11.955 0 01-8.618 3.04A12.02 12.02 0 003 9c0 5.591 3.824 10.29 9 11.622 5.176-1.332 9-6.03 9-11.622 0-1.042-.133-2.052-.382-3.016z"] },
  { to: '/admin/profile', label: "My Profile", show: 'all', icon: ["M16 7a4 4 0 11-8 0 4 4 0 018 0zM12 14a7 7 0 00-7 7h14a7 7 0 00-7-7z"] },
];

export const AdminLayout: React.FC = () => {
  const { role, roles } = useAuth();
  const allowed = (show: Show) =>
    show === 'all' ||
    (show === 'admin' && canManageCommunity(role)) ||
    (show === 'accounts' && canWriteAccounts(role)) ||
    (show === 'approve' && canApproveRegistrations(role)) ||
    (show === 'platform' && isPlatformAdmin(roles));
  const nav = NAV.filter((item) => allowed(item.show));
  // WB4: the phone tab bar, as in the Canva admin screens (Home, Residents, Billing, Ledger, Helpdesk).
  const tabPaths = ['/admin/dashboard', canManageCommunity(role) ? '/admin/flats' : '/admin/accounting/reports', '/admin/billing/manage', '/admin/ledger', '/admin/helpdesk'];
  const tabs = tabPaths.map((p) => nav.find((n) => n.to === p)).filter((n): n is NavItem => !!n);
  const roleLabel = (role ?? '').replace('_', ' ');

  return (
    <AppShell
      nav={nav}
      tabs={tabs}
      subtitle={role === 'AUDITOR' ? 'Admin portal · read only' : 'Admin portal'}
      pill={() => (
        <span className="hidden sm:inline-flex items-center h-8 px-3 rounded-full bg-[var(--color-ink)] text-[var(--color-warning)] font-mono text-[12px] font-medium tracking-wider shadow-[0_3px_8px_rgb(16_36_29/0.2)]" title={role === 'AUDITOR' ? 'Read only' : undefined}>
          {roleLabel}{role === 'AUDITOR' ? ' · READ ONLY' : ''}
        </span>
      )}
    />
  );
};
