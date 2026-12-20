/**
 * What each role may do on the web, mirroring mobile/lib/core/role.dart and the server's
 * @PreAuthorize rules. The server is the real gate; these only decide which buttons to show.
 */
export type Role = 'RESIDENT' | 'ADMIN' | 'ACCOUNTANT' | 'AUDITOR' | 'SUPER_ADMIN';

const norm = (role: string | null | undefined) => (role ?? '').trim().toUpperCase().replace(/^ROLE_/, '');

export const isStaff = (role: string | null | undefined) => ['ADMIN', 'ACCOUNTANT', 'AUDITOR', 'SUPER_ADMIN'].includes(norm(role));

/** Auditors can read everything and change nothing. */
export const canWrite = (role: string | null | undefined) => norm(role) !== 'AUDITOR' && norm(role) !== '';

/** Bills, payments, expenses, journal, credit, special charges: SUPER_ADMIN, ADMIN, ACCOUNTANT. */
export const canWriteAccounts = (role: string | null | undefined) => isStaff(role) && canWrite(role);

/** Flat credit list and refunds (GET/POST /advances): not auditors. */
export const canSeeCredit = canWriteAccounts;

/** Notices, meetings, polls, discussion moderation: admins only (the server refuses the rest). */
export const canManageCommunity = (role: string | null | undefined) => ['ADMIN', 'SUPER_ADMIN'].includes(norm(role));

/** The society's UPI ID and bank account (B2): admins only; the other staff roles can read them. */
export const canEditPaymentDetails = canManageCommunity;

/** Writing off dues and undoing it (W4): admins only, the accountant cannot give up money owed. */
export const canWriteOff = canManageCommunity;

/** Registration approvals (FT5): admins only. */
export const canApproveRegistrations = canManageCommunity;

/** Helpdesk status changes, assignment and staff comments: admins only (accountants and auditors read). */
export const canWorkHelpdesk = canManageCommunity;

/** The platform page (pending societies) needs PLATFORM_ADMIN among the token's roles. */
export const isPlatformAdmin = (roles: readonly string[]) => roles.map(norm).includes('PLATFORM_ADMIN');

/** FX7 helpdesk moves an admin may make, as ComplaintService.ALLOWED_TRANSITIONS on the server. */
export const nextStatuses = (current: string): ReadonlyArray<readonly [status: string, label: string]> => {
  switch (current) {
    case 'OPEN':
      return [['IN_PROGRESS', 'Start work'], ['CLOSED', 'Close']];
    case 'IN_PROGRESS':
      return [['RESOLVED', 'Mark resolved'], ['OPEN', 'Back to open']];
    case 'RESOLVED':
      return [['CLOSED', 'Close'], ['OPEN', 'Reopen']];
    default:
      return []; // CLOSED: only the resident may reopen, within 7 days
  }
};

export const statusNeedsNote = (from: string, to: string) => to === 'RESOLVED' || (from === 'OPEN' && to === 'CLOSED');

/** A resident may reopen a resolved or closed complaint within 7 days of its resolution. */
export const canReopen = (status: string, resolvedAt: string | null | undefined, now: Date = new Date()) => {
  if (status !== 'RESOLVED' && status !== 'CLOSED') return false;
  if (!resolvedAt) return false;
  const resolved = new Date(resolvedAt).getTime();
  return !Number.isNaN(resolved) && resolved >= now.getTime() - 7 * 24 * 3600 * 1000;
};

/** Where a signed-in person starts: residents get their dashboard, every staff role the admin one. */
export const homePath = (role: string | null | undefined) => (norm(role) === 'RESIDENT' ? '/dashboard' : '/admin/dashboard');
