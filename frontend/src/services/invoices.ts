/**
 * L4: expense invoices on the website, the same way the app does it: ask the server for an upload link, PUT the
 * file straight to S3, then save the expense with the key. Pure and dependency-injected, so unit-tested.
 */

import { apiMessage } from './errors.ts';

/** Same limits as ExpenseService on the server. */
export const INVOICE_TYPES = ['application/pdf', 'image/png', 'image/jpeg', 'image/webp'] as const;
export const MAX_INVOICE_BYTES = 5 * 1024 * 1024;

export const invoiceFileProblem = (file: { type: string; size: number }): string | null => {
  if (!(INVOICE_TYPES as readonly string[]).includes(file.type.toLowerCase())) return 'The invoice must be a PDF, PNG, JPEG or WebP file.';
  if (file.size <= 0) return 'That file is empty.';
  if (file.size > MAX_INVOICE_BYTES) return 'The invoice must be 5 MB or smaller.';
  return null;
};

/** Without S3 (local development) the server hands out links to itself that store nothing. */
export const isMockStorageUrl = (url: string): boolean => /\/mock-s3-(upload|download)\//.test(url);

/** Carries a message for the person, unlike a failed request, whose own text ("Network Error") must not be shown. */
export class InvoiceProblem extends Error {}

/** What to show when saving or opening failed. */
export const invoiceMessage = (err: unknown, fallback: string): string =>
  err instanceof InvoiceProblem ? err.message : apiMessage(err, fallback);

export const STORAGE_OFF = 'File storage is not set up on this server, so invoices cannot be uploaded or opened here.';

export interface InvoiceFile { name: string; type: string; size: number }

export interface InvoiceDeps<F extends InvoiceFile> {
  uploadUrl: (file: F) => Promise<{ url: string; s3Key: string }>;
  put: (url: string, file: F) => Promise<void>;
}

/** Uploads the invoice and returns its key; throws with a message for the person, before saving anything. */
export const uploadInvoice = async <F extends InvoiceFile>(deps: InvoiceDeps<F>, file: F): Promise<string> => {
  const problem = invoiceFileProblem(file);
  if (problem) throw new InvoiceProblem(problem);
  const { url, s3Key } = await deps.uploadUrl(file);
  if (isMockStorageUrl(url)) throw new InvoiceProblem(STORAGE_OFF);
  await deps.put(url, file);
  return s3Key;
};

/** The upload, then the expense with its key. Nothing is saved when the upload fails. */
export const saveExpense = async <F extends InvoiceFile, E extends object>(
  deps: InvoiceDeps<F> & { post: (expense: E & { invoiceS3Key?: string }) => Promise<void> },
  expense: E,
  file: F | null,
): Promise<void> => {
  const invoiceS3Key = file ? await uploadInvoice(deps, file) : undefined;
  await deps.post({ ...expense, ...(invoiceS3Key ? { invoiceS3Key } : {}) });
};

/** Opens an expense's invoice through a short-lived link. Throws with a message for the person. */
export const openInvoice = async (
  deps: { downloadUrl: (expenseId: string) => Promise<string>; open: (url: string) => void },
  expenseId: string,
): Promise<void> => {
  const url = await deps.downloadUrl(expenseId);
  if (isMockStorageUrl(url)) throw new InvoiceProblem(STORAGE_OFF);
  deps.open(url);
};
