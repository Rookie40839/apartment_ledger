/** The lit-windows picture: a building where each window is a flat, lit once it has paid. */

export interface LitFlat {
  name: string;
  lit: boolean;
}

const COLS = 8;
const ROWS = 7;
export const FLATS = COLS * ROWS;
/** How many are lit when the animation ends. A sample society, not real data. */
export const PAID = 41;

/** The first `paid` flats in a fixed, scattered order are lit, top floor first in the list. */
export const litFlats = (paid: number): LitFlat[] =>
  Array.from({ length: FLATS }, (_, i) => {
    const col = i % COLS;
    const floor = ROWS - Math.floor(i / COLS);
    return {
      name: `${'ABCD'[Math.floor(col / 2)]}-${floor}0${(col % 2) + 1}`,
      lit: (i * 23 + 11) % FLATS < paid,
    };
  });
