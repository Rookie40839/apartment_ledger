/**
 * W5: the months maintenance can be billed for, two back to the next one, as BillingMonths on the server.
 * A month is "yyyy-MM" here. Pure, so unit-tested.
 */
import type { components } from '../api/types';
import { todayInIndia } from './utrPayment.ts';

export type FlatAmountChange = components['schemas']['FlatBillingChange'];

export const addMonths = (month: string, n: number): string => {
  const [y, m] = month.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1 + n, 1)).toISOString().slice(0, 7);
};

export const currentMonth = (now = new Date()): string => todayInIndia(now).slice(0, 7);

export const billableRange = (now = new Date()) => ({ min: addMonths(currentMonth(now), -2), max: addMonths(currentMonth(now), 1) });

/** The flat's own amount this month in paise; null when the society's amount applies. Rows are oldest first. */
export const amountNow = (schedule: readonly FlatAmountChange[]): number | null =>
  schedule.filter((c) => !c.upcoming).at(-1)?.customAmountPaise ?? null;
