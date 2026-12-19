/** Shared class names and tones for the WB3 kit (kept out of Kit.tsx so it only exports components). */

export const inputCls =
  'w-full rounded-[var(--radius-input)] border border-[var(--color-border)] px-3.5 py-3 text-[15px] text-[var(--color-text)] bg-[var(--color-surface)] placeholder-[var(--color-text-hint)] focus:outline-none focus:ring-2 focus:ring-[var(--color-action)]';

export const statusTone = (s: string): 'green' | 'yellow' | 'red' | 'grey' | 'blue' => {
  if (['PAID', 'CONFIRMED', 'CREDITED', 'RESOLVED', 'ACTIVE', 'CLOSED_OK'].includes(s)) return 'green';
  if (['PENDING', 'PARTIALLY_PAID', 'IN_PROGRESS', 'PENDING_APPROVAL'].includes(s)) return 'yellow';
  if (['OVERDUE', 'FAILED', 'FLAGGED', 'REJECTED', 'OPEN'].includes(s)) return 'red';
  return 'grey';
};
