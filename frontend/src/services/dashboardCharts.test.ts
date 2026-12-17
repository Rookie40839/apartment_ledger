import { test } from 'node:test';
import assert from 'node:assert/strict';
import { collectionRows, compactRupees, expenseRows, hasData, shortMonth } from './dashboardCharts.ts';

test('months are named from the date as sent', () => {
  assert.equal(shortMonth('2026-12-01'), 'Dec');
  assert.equal(shortMonth('2026-01-01'), 'Jan');
  assert.equal(shortMonth(undefined), '');
});

test('axis amounts are short and use Indian units', () => {
  assert.equal(compactRupees(0), '₹0');
  assert.equal(compactRupees(12500000), '₹1.25L');
});

test('rows keep paise and the order the server sent', () => {
  assert.deepEqual(collectionRows([{ month: '2026-11-01', expectedPaise: 200, collectedPaise: 50 }, { month: '2026-12-01' }]), [
    { name: 'Nov', expected: 200, collected: 50 },
    { name: 'Dec', expected: 0, collected: 0 },
  ]);
  assert.deepEqual(expenseRows([{ month: '2026-12-01', amountPaise: 7 }]), [{ name: 'Dec', amount: 7 }]);
});

test('six months of zeros is no data', () => {
  assert.equal(hasData(collectionRows([{ month: '2026-12-01' }])), false);
  assert.equal(hasData([]), false);
  assert.equal(hasData(expenseRows([{ month: '2026-12-01', amountPaise: 1 }])), true);
});
