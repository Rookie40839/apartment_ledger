/** The dashboard's building: one window per flat, from GET /dashboard/admin/flats. Pure, so unit-tested. */

export interface FlatLight {
  flatId: string;
  label: string;
  block?: string | null;
  floor?: number | null;
  state: 'PAID' | 'DUE' | 'BEHIND' | 'NO_BILL';
  /** On its bills; null when it has none to show. */
  aptCode?: string | null;
}

export const STATE_LABEL: Record<FlatLight['state'], string> = {
  PAID: 'paid',
  DUE: 'due, not late yet',
  BEHIND: 'behind on payment',
  NO_BILL: 'no bill this month',
};

export interface Building {
  block: string;
  paid: number;
  cols: number;
  /** Top floor first. With floors, each row is one floor. */
  rows: FlatLight[][];
}

const byLabel = (a: FlatLight, b: FlatLight) => a.label.localeCompare(b.label, 'en', { numeric: true });

const chunk = (list: FlatLight[], size: number) =>
  Array.from({ length: Math.ceil(list.length / size) }, (_, i) => list.slice(i * size, (i + 1) * size));

/** One building per block. Blocks with no usable floors are laid out in number order, lowest at the bottom. */
export const buildings = (flats: FlatLight[]): Building[] => {
  const blocks = new Map<string, FlatLight[]>();
  for (const f of flats) {
    const key = (f.block ?? '').trim();
    blocks.set(key, [...(blocks.get(key) ?? []), f]);
  }
  return [...blocks]
    .sort(([a], [b]) => a.localeCompare(b, 'en', { numeric: true }))
    .map(([block, list]) => {
      const sorted = [...list].sort(byLabel);
      const floors = new Map<number, FlatLight[]>();
      for (const f of sorted) if (f.floor != null) floors.set(f.floor, [...(floors.get(f.floor) ?? []), f]);
      const widest = Math.max(0, ...[...floors.values()].map((r) => r.length));
      const byFloor = widest >= 2 && widest <= 12 && sorted.every((f) => f.floor != null);
      const cols = byFloor ? widest : Math.min(sorted.length, sorted.length > 96 ? 12 : 8);
      const rows = byFloor ? [...floors].sort(([a], [b]) => b - a).map(([, r]) => r) : chunk(sorted, cols).reverse();
      return { block, paid: list.filter((f) => f.state === 'PAID').length, cols, rows };
    });
};
