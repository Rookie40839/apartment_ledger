import { test } from 'node:test';
import assert from 'node:assert/strict';
import { apiCode, apiMessage, isAccountStatusCode, ACCOUNT_PENDING_APPROVAL } from './errors.ts';

const fail = (status: number, data?: unknown) => ({ response: { status, data } });

test('uses the first field error, then the server message', () => {
  assert.equal(apiMessage(fail(400, { errors: { email: 'must be a well-formed email' }, message: 'Validation failed' })),
    'must be a well-formed email');
  assert.equal(apiMessage(fail(400, { message: 'Invalid OTP' })), 'Invalid OTP');
});

test('F4: a refused waive shows the server message as it is', () => {
  assert.equal(apiMessage(fail(409, { message: 'Confirm or reject the pending payment first, then waive the fee.' })),
    'Confirm or reject the pending payment first, then waive the fee.');
});

test('falls back by status', () => {
  assert.equal(apiMessage(fail(429)), 'Too many attempts. Please wait a few minutes.');
  assert.equal(apiMessage(fail(503)), 'The server had a problem. Please try again.');
  assert.equal(apiMessage({ code: 'ERR_NETWORK' }), "Can't reach the server. Check your internet connection.");
  assert.equal(apiMessage(null, 'x'), 'x');
});

test('reads the account status code of a refused sign-in', () => {
  const err = fail(403, { message: 'Your registration is waiting for approval', code: ACCOUNT_PENDING_APPROVAL });
  assert.equal(apiCode(err), ACCOUNT_PENDING_APPROVAL);
  assert.equal(isAccountStatusCode(apiCode(err)), true);
  assert.equal(isAccountStatusCode(apiCode(fail(403, { message: 'no' }))), false);
});
