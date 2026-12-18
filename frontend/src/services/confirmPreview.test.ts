import assert from 'node:assert/strict';
import { test } from 'node:test';
import { confirmBody, dayLabel, needsReview, reviewLines } from './confirmPreview.ts';

const removes = { paymentDate: '2026-12-10', lateFeeRemovedPaise: 5000, parts: [] };
const nothing = { paymentDate: '2026-12-10', lateFeeRemovedPaise: 0, parts: [] };

test('only a payment that removes late fees needs a second look', () => {
  assert.equal(needsReview(removes), true);
  assert.equal(needsReview(nothing), false);
  assert.equal(needsReview({}), false);
});

test('the confirm sends back the number the screen showed', () => {
  assert.deepEqual(confirmBody(removes), { expectedLateFeeRemovedPaise: 5000 });
  assert.deepEqual(confirmBody({}), { expectedLateFeeRemovedPaise: 0 });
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
