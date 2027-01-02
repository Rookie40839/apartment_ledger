import type { NavLinkItem } from './navGroups.ts';
import { canApproveRegistrations, canManageCommunity, canWriteAccounts, isPlatformAdmin } from './permissions.ts';

export interface ShellNavItem extends NavLinkItem {
  /** Short label for the phone tab bar. */
  tab?: string;
  /** Drawn in the phone tab bar, so only the pages that can be a tab have one. */
  icon?: string[];
}

type Show = 'all' | 'admin' | 'accounts' | 'approve' | 'platform';

// WB3: each page shows only for roles the server lets in (see permissions.ts).
const ADMIN_NAV: (ShellNavItem & { show: Show })[] = [
  { to: '/admin/dashboard', label: 'Dashboard', group: 'Home', tab: 'Home', show: 'all', icon: ['M3 12l2-2m0 0l7-7 7 7M5 10v10a1 1 0 001 1h3m10-11l2 2m-2-2v10a1 1 0 01-1 1h-3m-6 0a1 1 0 001-1v-4a1 1 0 011-1h2a1 1 0 011 1v4a1 1 0 001 1m-6 0h6'] },
  { to: '/admin/billing/manage', label: 'Bills', group: 'Billing', tab: 'Billing', show: 'all', icon: ['M9 7h6m0 10v-3m-3 3h.01M9 17h.01M9 14h.01M12 14h.01M15 11h.01M12 11h.01M9 11h.01M7 21h10a2 2 0 002-2V5a2 2 0 00-2-2H7a2 2 0 00-2 2v14a2 2 0 002 2z'] },
  { to: '/admin/billing/generate', label: 'Generate Bills', group: 'Billing', show: 'accounts' },
  { to: '/admin/accounting/payments/record', label: 'Record Payment', group: 'Billing', show: 'accounts' },
  { to: '/admin/accounting/adjustments', label: 'Payments & Adjustments', group: 'Billing', show: 'all' },
  { to: '/admin/ledger', label: 'Society Ledger', group: 'Accounts', tab: 'Ledger', show: 'all', icon: ['M3 10h18M7 15h1m4 0h1m-7 4h12a3 3 0 003-3V8a3 3 0 00-3-3H6a3 3 0 00-3 3v8a3 3 0 003 3z'] },
  { to: '/admin/accounting/expenses', label: 'Expenses', group: 'Accounts', show: 'all' },
  { to: '/admin/accounting/reports', label: 'Reports', group: 'Accounts', tab: 'Reports', show: 'all', icon: ['M9 17v-2m3 2v-4m3 4v-6m2 10H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z'] },
  { to: '/admin/flats', label: 'Flats', group: 'Residents', tab: 'Residents', show: 'admin', icon: ['M19 21V5a2 2 0 00-2-2H7a2 2 0 00-2 2v16m14 0h2m-2 0h-5m-9 0H3m2 0h5M9 7h1m-1 4h1m4-4h1m-1 4h1m-5 10v-5a1 1 0 011-1h2a1 1 0 011 1v5m-4 0h4'] },
  { to: '/admin/invites', label: 'Invites', group: 'Residents', show: 'admin' },
  { to: '/admin/approvals', label: 'Approvals', group: 'Residents', show: 'approve' },
  { to: '/admin/community', label: 'Community', group: 'Society', show: 'all' },
  { to: '/admin/helpdesk', label: 'Helpdesk', group: 'Society', show: 'all', icon: ['M18.364 5.636l-3.536 3.536m0 5.656l3.536 3.536M9.172 9.172L5.636 5.636m3.536 9.192l-3.536 3.536M21 12a9 9 0 11-18 0 9 9 0 0118 0zm-5 0a4 4 0 11-8 0 4 4 0 018 0z'] },
  { to: '/admin/documents', label: 'Documents', group: 'Society', show: 'admin' },
  { to: '/admin/notifications', label: 'Notifications', show: 'all' },
  { to: '/admin/profile', label: 'My Profile', group: 'Account', show: 'all' },
  { to: '/admin/settings', label: 'Settings', group: 'Account', show: 'all' },
  { to: '/admin/audit', label: 'Audit Log', group: 'Account', show: 'all' },
  { to: '/admin/platform', label: 'Platform: New Societies', group: 'Account', show: 'platform' },
];

export const adminNav = (role: string | null, roles: readonly string[]): ShellNavItem[] => {
  const allowed: Record<Show, boolean> = {
    all: true,
    admin: canManageCommunity(role),
    accounts: canWriteAccounts(role),
    approve: canApproveRegistrations(role),
    platform: isPlatformAdmin(roles),
  };
  return ADMIN_NAV.filter((item) => allowed[item.show]);
};

/** WB4: the phone tab bar, as in the Canva admin screens (Home, Residents, Billing, Ledger, Helpdesk). */
export const adminTabs = (role: string | null, nav: readonly ShellNavItem[]): ShellNavItem[] =>
  ['/admin/dashboard', canManageCommunity(role) ? '/admin/flats' : '/admin/accounting/reports', '/admin/billing/manage', '/admin/ledger', '/admin/helpdesk']
    .map((p) => nav.find((n) => n.to === p))
    .filter((n): n is ShellNavItem => !!n);

export const residentNav: ShellNavItem[] = [
  { to: '/dashboard', label: 'My Home', group: 'Home', tab: 'Home', icon: ['M3 12l2-2m0 0l7-7 7 7M5 10v10a1 1 0 001 1h3m10-11l2 2m-2-2v10a1 1 0 01-1 1h-3m-6 0a1 1 0 001-1v-4a1 1 0 011-1h2a1 1 0 011 1v4a1 1 0 001 1m-6 0h6'] },
  { to: '/resident/dues', label: 'My Dues', group: 'My Dues', tab: 'Dues', icon: ['M3 10h18M7 15h1m4 0h1m-7 4h12a3 3 0 003-3V8a3 3 0 00-3-3H6a3 3 0 00-3 3v8a3 3 0 003 3z'] },
  { to: '/resident/complaints', label: 'Complaints', group: 'Complaints', tab: 'Helpdesk', icon: ['M18.364 5.636l-3.536 3.536m0 5.656l3.536 3.536M9.172 9.172L5.636 5.636m3.536 9.192l-3.536 3.536M21 12a9 9 0 11-18 0 9 9 0 0118 0zm-5 0a4 4 0 11-8 0 4 4 0 018 0z'] },
  { to: '/resident/community', label: 'Community', group: 'Community', tab: 'Community', icon: ['M11 5.882V19.24a1.76 1.76 0 01-3.417.592l-2.147-6.15M18 13a3 3 0 100-6M5.436 13.683A4.001 4.001 0 017 6h1.832c4.1 0 7.625-1.234 9.168-3v14c-1.543-1.766-5.067-3-9.168-3H7a3.988 3.988 0 01-1.564-.317z'] },
  { to: '/resident/documents', label: 'Documents', group: 'Documents' },
  { to: '/resident/notifications', label: 'Notifications', tab: 'Alerts', icon: ['M15 17h5l-1.405-1.405A2.032 2.032 0 0118 14.158V11a6.002 6.002 0 00-4-5.659V5a2 2 0 10-4 0v.341C7.67 6.165 6 8.388 6 11v3.159c0 .538-.214 1.055-.595 1.436L4 17h5m6 0v1a3 3 0 11-6 0v-1m6 0H9'] },
  { to: '/resident/profile', label: 'My Profile', group: 'Account' },
];

/** WB4: the phone tab bar from the Canva resident screens (Home, Dues, Helpdesk, Community, Alerts). */
export const residentTabs = residentNav.filter((n) => n.tab);
