import { test } from 'node:test';
import assert from 'node:assert/strict';
import { checkBillingForm, toBillingForm, withLateFeeType, type BillingForm } from './billingSettings.ts';

const form = (over: Partial<BillingForm> = {}): BillingForm =>
  ({ maintenance: '3000', dueDay: '10', lateFeeType: 'FLAT', lateFee: '', lateFeeFrom: '', ...over });
const fee = (over: Partial<BillingForm>) => checkBillingForm(form(over)).request?.lateFeeValuePaise;

test('a percentage is sent in basis points and shown as a percent again', () => {
  for (const [typed, stored] of [['2', 200], ['2.5', 250], ['1.15', 115], ['100', 10000]] as const) {
    assert.equal(fee({ lateFeeType: 'PERCENTAGE', lateFee: typed }), stored, typed);
    assert.equal(toBillingForm({ lateFeeType: 'PERCENTAGE', lateFeeValuePaise: stored }).lateFee, typed);
  }
});

test('a flat fee is in paise', () => {
  assert.equal(fee({ lateFee: '50.5' }), 5050);
  assert.equal(toBillingForm({ lateFeeType: 'FLAT', lateFeeValuePaise: 5050 }).lateFee, '50.5');
});

test('an empty late fee means none, and the start date is sent when set', () => {
  assert.deepEqual(checkBillingForm(form()).request, {
    defaultMaintenancePaise: 300000, dueDayOfMonth: 10, lateFeeType: 'FLAT', lateFeeValuePaise: undefined, lateFeeEffectiveFrom: undefined,
  });
  assert.equal(checkBillingForm(form({ lateFeeFrom: '2026-12-01' })).request?.lateFeeEffectiveFrom, '2026-12-01');
});

test('a bad value is a field error and nothing is sent', () => {
  const bad: [Partial<BillingForm>, string][] = [
    [{ maintenance: '' }, 'maintenance'], [{ maintenance: 'abc' }, 'maintenance'], [{ maintenance: '0' }, 'maintenance'],
    [{ dueDay: '' }, 'dueDay'], [{ dueDay: '29' }, 'dueDay'], [{ dueDay: '1.5' }, 'dueDay'],
    [{ lateFee: 'x' }, 'lateFee'], [{ lateFee: '-1' }, 'lateFee'], [{ lateFeeType: 'PERCENTAGE', lateFee: '2.555' }, 'lateFee'],
    [{ lateFeeType: 'PERCENTAGE', lateFee: '100.01' }, 'lateFee'],
  ];
  for (const [over, field] of bad) {
    const { errors, request } = checkBillingForm(form(over));
    assert.equal(request, null, JSON.stringify(over));
    assert.deepEqual(Object.keys(errors), [field], JSON.stringify(over));
  }
});

test('changing the type clears the value', () => {
  assert.equal(withLateFeeType(form({ lateFee: '50' }), 'PERCENTAGE').lateFee, '');
  assert.equal(withLateFeeType(form({ lateFee: '50' }), 'FLAT').lateFee, '50');
});
