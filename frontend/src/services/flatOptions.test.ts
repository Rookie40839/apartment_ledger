import assert from 'node:assert/strict';
import { test } from 'node:test';
import { toFlatOptions } from './flatOptions.ts';

test('flats are named by label and apartment code, in counting order', () => {
  const options = toFlatOptions([
    { flatId: '3', label: 'A-10', block: 'A', aptCode: null },
    { flatId: '1', label: 'A-2', block: ' A ', aptCode: 'ABC000001' },
    { flatId: '2', label: '5', block: null, aptCode: '5' },
  ]);
  assert.deepEqual(options.map((o) => o.name), ['5', 'A-2 (ABC000001)', 'A-10']);
  assert.deepEqual(options.map((o) => o.block), ['', 'A', 'A']);
});

test('two flats nobody lives in stay two options', () => {
  const options = toFlatOptions([{ flatId: 'x', label: 'B-1' }, { flatId: 'y', label: 'B-2' }]);
  assert.deepEqual(options.map((o) => o.id), ['x', 'y']);
});
