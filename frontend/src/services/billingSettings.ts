/**
 * W1: the billing settings form. Amounts are kept as typed text; a late fee is stored in hundredths
 * either way (paise, or basis points of the bill: 2% = 200), like the mobile app. The server checks
 * the same rules in BillingConfigService and has the final say. Pure, so unit-tested.
 */
import type { components } from '../api/types';
import { toPaise } from './money.ts';

export type BillingConfig = components['schemas']['BillingConfig'];

export interface BillingForm {
  maintenance: string;
  dueDay: string;
  lateFeeType: 'FLAT' | 'PERCENTAGE';
  lateFee: string;
  lateFeeFrom: string;
}

export type BillingFormErrors = Partial<Record<keyof BillingForm, string>>;

/** 250 -> "2.5", 300000 -> "3000". */
export const hundredthsText = (value: number): string => String(value / 100);

export const toBillingForm = (c: BillingConfig): BillingForm => ({
  maintenance: c.defaultMaintenancePaise ? hundredthsText(c.defaultMaintenancePaise) : '',
  dueDay: String(c.dueDayOfMonth ?? 10),
  lateFeeType: c.lateFeeType === 'PERCENTAGE' ? 'PERCENTAGE' : 'FLAT',
  lateFee: c.lateFeeValuePaise ? hundredthsText(c.lateFeeValuePaise) : '',
  lateFeeFrom: c.lateFeeEffectiveFrom ?? '',
});

/** ₹50 is not 50%, so the typed value does not survive a change of type. */
export const withLateFeeType = (form: BillingForm, lateFeeType: BillingForm['lateFeeType']): BillingForm =>
  lateFeeType === form.lateFeeType ? form : { ...form, lateFeeType, lateFee: '' };

export const checkBillingForm = (form: BillingForm): { errors: BillingFormErrors; request: BillingConfig | null } => {
  const errors: BillingFormErrors = {};
  const maintenance = toPaise(form.maintenance);
  if (!maintenance) errors.maintenance = 'Enter an amount in rupees above zero, with at most 2 decimals.';
  const day = /^\d{1,2}$/.test(form.dueDay.trim()) ? Number(form.dueDay) : 0;
  if (day < 1 || day > 28) errors.dueDay = 'Enter a whole number from 1 to 28.';
  const percentage = form.lateFeeType === 'PERCENTAGE';
  const fee = form.lateFee.trim() === '' ? null : toPaise(form.lateFee);
  if (form.lateFee.trim() !== '' && fee === null) {
    errors.lateFee = percentage
      ? 'Enter a percentage with at most 2 decimals, or leave it empty.'
      : 'Enter an amount in rupees with at most 2 decimals, or leave it empty.';
  } else if (percentage && fee !== null && fee > 10000) {
    errors.lateFee = 'The late fee cannot be more than 100%.';
  }
  if (Object.keys(errors).length) return { errors, request: null };
  return {
    errors,
    request: {
      defaultMaintenancePaise: maintenance!,
      dueDayOfMonth: day,
      lateFeeType: form.lateFeeType,
      lateFeeValuePaise: fee ?? undefined,
      lateFeeEffectiveFrom: form.lateFeeFrom || undefined,
    },
  };
};
