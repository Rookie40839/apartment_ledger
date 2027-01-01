/** The "To confirm" tab of Payments & adjustments. */
export const TO_CONFIRM_ROUTE = '/admin/accounting/adjustments?tab=to-confirm';
/** Its "Flagged payments" tab. */
export const FLAGGED_ROUTE = '/admin/accounting/adjustments?tab=flagged';

/**
 * Notification links are written by the server for the mobile app (NotificationListener,
 * CommunityService, PollService, ComplaintService, ReminderScheduler). This turns one into a web
 * route that exists, so a click never lands on the catch-all redirect.
 */
export const webRouteFor = (link: string | null | undefined, resident: boolean): string => {
  const home = resident ? '/dashboard' : '/admin/dashboard';
  if (!link) return home;
  const path = link.split(/[?#]/)[0];
  const seg = path.split('/').filter(Boolean);

  if (resident) {
    if (seg[0] === 'resident' && seg[1] === 'bills' && seg[2]) return `/resident/dues/${seg[2]}`;
    if (seg[0] === 'resident' && seg[1] === 'dues' && seg[2] === 'bill' && seg[3]) return `/resident/dues/${seg[3]}`;
    if (seg[0] === 'resident' && (seg[1] === 'payments' || seg[1] === 'dues')) return '/resident/dues';
    if (seg[0] === 'resident' && (seg[1] === 'helpdesk' || seg[1] === 'complaints')) return seg[2] ? `/resident/complaints/${seg[2]}` : '/resident/complaints';
    if (seg[0] === 'community' || (seg[0] === 'resident' && seg[1] === 'community')) return '/resident/community';
    return home;
  }
  if (seg[0] === 'admin' && seg[1] === 'helpdesk') return seg[2] ? `/admin/helpdesk/${seg[2]}` : '/admin/helpdesk';
  if (path === '/admin/accounting/payments/submitted') return TO_CONFIRM_ROUTE;
  if (seg[0] === 'admin' && seg[1] === 'approvals') return '/admin/approvals';
  if (path === '/admin/community/discussions') return '/admin/community?tab=discussions';
  if (seg[0] === 'community') return '/admin/community';
  return home;
};
