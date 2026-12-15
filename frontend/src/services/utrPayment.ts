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
}

export const outstandingPaise = (b: BillLike): number => b.totalPaise - (b.amountPaidPaise ?? 0);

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

export const MAX_PENDING_PER_BILL = 3;
export const MAX_NOTE = 500;
const MAX_DAYS_BEFORE_PERIOD = 31;

/** Spaces removed and uppercased, as the server compares them. */
export const normalizeUtr = (utr: string): string => utr.replace(/\s/g, '').toUpperCase();

/** Today in India, where the server's payment dates are checked, whatever the device's time zone. */
export const todayInIndia = (now = new Date()): string =>
  new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata', year: 'numeric', month: '2-digit', day: '2-digit' }).format(now);

/** The first payment date the server takes for a bill: 31 days before its month starts. */
export const earliestPaymentDate = (billingMonth: string): string => {
  const [y, m] = billingMonth.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, 1 - MAX_DAYS_BEFORE_PERIOD)).toISOString().slice(0, 10);
};

/** Paise as an amount a person can edit: 125050 -> "1250.50". */
export const paiseToInput = (paise: number): string =>
  `${Math.floor(paise / 100)}.${String(paise % 100).padStart(2, '0')}`;

export interface UtrForm {
  amount: string;
  method: string;
  utr: string;
  paymentDate: string;
  note: string;
}

export type UtrFormErrors = Partial<Record<keyof UtrForm, string>>;

export const checkUtrForm = (
  form: UtrForm,
  bill: { id: string; billingMonth: string; payablePaise: number },
  today = todayInIndia(),
): { errors: UtrFormErrors; request: SubmitPaymentRequest | null } => {
  const errors: UtrFormErrors = {};

  const amountPaise = toPaise(form.amount);
  if (amountPaise === null || amountPaise <= 0) errors.amount = 'Enter the amount you paid, for example 2500 or 2500.50.';
  else if (amountPaise > bill.payablePaise) errors.amount = `This bill only needs ₹${paiseToInput(bill.payablePaise)} more.`;

  if (!PAYMENT_METHODS.some(([key]) => key === form.method)) errors.method = 'Choose how you paid.';

  if (!/^[A-Z0-9]{6,30}$/.test(normalizeUtr(form.utr))) errors.utr = 'Enter the UTR: 6 to 30 letters and digits.';

  const earliest = earliestPaymentDate(bill.billingMonth);
  if (!/^\d{4}-\d{2}-\d{2}$/.test(form.paymentDate)) errors.paymentDate = 'Choose the date you paid.';
  else if (form.paymentDate > today) errors.paymentDate = 'The payment date cannot be in the future.';
  else if (form.paymentDate < earliest) errors.paymentDate = 'That date is too long before this bill.';

  const note = form.note.trim();
  if (note.length > MAX_NOTE) errors.note = `Keep the note to ${MAX_NOTE} characters.`;

  if (Object.keys(errors).length > 0 || amountPaise === null) return { errors, request: null };
  return {
    errors,
    request: {
      billId: bill.id,
      amountPaise,
      paymentMethod: form.method,
      utr: form.utr.trim(),
      paymentDate: form.paymentDate,
      note: note || undefined,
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
