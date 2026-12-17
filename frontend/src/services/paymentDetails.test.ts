import { test } from 'node:test';
import assert from 'node:assert/strict';
import { billsBlocked, checkPaymentDetails, MAX_QR_BYTES, qrFileProblem, toForm, type PaymentDetailsForm } from './paymentDetails.ts';

const form = (over: Partial<PaymentDetailsForm> = {}): PaymentDetailsForm => ({ ...toForm({}), ...over });
const errorsFor = (over: Partial<PaymentDetailsForm>) => Object.keys(checkPaymentDetails(form(over)).errors);

test('the saved details come back unchanged, with the QR key', () => {
  const saved = {
    payeeName: 'Green Park CHS', upiVpa: 'greenpark@okaxis', bankAccountName: 'Green Park', bankAccountNumber: '123456789012',
    ifsc: 'HDFC0001234', bankName: 'HDFC Bank', upiQrS3Key: 'societies/s/payment-qr/q.png',
  };
  assert.deepEqual(checkPaymentDetails(toForm(saved)), { errors: {}, request: saved });
});

test('Generate is disabled only once we know no payment details are saved', () => {
  assert.equal(billsBlocked({ configured: false }), true);
  assert.equal(billsBlocked({ configured: true, upiVpa: 'greenpark@okaxis' }), false);
  assert.equal(billsBlocked(null), false); // still loading, or the check failed: the server decides
});

test('spaces are removed from the account number and IFSC, and the IFSC is in capitals', () => {
  const { request } = checkPaymentDetails(form({ bankAccountNumber: '1234 5678 9012', ifsc: ' hdfc0001234 ' }));
  assert.equal(request?.bankAccountNumber, '123456789012');
  assert.equal(request?.ifsc, 'HDFC0001234');
});

test('the same patterns as the server', () => {
  for (const bad of ['society', 'a@okaxis', 'a b@okaxis', 'soc@ok1', 'soc@']) assert.deepEqual(errorsFor({ upiVpa: bad }), ['upiVpa'], bad);
  for (const ok of ['soc.iety-1_a@okaxis', '9876543210@ybl']) assert.deepEqual(errorsFor({ upiVpa: ok }), [], ok);
  const ifsc = 'HDFC0001234';
  for (const bad of ['12345', '1'.repeat(19), '12345X']) assert.deepEqual(errorsFor({ bankAccountNumber: bad, ifsc }), ['bankAccountNumber'], bad);
  for (const bad of ['HDFC1001234', 'HDF00001234', 'HDFC000123']) assert.deepEqual(errorsFor({ bankAccountNumber: '123456', ifsc: bad }), ['ifsc'], bad);
});

test('the account number and the IFSC go together', () => {
  assert.deepEqual(errorsFor({ bankAccountNumber: '123456' }), ['ifsc']);
  assert.deepEqual(errorsFor({ ifsc: 'HDFC0001234' }), ['bankAccountNumber']);
});

test('everything may be cleared, and names have a limit', () => {
  assert.deepEqual(errorsFor({}), []);
  assert.deepEqual(errorsFor({ payeeName: 'x'.repeat(101) }), ['payeeName']);
});

test('the QR image is a PNG or JPEG of at most 1 MB', () => {
  assert.equal(qrFileProblem({ type: 'image/png', size: MAX_QR_BYTES }), null);
  assert.equal(qrFileProblem({ type: 'image/jpeg', size: 1 }), null);
  for (const bad of [{ type: 'image/svg+xml', size: 10 }, { type: 'image/png', size: 0 }, { type: 'image/png', size: MAX_QR_BYTES + 1 }]) {
    assert.ok(qrFileProblem(bad), JSON.stringify(bad));
  }
});
