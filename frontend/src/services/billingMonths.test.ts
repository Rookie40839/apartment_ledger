import { test } from 'node:test';
import assert from 'node:assert/strict';
import { addMonths, amountNow, billableRange } from './billingMonths.ts';

test('two months back to the next one, on the Indian calendar', () => {
  assert.deepEqual(billableRange(new Date('2026-12-17T10:00:00Z')), { min: '2026-10', max: '2027-01' });
  // Already 1 January in India.
  assert.deepEqual(billableRange(new Date('2026-12-31T19:00:00Z')), { min: '2026-11', max: '2027-02' });
  assert.equal(addMonths('2026-01', -2), '2025-11');
});

test('the amount this month ignores upcoming changes', () => {
  const row = (effectiveFrom: string, customAmountPaise: number | null, upcoming = false) =>
    ({ effectiveFrom, customAmountPaise: customAmountPaise ?? undefined, upcoming });
  assert.equal(amountNow([]), null);
  assert.equal(amountNow([row('2026-04-01', 300000), row('2026-07-01', 350000, true)]), 300000);
  assert.equal(amountNow([row('2026-07-01', 350000, true)]), null);
  assert.equal(amountNow([row('2026-04-01', 300000), row('2026-06-01', null)]), null);
});
