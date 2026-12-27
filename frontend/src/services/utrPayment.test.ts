import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  billsToPay, billSubmission, checkUtrForm, earliestDateFor, earliestPaymentDate, isOverdue, isPaid, isPayable, normalizeUtr, outstandingPaise, paiseToInput, shownStatus, todayInIndia, type UtrForm,
} from './utrPayment.ts';

const today = '2026-05-20';
const bill = { id: 'b1', billingMonth: '2026-05-01', payablePaise: 250050 };
const form = (over: Partial<UtrForm> = {}): UtrForm => ({
  amounts: { b1: '2500.50' }, method: 'UPI', utr: '4123 4567 8901', paymentDate: today, note: '', ...over,
});
const errorsFor = (over: Partial<UtrForm>) => Object.keys(checkUtrForm(form(over), [bill], today).errors);

test('a valid form becomes the request, in paise', () => {
  const { errors, request } = checkUtrForm(form({ note: '  May dues ' }), [bill], today);
  assert.deepEqual(errors, {});
  assert.deepEqual(request, {
    allocations: [{ billId: 'b1', amountPaise: 250050 }], paymentMethod: 'UPI', utr: '4123 4567 8901', paymentDate: today, note: 'May dues',
  });
});

test('the UTR is compared without spaces and in capitals', () => {
  assert.equal(normalizeUtr(' hdfc 0012\t34 '), 'HDFC001234');
  for (const bad of ['', '12345', '1234-5678-90', 'x'.repeat(31)]) assert.deepEqual(errorsFor({ utr: bad }), ['utr'], bad);
  for (const ok of ['123456', 'x'.repeat(30), 'ab 12 cd']) assert.deepEqual(errorsFor({ utr: ok }), [], ok);
});

test('the amount is above zero and at most what is left to pay', () => {
  for (const bad of ['', '0', '-1', 'abc', '2500.51', '1.234']) assert.deepEqual(errorsFor({ amounts: { b1: bad } }), ['amounts'], bad);
  assert.deepEqual(errorsFor({ amounts: { b1: '0.01' } }), []);
  assert.deepEqual(errorsFor({ amounts: { b1: '2,500.50' } }), []);
});

test('one UTR over several bills: each amount is checked against its own bill', () => {
  const older = { id: 'b0', billingMonth: '2026-04-01', payablePaise: 1000 };
  const ok = checkUtrForm(form({ amounts: { b0: '10', b1: '2500.50' } }), [older, bill], today);
  assert.deepEqual(ok.request?.allocations, [{ billId: 'b0', amountPaise: 1000 }, { billId: 'b1', amountPaise: 250050 }]);
  const bad = checkUtrForm(form({ amounts: { b0: '10.01', b1: '2500.50' } }), [older, bill], today);
  assert.equal(bad.request, null);
  assert.deepEqual(Object.keys(bad.errors.amounts ?? {}), ['b0']);
  // The latest bill decides the first date the server takes.
  assert.equal(earliestDateFor([bill, older]), '2025-11-02');
});

test('bills to pay: oldest first, less what waits, without full queues', () => {
  const b = (id: string, billingMonth: string, status = 'PENDING') => ({ id, billingMonth, status, totalPaise: 1000, amountPaidPaise: 200 });
  const p = (billId: string, amountPaise: number, status = 'SUBMITTED') => ({ id: 'p', billId, amountPaise, status });
  const bills = [b('may', '2026-05-01'), b('apr', '2026-04-01', 'OVERDUE'), b('void', '2026-03-01', 'VOID'), b('full', '2026-02-01'), b('three', '2026-01-01')];
  const payments = [p('may', 300), p('may', 100, 'FAILED'), p('full', 800), p('three', 1), p('three', 1), p('three', 1)];
  assert.deepEqual(billsToPay(bills, payments), [
    { id: 'apr', billingMonth: '2026-04-01', payablePaise: 800 },
    { id: 'may', billingMonth: '2026-05-01', payablePaise: 500 },
  ]);
});

test('the date is not in the future and not more than 180 days before the bill month', () => {
  assert.equal(earliestPaymentDate('2026-05-01'), '2025-11-02');
  for (const bad of ['', '2026-05-21', '2025-11-01']) assert.deepEqual(errorsFor({ paymentDate: bad }), ['paymentDate'], bad);
  assert.deepEqual(errorsFor({ paymentDate: '2025-11-02' }), []);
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
  assert.equal(outstandingPaise({ ...b('OVERDUE', 400), writtenOffPaise: 250 }), 350);
  assert.equal(isPayable({ ...b('WRITTEN_OFF', 400), writtenOffPaise: 600 }), false);
  assert.equal(isPaid({ ...b('WRITTEN_OFF', 400), writtenOffPaise: 600 }), false);
});

test('L2: an extra amount is optional, in paise, and never negative', () => {
  assert.equal(checkUtrForm(form({ extra: '' }), [bill], today).request?.extraPaise, undefined);
  assert.equal(checkUtrForm(form({ extra: '500' }), [bill], today).request?.extraPaise, 50000);
  assert.deepEqual(errorsFor({ extra: '-5' }), ['extra']);
  assert.deepEqual(errorsFor({ extra: 'abc' }), ['extra']);
});

test('an unpaid bill is overdue from the day after its due date, whatever status is stored', () => {
  const b = (status: string, amountPaidPaise = 0) => ({ id: 'b', status, totalPaise: 1000, amountPaidPaise, dueDate: '2026-12-10' });
  assert.equal(shownStatus(b('PENDING'), '2026-12-10'), 'PENDING');
  assert.equal(shownStatus(b('PENDING'), '2026-12-11'), 'OVERDUE');
  assert.equal(shownStatus(b('PARTIALLY_PAID', 400), '2026-12-11'), 'OVERDUE');
  assert.equal(shownStatus(b('PAID', 1000), '2026-12-11'), 'PAID');
  assert.equal(isOverdue(b('VOID'), '2026-12-11'), false);
  assert.equal(isOverdue({ ...b('OVERDUE'), dueDate: null }, '2026-12-11'), true);
});
