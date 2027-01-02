/** A flat as GET /admin/accounting/flats sends it. Every flat comes, billed or not. */
export interface FlatOptionDto {
  flatId: string;
  label: string;
  block?: string | null;
  aptCode?: string | null;
}

export interface FlatOption {
  id: string;
  /** "B-101" */
  code: string;
  /** "B-101 (ABC000012)", or just the code while nobody lives there. */
  name: string;
  block: string;
}

/** In the order people count flats: 2 before 10. */
export const toFlatOptions = (flats: readonly FlatOptionDto[]): FlatOption[] =>
  flats
    .map((f) => ({
      id: f.flatId,
      code: f.label,
      name: f.aptCode && f.aptCode !== f.label ? `${f.label} (${f.aptCode})` : f.label,
      block: f.block?.trim() ?? '',
    }))
    .sort((a, b) => a.code.localeCompare(b.code, 'en', { numeric: true }));
