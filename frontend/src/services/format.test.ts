import { test } from 'node:test';
import assert from 'node:assert/strict';
import { compactRupees, initialsOf, methodLabel, wholeRupees } from './format.ts';

test('compactRupees shortens lakhs, crores and thousands', () => {
  assert.equal(compactRupees(246000000), '₹24.6L');
  assert.equal(compactRupees(342000), '₹3.4K');
  assert.equal(compactRupees(1200000000), '₹1.2Cr');
  assert.equal(compactRupees(95000), '₹950');
  assert.equal(compactRupees(-62000000), '-₹6.2L');
});

test('wholeRupees groups the Indian way', () => {
  assert.equal(wholeRupees(350000), '₹3,500');
  assert.equal(wholeRupees(1860000000), '₹1,86,00,000');
  assert.equal(wholeRupees(-10000), '-₹100');
});

test('initialsOf takes two words', () => {
  assert.equal(initialsOf('Priya Rao'), 'PR');
  assert.equal(initialsOf('vikram'), 'V');
  assert.equal(initialsOf(''), '?');
});

test('methodLabel keeps acronyms', () => {
  assert.equal(methodLabel('UPI'), 'UPI');
  assert.equal(methodLabel('CHEQUE'), 'Cheque');
  assert.equal(methodLabel('BANK_TRANSFER'), 'Bank transfer');
  assert.equal(methodLabel(null), '');
});
