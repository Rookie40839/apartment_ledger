import assert from 'node:assert/strict';
import { test } from 'node:test';
import { type ConfirmPreview, confirmBody, dayLabel, needsReview, reviewLines } from './confirmPreview.ts';

const removes = { paymentDate: '2026-12-10', lateFeeRemovedPaise: 5000, parts: [] };
const nothing = { paymentDate: '2026-12-10', lateFeeRemovedPaise: 0, parts: [] };

test('only a payment that removes late fees needs a second look', () => {
  assert.equal(needsReview(removes), true);
  assert.equal(needsReview(nothing), false);
  assert.equal(needsReview({}), false);
});

test('the confirm sends back the number the screen showed', () => {
  assert.deepEqual(confirmBody(removes), { expectedLateFeeRemovedPaise: 5000, expectedCreditPaise: 0, expectedLateFeeAddedPaise: 0 });
  assert.deepEqual(confirmBody({}), { expectedLateFeeRemovedPaise: 0, expectedCreditPaise: 0, expectedLateFeeAddedPaise: 0 });
});

test('says what goes, for confirm and for record', () => {
  assert.match(reviewLines(removes, 'Confirming')[0], /^Confirming removes ₹50(\.00)? of late fees charged after that date\.$/);
  assert.match(reviewLines(removes, 'Recording')[0], /^Recording removes/);
  assert.deepEqual(reviewLines(nothing, 'Confirming'), []);
});

test('the payment date is the calendar day typed, in any time zone', () => {
  assert.equal(dayLabel('2026-12-10'), '10 Dec 2026');
  assert.equal(dayLabel(undefined), '-');
});

// ---- L2: credit ----

const withCredit = (over: Partial<ConfirmPreview> = {}): ConfirmPreview => ({
  paymentDate: '2026-12-10', lateFeeRemovedPaise: 0, parts: [], extraPaise: 50000, creditPaise: 50000,
  creditPaysMonths: ['2026-11-01'], ...over,
});

test('credit alone needs review, and the body carries the amount the screen showed', () => {
  assert.equal(needsReview(withCredit()), true);
  assert.equal(needsReview(withCredit({ creditPaise: 0 })), false);
  assert.deepEqual(confirmBody(withCredit()), { expectedLateFeeRemovedPaise: 0, expectedCreditPaise: 50000, expectedLateFeeAddedPaise: 0 });
});

test('the review names the credit, the flat and the bill it pays first', () => {
  const lines = reviewLines(withCredit(), 'Confirming', 'ZAA001');
  assert.equal(lines[0], '₹500.00 will be kept as credit for ZAA001.');
  assert.equal(lines[1], 'It will pay November 2026 first.');
  assert.deepEqual(reviewLines(withCredit({ creditPaysMonths: [] }), 'Confirming', 'ZAA001').length, 1);
});

test('a held-back late fee that confirming adds is shown first and sent back', () => {
  const adds: ConfirmPreview = { paymentDate: '2026-12-10', lateFeeRemovedPaise: 0, lateFeeAddedPaise: 5000 };
  assert.equal(needsReview(adds), true);
  assert.match(reviewLines(adds, 'Confirming')[0], /^Confirming adds ₹50(\.00)? of late fee/);
  assert.equal(confirmBody(adds).expectedLateFeeAddedPaise, 5000);
});
