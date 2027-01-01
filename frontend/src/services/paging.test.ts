import assert from 'node:assert/strict';
import { test } from 'node:test';
import { pageCount, rangeLabel } from './paging.ts';

test('the range says which rows are on the page', () => {
  assert.equal(rangeLabel({ page: 0, size: 50, total: 60000 }), '1 to 50 of 60,000');
  assert.equal(rangeLabel({ page: 2, size: 50, total: 120 }), '101 to 120 of 120');
});

test('an exact fit has no empty last page, and an empty list has one page', () => {
  assert.equal(pageCount({ size: 50, total: 100 }), 2);
  assert.equal(pageCount({ size: 50, total: 101 }), 3);
  assert.equal(pageCount({ size: 50, total: 0 }), 1);
});
