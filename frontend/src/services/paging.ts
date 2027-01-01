/** One page of a long list, as the server sends it. Pages start at 0. */
export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  total: number;
}

export const pageCount = (p: { size: number; total: number }): number => Math.max(1, Math.ceil(p.total / p.size));

/** "51 to 100 of 60,000". */
export const rangeLabel = (p: { page: number; size: number; total: number }): string => {
  const n = (v: number) => v.toLocaleString('en-IN');
  return `${n(p.page * p.size + 1)} to ${n(Math.min(p.total, (p.page + 1) * p.size))} of ${n(p.total)}`;
};
