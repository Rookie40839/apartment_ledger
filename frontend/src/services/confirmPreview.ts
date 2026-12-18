import type { components } from '../api/types';

/** Same as rupees() in dues.ts, which this file cannot import in node tests (it loads the API client). */
const rupees = (paise: number | null | undefined) =>
  `₹${((paise ?? 0) / 100).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;

/** L1: what confirming or recording a payment would do, from the server, before it happens. */
export type ConfirmPreview = components['schemas']['ConfirmPreviewDto'];

/** Something the treasurer must see first; otherwise the payment goes through in one click as before. */
export const needsReview = (p: ConfirmPreview): boolean => (p.lateFeeRemovedPaise ?? 0) > 0;

/** What the screen showed, so the server can refuse if the payment changed since. */
export const confirmBody = (p: ConfirmPreview) => ({ expectedLateFeeRemovedPaise: p.lateFeeRemovedPaise ?? 0 });

/** "10 Dec 2026", from an ISO date, read as a calendar day (no time zone shift). */
export const dayLabel = (iso?: string | null): string => {
  if (!iso) return '-';
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d)).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' });
};

/** The sentence after "Paid on <date>." */
export const reviewLines = (p: ConfirmPreview, verb: 'Confirming' | 'Recording'): string[] =>
  needsReview(p) ? [`${verb} removes ${rupees(p.lateFeeRemovedPaise)} of late fees charged after that date.`] : [];
