import assert from 'node:assert/strict';
import { test } from 'node:test';
import { buildings, type FlatLight } from './building.ts';

const flat = (label: string, block: string | null, floor: number | null, state: FlatLight['state'] = 'PAID'): FlatLight =>
  ({ flatId: label, label, block, floor, state });
const names = (rows: FlatLight[][]) => rows.map((r) => r.map((f) => f.label));

test('each block is a building with its top floor first and its own paid count', () => {
  const [a, b] = buildings([flat('B-101', 'B', 1), flat('A-201', 'A', 2, 'BEHIND'), flat('A-102', 'A', 1), flat('A-101', 'A', 1), flat('B-102', 'B', 1, 'DUE')]);
  assert.deepEqual(names(a.rows), [['A-201'], ['A-101', 'A-102']]);
  assert.equal(a.cols, 2);
  assert.equal(a.paid, 2);
  assert.equal(b.block, 'B');
  assert.equal(b.paid, 1);
});

test('without floors the flats are in number order, lowest at the bottom', () => {
  const [x] = buildings(Array.from({ length: 10 }, (_, i) => flat(String(i + 1), null, null)));
  assert.equal(x.cols, 8);
  assert.deepEqual(names(x.rows), [['9', '10'], ['1', '2', '3', '4', '5', '6', '7', '8']]);
});

test('a society that put every flat on one floor still gets a building, and none is lost', () => {
  const [x] = buildings(Array.from({ length: 1000 }, (_, i) => flat(String(i), 'A', 0)));
  assert.equal(x.cols, 12);
  assert.equal(x.rows.flat().length, 1000);
});

test('no flats, no buildings', () => assert.deepEqual(buildings([]), []));
