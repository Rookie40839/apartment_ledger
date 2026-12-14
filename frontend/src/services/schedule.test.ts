import { test } from 'node:test';
import assert from 'node:assert/strict';
import { barPercent, monthlyCron, scheduleLabel } from './schedule.ts';

test('monthlyCron builds the 6-field monthly cron for days 1-28', () => {
  assert.equal(monthlyCron(1), '0 0 0 1 * *');
  assert.equal(monthlyCron(28), '0 0 0 28 * *');
});

test('monthlyCron refuses days months can skip and non-integers', () => {
  for (const d of [0, 29, 31, 2.5, NaN]) assert.throws(() => monthlyCron(d), RangeError);
});

test('scheduleLabel reads monthly crons and falls back to the raw text', () => {
  assert.equal(scheduleLabel('0 0 0 5 * *'), 'Every month on day 5');
  assert.equal(scheduleLabel('0 30 9 * * MON'), '0 30 9 * * MON');
});

test('barPercent clamps to 0-100', () => {
  assert.equal(barPercent(null), 0);
  assert.equal(barPercent(-3), 0);
  assert.equal(barPercent(42.6), 43);
  assert.equal(barPercent(180), 100);
});
