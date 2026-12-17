import { test } from 'node:test';
import assert from 'node:assert/strict';
import { actorName, reviewOf } from './paymentActors.ts';

test('a person is shown with their role, the system without one', () => {
  assert.equal(actorName({ name: 'Asha Rao', role: 'SUPER_ADMIN' }), 'Asha Rao (Super admin)');
  assert.equal(actorName({ name: 'System (online payment)', role: null }), 'System (online payment)');
  assert.equal(actorName(null), 'Not recorded');
});

test('a payment has a reviewer only once it is confirmed or rejected', () => {
  const asha = { name: 'Asha Rao', role: 'ADMIN' };
  assert.equal(reviewOf({ status: 'SUBMITTED', enteredBy: asha }), null);
  assert.equal(reviewOf({ status: 'FLAGGED' }), null);
  assert.deepEqual(reviewOf({ status: 'CONFIRMED', confirmedBy: asha }), { rejected: false, by: asha });
  assert.deepEqual(reviewOf({ status: 'FAILED', rejectedBy: asha }), { rejected: true, by: asha });
});
