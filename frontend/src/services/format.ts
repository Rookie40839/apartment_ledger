/** Display helpers for the mockup redesign (pure, unit-tested). */

/** Short rupees for society-wide totals: ₹24.6L, ₹3.4K, ₹1.2Cr, ₹950. */
export const compactRupees = (paise: number): string => {
  if (paise < 0) return `-${compactRupees(-paise)}`;
  const rupees = paise / 100;
  if (rupees >= 1e7) return `₹${(rupees / 1e7).toFixed(1)}Cr`;
  if (rupees >= 1e5) return `₹${(rupees / 1e5).toFixed(1)}L`;
  if (rupees >= 1e3) return `₹${(rupees / 1e3).toFixed(1)}K`;
  return `₹${Math.round(rupees)}`;
};

/** Whole rupees with Indian grouping: 350000 paise -> "₹3,500". */
export const wholeRupees = (paise: number): string =>
  `${paise < 0 ? '-' : ''}₹${Math.round(Math.abs(paise) / 100).toLocaleString('en-IN')}`;

/** Initials for an avatar: "Priya Rao" -> "PR". */
export const initialsOf = (name?: string | null): string =>
  (name ?? '')
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((w) => w[0]!.toUpperCase())
    .join('') || '?';

/** "UPI", "Cheque", "Bank transfer": a payment method as people write it. */
export const methodLabel = (m?: string | null): string => {
  if (!m) return '';
  const known: Record<string, string> = { UPI: 'UPI', NEFT: 'NEFT', RTGS: 'RTGS', IMPS: 'IMPS', CARD: 'Card', CASH: 'Cash', CHEQUE: 'Cheque', BANK_TRANSFER: 'Bank transfer' };
  return known[m] ?? (m.charAt(0) + m.slice(1).toLowerCase()).replace(/_/g, ' ');
};

/** "A-101": the block is added only when the number does not already start with it. */
export const flatLabel = (f: { block?: string | null; flatNumber: string }) =>
  f.block && !f.flatNumber.toUpperCase().startsWith(`${f.block.toUpperCase()}-`) ? `${f.block}-${f.flatNumber}` : f.flatNumber;
