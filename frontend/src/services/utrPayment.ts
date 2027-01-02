/**
 * W1: the rules for paying the society directly and submitting the UTR. The same checks as
 * SubmittedPaymentService on the server, which has the final say. Pure (no axios), so unit-tested.
 * Nothing here marks a bill paid: only the committee's confirmation on the server does.
 */
import type { components } from '../api/types';
import { toPaise } from './money.ts';

export type SubmitPaymentRequest = components['schemas']['SubmitPaymentRequest'];

export interface BillLike {
  id: string;
  status: string;
  totalPaise: number;
  amountPaidPaise?: number | null;
  /** Dues the committee gave up on; no longer owed. */
  writtenOffPaise?: number | null;
  dueDate?: string | null;
}

export const outstandingPaise = (b: BillLike): number => b.totalPaise - (b.amountPaidPaise ?? 0) - (b.writtenOffPaise ?? 0);

export const isPaid = (b: BillLike): boolean =>
  b.status === 'PAID' || (b.status !== 'VOID' && b.totalPaise > 0 && (b.amountPaidPaise ?? 0) >= b.totalPaise);

export const isPayable = (b: BillLike): boolean =>
  !isPaid(b) && b.status !== 'VOID' && b.status !== 'CANCELLED' && outstandingPaise(b) > 0;

export const PAYMENT_METHODS = [
  ['UPI', 'UPI'],
  ['NEFT', 'NEFT'],
  ['BANK_TRANSFER', 'Bank transfer'],
  ['CHEQUE', 'Cheque'],
] as const;

/** Cash has no cheque number, UTR or transaction ID; the server refuses one. */
export const hasReference = (method: string): boolean => method !== 'CASH';

export const MAX_PENDING_PER_BILL = 3;
export const MAX_NOTE = 500;
const MAX_DAYS_BEFORE_PERIOD = 180;

/** Spaces removed and uppercased, as the server compares them. */
export const normalizeUtr = (utr: string): string => utr.replace(/\s/g, '').toUpperCase();

/** Today in India, where the server's payment dates are checked, whatever the device's time zone. */
export const todayInIndia = (now = new Date()): string =>
  new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata', year: 'numeric', month: '2-digit', day: '2-digit' }).format(now);

/** Owed and past its due date. The stored status only turns OVERDUE in the nightly job, so it can lag; the app does the same. */
export const isOverdue = (b: BillLike, today = todayInIndia()): boolean =>
  isPayable(b) && (b.status === 'OVERDUE' || (!!b.dueDate && b.dueDate < today));

/** The status to show for a bill. */
export const shownStatus = (b: BillLike, today = todayInIndia()): string => (isOverdue(b, today) ? 'OVERDUE' : b.status);

/** The first payment date the server takes for a bill: 180 days before its month starts. */
export const earliestPaymentDate = (billingMonth: string): string => {
  const [y, m] = billingMonth.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, 1 - MAX_DAYS_BEFORE_PERIOD)).toISOString().slice(0, 10);
};

/** The first payment date that suits every bill: the latest month decides. */
export const earliestDateFor = (bills: readonly BillToPay[]): string =>
  bills.map((b) => earliestPaymentDate(b.billingMonth)).sort().at(-1) ?? '';

/** Paise as an amount a person can edit: 125050 -> "1250.50". */
export const paiseToInput = (paise: number): string =>
  `${Math.floor(paise / 100)}.${String(paise % 100).padStart(2, '0')}`;

/** A bill a transfer can pay. payablePaise is outstanding minus what already waits for the committee. */
export interface BillToPay {
  id: string;
  billingMonth: string;
  payablePaise: number;
}

/** The most bills one UTR can cover on the server. */
export const MAX_BILLS = 12;

/** The bills the server would take a payment for now, oldest month first. */
export const billsToPay = (
  bills: readonly (BillLike & { billingMonth: string })[],
  payments: readonly (PaymentLike & { amountPaise: number })[],
): BillToPay[] =>
  bills
    .filter(isPayable)
    .flatMap((b) => {
      const waiting = payments.filter((p) => p.billId === b.id && p.status === 'SUBMITTED');
      const payablePaise = outstandingPaise(b) - waiting.reduce((sum, p) => sum + p.amountPaise, 0);
      return payablePaise > 0 && waiting.length < MAX_PENDING_PER_BILL ? [{ id: b.id, billingMonth: b.billingMonth, payablePaise }] : [];
    })
    .sort((a, b) => a.billingMonth.localeCompare(b.billingMonth));

export interface UtrForm {
  /** What was paid towards each bill, by bill id. */
  amounts: Record<string, string>;
  method: string;
  utr: string;
  paymentDate: string;
  note: string;
  /** L2: sent beyond the bills, kept as credit for the flat once confirmed. Empty means none. */
  extra?: string;
}

export type UtrFormErrors = Partial<Record<Exclude<keyof UtrForm, 'amounts'>, string>> & { amounts?: Record<string, string> };

export const checkUtrForm = (
  form: UtrForm,
  bills: readonly BillToPay[],
  today = todayInIndia(),
): { errors: UtrFormErrors; request: SubmitPaymentRequest | null } => {
  const errors: UtrFormErrors = {};

  const allocations = bills.map((bill) => {
    const amountPaise = toPaise(form.amounts[bill.id] ?? '');
    let error = '';
    if (amountPaise === null || amountPaise <= 0) error = 'Enter the amount you paid, for example 2500 or 2500.50.';
    else if (amountPaise > bill.payablePaise) error = `This bill only needs ₹${paiseToInput(bill.payablePaise)} more.`;
    if (error) errors.amounts = { ...errors.amounts, [bill.id]: error };
    return { billId: bill.id, amountPaise: amountPaise ?? 0 };
  });

  if (!PAYMENT_METHODS.some(([key]) => key === form.method)) errors.method = 'Choose how you paid.';

  if (!/^[A-Z0-9]{6,30}$/.test(normalizeUtr(form.utr))) errors.utr = 'Enter the UTR: 6 to 30 letters and digits.';

  const earliest = earliestDateFor(bills);
  if (!/^\d{4}-\d{2}-\d{2}$/.test(form.paymentDate)) errors.paymentDate = 'Choose the date you paid.';
  else if (form.paymentDate > today) errors.paymentDate = 'The payment date cannot be in the future.';
  else if (form.paymentDate < earliest) errors.paymentDate = bills.length > 1 ? 'That date is too long before the latest of these bills.' : 'That date is too long before this bill.';

  const note = form.note.trim();
  if (note.length > MAX_NOTE) errors.note = `Keep the note to ${MAX_NOTE} characters.`;

  const extraText = (form.extra ?? '').trim();
  const extraPaise = extraText === '' ? 0 : toPaise(extraText);
  if (extraPaise === null || extraPaise < 0) errors.extra = 'Enter the extra amount, for example 500, or leave it empty.';

  if (Object.keys(errors).length > 0) return { errors, request: null };
  return {
    errors,
    request: {
      allocations,
      paymentMethod: form.method,
      utr: form.utr.trim(),
      paymentDate: form.paymentDate,
      note: note || undefined,
      ...(extraPaise ? { extraPaise } : {}),
    },
  };
};

export interface PaymentLike {
  id: string;
  billId: string;
  status: string;
  submittedAt?: string | null;
  reviewNote?: string | null;
}

export type BillSubmission = { kind: 'submitted' } | { kind: 'rejected'; note: string };

/**
 * What to say about a bill's submitted payments: one is waiting, or the latest was rejected.
 * Null when there is nothing to say (none, or the latest was confirmed).
 */
export const billSubmission = (billId: string, payments: readonly PaymentLike[]): BillSubmission | null => {
  const mine = payments
    .filter((p) => p.billId === billId && p.submittedAt)
    .sort((a, b) => Date.parse(b.submittedAt!) - Date.parse(a.submittedAt!));
  if (mine.some((p) => p.status === 'SUBMITTED')) return { kind: 'submitted' };
  if (mine[0]?.status === 'FAILED') return { kind: 'rejected', note: mine[0].reviewNote || 'No reason given' };
  return null;
};
