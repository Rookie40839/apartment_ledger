/** WB4 (DS2 parity): which web page shows house ads, and which ad links may open. Pure, unit-tested. */

/** Screens the server never serves ads on (AdService.EXCLUDED_SCREENS). */
export const EXCLUDED_SCREENS = ['PAYMENT', 'RECEIPT', 'REGISTRATION', 'OTP', 'DELETE_ACCOUNT'] as const;

/**
 * The ad "screen" for a web route, using the names the Android app sends. Null means the page shows no
 * ad: Android only shows them on these screens, and every payment, receipt, sign-in, registration and
 * account page stays ad-free (a bill's page is where Razorpay checkout and receipts live).
 */
export const adScreenFor = (pathname: string): string | null => {
  const p = pathname.replace(/\/+$/, '') || '/';
  const exact: Record<string, string> = {
    '/dashboard': 'HOME',
    '/admin/dashboard': 'HOME',
    '/resident/dues': 'DUES',
    '/resident/complaints': 'HELPDESK',
    '/admin/helpdesk': 'HELPDESK',
    '/resident/documents': 'DOCUMENTS',
    '/admin/documents': 'DOCUMENTS',
    '/admin/ledger': 'LEDGER',
    '/admin/flats': 'RESIDENTS',
  };
  return exact[p] ?? null;
};

/** An ad's link opens only when it is https (same rule as mobile's HouseAd.safeLink). */
export const safeAdLink = (url: string | null | undefined): string | null => {
  if (!url) return null;
  try {
    const u = new URL(url);
    return u.protocol === 'https:' ? u.toString() : null;
  } catch {
    return null;
  }
};
