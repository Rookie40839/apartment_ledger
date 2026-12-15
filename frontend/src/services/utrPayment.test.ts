import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  billSubmission, checkUtrForm, earliestPaymentDate, isPaid, isPayable, normalizeUtr, paiseToInput, todayInIndia, type UtrForm,
} from './utrPayment.ts';

const today = '2026-05-20';
const bill = { id: 'b1', billingMonth: '2026-05-01', payablePaise: 250050 };
const form = (over: Partial<UtrForm> = {}): UtrForm => ({
  amount: '2500.50', method: 'UPI', utr: '4123 4567 8901', paymentDate: today, note: '', ...over,
});
const errorsFor = (over: Partial<UtrForm>) => Object.keys(checkUtrForm(form(over), bill, today).errors);

test('a valid form becomes the request, in paise', () => {
  const { errors, request } = checkUtrForm(form({ note: '  May dues ' }), bill, today);
  assert.deepEqual(errors, {});
  assert.deepEqual(request, {
    billId: 'b1', amountPaise: 250050, paymentMethod: 'UPI', utr: '4123 4567 8901', paymentDate: today, note: 'May dues',
  });
});

test('the UTR is compared without spaces and in capitals', () => {
  assert.equal(normalizeUtr(' hdfc 0012\t34 '), 'HDFC001234');
  for (const bad of ['', '12345', '1234-5678-90', 'x'.repeat(31)]) assert.deepEqual(errorsFor({ utr: bad }), ['utr'], bad);
  for (const ok of ['123456', 'x'.repeat(30), 'ab 12 cd']) assert.deepEqual(errorsFor({ utr: ok }), [], ok);
});

test('the amount is above zero and at most what is left to pay', () => {
  for (const bad of ['', '0', '-1', 'abc', '2500.51', '1.234']) assert.deepEqual(errorsFor({ amount: bad }), ['amount'], bad);
  assert.deepEqual(errorsFor({ amount: '0.01' }), []);
  assert.deepEqual(errorsFor({ amount: '2,500.50' }), []);
});

test('the date is not in the future and not more than 31 days before the bill month', () => {
  assert.equal(earliestPaymentDate('2026-05-01'), '2026-03-31');
  for (const bad of ['', '2026-05-21', '2026-03-30']) assert.deepEqual(errorsFor({ paymentDate: bad }), ['paymentDate'], bad);
  assert.deepEqual(errorsFor({ paymentDate: '2026-03-31' }), []);
});

test('today is the date in India, not in UTC', () => {
  assert.equal(todayInIndia(new Date('2026-05-19T20:00:00Z')), '2026-05-20');
});

test('the method and the note length are checked', () => {
  assert.deepEqual(errorsFor({ method: 'CASH' }), ['method']);
  assert.deepEqual(errorsFor({ note: 'x'.repeat(501) }), ['note']);
});

test('paise are shown as an editable amount', () => {
  assert.equal(paiseToInput(250050), '2500.50');
  assert.equal(paiseToInput(7), '0.07');
});

test('a waiting payment wins; else the latest one decides', () => {
  const p = (status: string, submittedAt: string | null, reviewNote?: string, billId = 'b1') =>
    ({ id: submittedAt ?? 'x', billId, status, submittedAt, reviewNote });
  assert.equal(billSubmission('b1', []), null);
  assert.equal(billSubmission('b1', [p('SUBMITTED', '2026-05-02T10:00:00Z', undefined, 'other')]), null);
  assert.deepEqual(billSubmission('b1', [p('FAILED', '2026-05-03T10:00:00Z', 'Wrong UTR'), p('SUBMITTED', '2026-05-02T10:00:00Z')]), { kind: 'submitted' });
  assert.deepEqual(billSubmission('b1', [p('CONFIRMED', '2026-05-02T10:00:00Z'), p('FAILED', '2026-05-03T10:00:00Z', 'Wrong UTR')]), { kind: 'rejected', note: 'Wrong UTR' });
  assert.equal(billSubmission('b1', [p('FAILED', '2026-05-02T10:00:00Z', 'Wrong UTR'), p('CONFIRMED', '2026-05-03T10:00:00Z')]), null);
  assert.equal(billSubmission('b1', [p('FAILED', null)]), null, 'a payment the committee recorded and rejected is not a submission');
});

test('paid and payable bills', () => {
  const b = (status: string, paid: number) => ({ id: 'b', status, totalPaise: 1000, amountPaidPaise: paid });
  assert.equal(isPaid(b('PAID', 1000)), true);
  assert.equal(isPaid(b('VOID', 1000)), false);
  assert.equal(isPayable(b('OVERDUE', 400)), true);
  for (const s of ['PAID', 'VOID', 'CANCELLED']) assert.equal(isPayable(b(s, 0)), false, s);
});
