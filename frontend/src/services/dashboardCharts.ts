/** V5: the admin dashboard's charts, from the server's figures. Pure, so unit-tested. */

export interface CollectionPoint { month?: string; expectedPaise?: number; collectedPaise?: number }
export interface ExpensePoint { month?: string; amountPaise?: number }

/** "2026-12-01" -> "Dec". Read as text, so no time zone can move it to another month. */
export const shortMonth = (iso = ''): string =>
  ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'][Number(iso.slice(5, 7)) - 1] ?? '';

/** For axis labels: 12500000 paise -> "₹1.25L". Tooltips and tables show the exact amount. */
export const compactRupees = (paise: number): string =>
  `₹${new Intl.NumberFormat('en-IN', { notation: 'compact', maximumFractionDigits: 2 }).format(paise / 100)}`;

export const collectionRows = (points: readonly CollectionPoint[] = []) =>
  points.map((p) => ({ name: shortMonth(p.month), expected: p.expectedPaise ?? 0, collected: p.collectedPaise ?? 0 }));

export const expenseRows = (points: readonly ExpensePoint[] = []) =>
  points.map((p) => ({ name: shortMonth(p.month), amount: p.amountPaise ?? 0 }));

/** False when every figure is 0: an empty chart would say nothing. */
export const hasData = (rows: readonly Record<string, string | number>[]): boolean =>
  rows.some((row) => Object.values(row).some((v) => typeof v === 'number' && v !== 0));
