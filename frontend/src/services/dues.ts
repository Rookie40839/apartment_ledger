import api from './api';
import type { BillLike } from './paymentPoll';

/** A bill as the server sends it. Amounts are paise. */
export interface Bill extends BillLike {
  billingMonth: string;
  baseAmountPaise: number;
  lateFeePaise?: number | null;
  totalPaise: number;
  amountPaidPaise: number;
  status: string; // PENDING, PAID, PARTIALLY_PAID, OVERDUE, VOID
  dueDate?: string | null;
  description?: string | null;
  billType?: string | null;
}

export interface Payment {
  id: string;
  billId: string;
  amountPaise: number;
  status: string; // PENDING, CONFIRMED, FAILED, FLAGGED
  paymentMethod?: string | null;
  paymentDate?: string | null;
  referenceId?: string | null;
  notes?: string | null;
}

export interface LedgerEntry {
  date: string;
  description: string;
  debitPaise: number;
  creditPaise: number;
  runningBalancePaise: number;
}

export interface RazorpayOrder {
  orderId: string;
  keyId: string;
  currency: string;
  amount: number;
  name?: string;
  description?: string;
  prefillName?: string;
  prefillEmail?: string;
  prefillContact?: string;
}

const base = '/resident/accounting';

export const dues = {
  bills: async () => (await api.get<Bill[]>(`${base}/bills/flat`)).data,
  payments: async () => (await api.get<Payment[]>(`${base}/payments`)).data,
  ledger: async () => (await api.get<LedgerEntry[]>(`${base}/ledger`)).data,
  advancePaise: async () => (await api.get<{ balancePaise?: number }>(`${base}/advance`)).data.balancePaise ?? 0,
  /** The server works out the amount; the browser only names the bill. */
  createOrder: async (billId: string) =>
    (await api.post<RazorpayOrder>(`${base}/payments/create-order`, { billId })).data,
  receiptPdf: async (paymentId: string) =>
    (await api.get<Blob>(`${base}/payments/${paymentId}/receipt`, { responseType: 'blob' })).data,
  ledgerPdf: async () => (await api.get<Blob>(`${base}/ledger/pdf`, { responseType: 'blob' })).data,
};

export const rupees = (paise: number | null | undefined) =>
  `₹${((paise ?? 0) / 100).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;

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
