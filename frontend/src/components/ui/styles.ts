/** Shared class names and tones for the WB3 kit (kept out of Kit.tsx so it only exports components). */

export const inputCls =
  'w-full rounded-lg border border-[var(--color-neutral-300)] px-3 py-2 text-sm text-[var(--color-neutral-900)] bg-white focus:outline-none focus:ring-2 focus:ring-[var(--color-primary-500)]';

export const statusTone = (s: string): 'green' | 'yellow' | 'red' | 'grey' | 'blue' => {
  if (['PAID', 'CONFIRMED', 'RESOLVED', 'ACTIVE', 'CLOSED_OK'].includes(s)) return 'green';
  if (['PENDING', 'PARTIALLY_PAID', 'IN_PROGRESS', 'PENDING_APPROVAL'].includes(s)) return 'yellow';
  if (['OVERDUE', 'FAILED', 'FLAGGED', 'REJECTED', 'OPEN'].includes(s)) return 'red';
  return 'grey';
};
