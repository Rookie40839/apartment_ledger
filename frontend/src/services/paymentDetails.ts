/**
 * W2: the society's own payment details, checked the way PaymentDetailsService does on the server,
 * which has the final say. Pure (no axios), so unit-tested.
 */
import type { components } from '../api/types';

export type PaymentDetails = components['schemas']['PaymentDetailsResponse'];
export type PaymentDetailsRequest = components['schemas']['PaymentDetailsRequest'];

export interface PaymentDetailsForm {
  payeeName: string;
  upiVpa: string;
  bankAccountName: string;
  bankAccountNumber: string;
  ifsc: string;
  bankName: string;
  upiQrS3Key: string;
}

export type PaymentDetailsErrors = Partial<Record<keyof PaymentDetailsForm, string>>;

export const MAX_QR_BYTES = 1024 * 1024;
const MAX_NAME = 100;

export const toForm = (d: PaymentDetails): PaymentDetailsForm => ({
  payeeName: d.payeeName ?? '',
  upiVpa: d.upiVpa ?? '',
  bankAccountName: d.bankAccountName ?? '',
  bankAccountNumber: d.bankAccountNumber ?? '',
  ifsc: d.ifsc ?? '',
  bankName: d.bankName ?? '',
  upiQrS3Key: d.upiQrS3Key ?? '',
});

/** Opens Settings at the Payment details section. */
export const PAYMENT_DETAILS_LINK = '/admin/settings#payment-details';

/** The server refuses to create a bill nobody can pay (code PAYMENT_DETAILS_MISSING). Unknown (null) does not block. */
export const billsBlocked = (details: PaymentDetails | null): boolean => details !== null && !details.configured;

const noSpaces = (s: string) => s.replace(/\s/g, '');

export const checkPaymentDetails = (
  form: PaymentDetailsForm,
): { errors: PaymentDetailsErrors; request: PaymentDetailsRequest | null } => {
  const errors: PaymentDetailsErrors = {};
  const request = {
    payeeName: form.payeeName.trim(),
    upiVpa: form.upiVpa.trim(),
    bankAccountName: form.bankAccountName.trim(),
    bankAccountNumber: noSpaces(form.bankAccountNumber),
    ifsc: noSpaces(form.ifsc).toUpperCase(),
    bankName: form.bankName.trim(),
    upiQrS3Key: form.upiQrS3Key,
  };

  if (request.upiVpa && !/^[a-zA-Z0-9._-]{2,256}@[a-zA-Z]{2,64}$/.test(request.upiVpa)) {
    errors.upiVpa = 'Enter a valid UPI ID, for example society@okaxis.';
  }
  if (request.bankAccountNumber && !/^[0-9]{6,18}$/.test(request.bankAccountNumber)) {
    errors.bankAccountNumber = 'The account number must be 6 to 18 digits.';
  }
  if (request.ifsc && !/^[A-Z]{4}0[A-Z0-9]{6}$/.test(request.ifsc)) {
    errors.ifsc = 'Enter a valid IFSC, for example HDFC0001234.';
  }
  if (request.bankAccountNumber && !request.ifsc) errors.ifsc = 'Enter the IFSC for this account.';
  if (request.ifsc && !request.bankAccountNumber) errors.bankAccountNumber = 'Enter the account number for this IFSC.';
  for (const key of ['payeeName', 'bankAccountName', 'bankName'] as const) {
    if (request[key].length > MAX_NAME) errors[key] = `Keep this to ${MAX_NAME} characters.`;
  }

  return { errors, request: Object.keys(errors).length ? null : request };
};

/** Why a chosen QR image cannot be uploaded, or null when it can. */
export const qrFileProblem = (file: { type: string; size: number }): string | null => {
  if (file.type !== 'image/png' && file.type !== 'image/jpeg') return 'Choose a PNG or JPEG image.';
  if (file.size <= 0) return 'That file is empty.';
  if (file.size > MAX_QR_BYTES) return 'The image must be 1 MB or smaller.';
  return null;
};
