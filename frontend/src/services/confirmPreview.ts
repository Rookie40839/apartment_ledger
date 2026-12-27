import type { components } from '../api/types';

/** Same as rupees() in dues.ts, which this file cannot import in node tests (it loads the API client). */
const rupees = (paise: number | null | undefined) =>
  `₹${((paise ?? 0) / 100).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;

/** L1: what confirming or recording a payment would do, from the server, before it happens. */
export type ConfirmPreview = components['schemas']['ConfirmPreviewDto'];

/** Something the treasurer must see first (late fees removed or added, or L2 credit); otherwise one click as before. */
export const needsReview = (p: ConfirmPreview): boolean =>
  (p.lateFeeRemovedPaise ?? 0) > 0 || (p.lateFeeAddedPaise ?? 0) > 0 || (p.creditPaise ?? 0) > 0;

/** What the screen showed, so the server can refuse if the payment changed since. */
export const confirmBody = (p: ConfirmPreview) => ({
  expectedLateFeeRemovedPaise: p.lateFeeRemovedPaise ?? 0,
  expectedCreditPaise: p.creditPaise ?? 0,
  expectedLateFeeAddedPaise: p.lateFeeAddedPaise ?? 0,
});

/** "November 2026", from an ISO date. */
export const monthName = (iso: string): string => {
  const [y, m] = iso.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, 1)).toLocaleDateString('en-IN', { month: 'long', year: 'numeric', timeZone: 'UTC' });
};

/** "10 Dec 2026", from an ISO date, read as a calendar day (no time zone shift). */
export const dayLabel = (iso?: string | null): string => {
  if (!iso) return '-';
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d)).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' });
};

/** The sentence after "Paid on <date>." */
export const reviewLines = (p: ConfirmPreview, verb: 'Confirming' | 'Recording', flat?: string): string[] => {
  const lines: string[] = [];
  if ((p.lateFeeRemovedPaise ?? 0) > 0) lines.push(`${verb} removes ${rupees(p.lateFeeRemovedPaise)} of late fees charged after that date.`);
  if ((p.lateFeeAddedPaise ?? 0) > 0) {
    lines.push(`${verb} adds ${rupees(p.lateFeeAddedPaise)} of late fee that was held back while this payment waited, because it was not paid before the fee was due.`);
  }
  if ((p.creditPaise ?? 0) > 0) {
    lines.push(`${rupees(p.creditPaise)} will be kept as credit for ${flat || 'the flat'}.`);
    const months = p.creditPaysMonths ?? [];
    if (months.length > 0) lines.push(`It will pay ${months.map(monthName).join(', then ')} first.`);
  }
  return lines;
};
