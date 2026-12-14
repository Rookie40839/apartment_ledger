/** Pure helpers for amounts and dates typed in forms (no imports, unit-tested). */

export const todayIso = () => new Date().toISOString().slice(0, 10);
export const firstOfMonthIso = (d = new Date()) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-01`;

/** Rupees typed by a person -> paise, without floats: "1,250.5" -> 125050. Null when not a valid amount. */
export const toPaise = (typed: string): number | null => {
  const v = typed.replace(/[,\s₹]/g, '');
  const m = /^(\d+)(?:\.(\d{1,2}))?$/.exec(v);
  if (!m) return null;
  const paise = Number(m[1]) * 100 + Number((m[2] ?? '').padEnd(2, '0'));
  return Number.isSafeInteger(paise) ? paise : null;
};
