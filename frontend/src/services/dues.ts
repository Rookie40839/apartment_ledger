import type { components } from '../api/types';
import api from './api';
import type { BillLike, SubmitPaymentRequest } from './utrPayment';

/** Where to pay the society, what this bill still needs, and a upi:// link for it. */
export type SocietyPaymentDetails = components['schemas']['ResidentPaymentDetailsResponse'];

/** A bill as the server sends it. Amounts are paise. */
export interface Bill extends BillLike {
  billingMonth: string;
  baseAmountPaise: number;
  lateFeePaise?: number | null;
  totalPaise: number;
  amountPaidPaise: number;
  status: string; // PENDING, PAID, PARTIALLY_PAID, OVERDUE, VOID, WRITTEN_OFF
  dueDate?: string | null;
  description?: string | null;
  billType?: string | null;
}

export interface Payment {
  id: string;
  billId: string;
  amountPaise: number;
  status: string; // PENDING, SUBMITTED, CONFIRMED, FAILED, FLAGGED
  paymentMethod?: string | null;
  paymentDate?: string | null;
  referenceId?: string | null;
  notes?: string | null;
  /** Set when the resident submitted it with a UTR. */
  submittedAt?: string | null;
  /** Why the committee rejected it. */
  reviewNote?: string | null;
  /** When the committee confirmed or rejected it. Residents are not told who did. */
  reviewedAt?: string | null;
}

export interface LedgerEntry {
  date: string;
  description: string;
  debitPaise: number;
  creditPaise: number;
  runningBalancePaise: number;
}

const base = '/resident/accounting';

export const dues = {
  bills: async () => (await api.get<Bill[]>(`${base}/bills/flat`)).data,
  payments: async () => (await api.get<Payment[]>(`${base}/payments`)).data,
  ledger: async () => (await api.get<LedgerEntry[]>(`${base}/ledger`)).data,
  advancePaise: async () => (await api.get<{ balancePaise?: number }>(`${base}/advance`)).data.balancePaise ?? 0,
  paymentDetails: async (billId: string) =>
    (await api.get<SocietyPaymentDetails>(`${base}/payment-details`, { params: { billId } })).data,
  /** Waits for the committee; the bill does not change until they confirm it. */
  submitPayment: async (request: SubmitPaymentRequest) =>
    (await api.post<components['schemas']['SubmittedPaymentDto']>(`${base}/payments/submit`, request)).data,
  receiptPdf: async (paymentId: string) =>
    (await api.get<Blob>(`${base}/payments/${paymentId}/receipt`, { responseType: 'blob' })).data,
  ledgerPdf: async () => (await api.get<Blob>(`${base}/ledger/pdf`, { responseType: 'blob' })).data,
};

export const rupees = (paise: number | null | undefined) =>
  `₹${((paise ?? 0) / 100).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;

/** "Confirmed by your committee, 5/12/26, 3:00 pm"; empty for anything the committee did not confirm. */
export const committeeConfirmed = (p: Pick<Payment, 'status' | 'reviewedAt'>) =>
  p.status === 'CONFIRMED' && p.reviewedAt
    ? `Confirmed by your committee, ${new Date(p.reviewedAt).toLocaleString('en-IN', { dateStyle: 'short', timeStyle: 'short' })}`
    : '';

export const monthLabel = (isoDate: string) =>
  new Date(isoDate).toLocaleDateString('en-IN', { year: 'numeric', month: 'short' });

/** Saves a PDF the API returned. The token never goes in a URL: the file is fetched first, then saved. */
export const saveBlob = (blob: Blob, fileName: string) => {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
};
