/** Recurring-expense schedules (pure, unit-tested). Same rules as mobile's expense_forms.dart. */

/**
 * Monthly cron in the 6-field form the server's scheduler parses: second minute hour day month weekday.
 * Days 29-31 are not offered because shorter months would skip them.
 */
export const monthlyCron = (day: number): string => {
  if (!Number.isInteger(day) || day < 1 || day > 28) throw new RangeError('day must be 1-28');
  return `0 0 0 ${day} * *`;
};

/** "Every month on day 5" for a cron made by monthlyCron; the raw expression for anything else. */
export const scheduleLabel = (cron: string): string => {
  const m = /^0 0 0 (\d{1,2}) \* \*$/.exec(cron.trim());
  return m ? `Every month on day ${Number(m[1])}` : cron;
};

/** Percent of a budget used, for the bar: whole number, never negative, capped at 100 for drawing. */
export const barPercent = (used: number | null | undefined) => Math.max(0, Math.min(100, Math.round(used ?? 0)));
